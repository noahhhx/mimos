import type { Locator, Page } from "@playwright/test";

import { apiAs, browserWeek, expect, planLedger, register, test } from "./fixtures.ts";

const addDays = (iso: string, days: number): string => {
  const day = new Date(`${iso}T00:00:00Z`);
  day.setUTCDate(day.getUTCDate() + days);
  return day.toISOString().slice(0, 10);
};

/** The screen at desktop width and at 390 px, light and dark, saved to the run as `<name>-<size>-<theme>.png`. */
async function capture(page: Page, name: string, shown: Locator): Promise<void> {
  const desktop = page.viewportSize() ?? { width: 1280, height: 720 };
  for (const [size, viewport] of [
    ["desktop", desktop],
    ["phone", { width: 390, height: 844 }],
  ] as const) {
    await page.setViewportSize(viewport);
    for (const theme of ["light", "dark"]) {
      await page.locator("html").evaluate((html, value) => html.setAttribute("data-theme", value), theme);
      await shown.scrollIntoViewIfNeeded();
      await page.screenshot({ path: test.info().outputPath(`${name}-${size}-${theme}.png`) });
    }
  }
  await page.locator("html").evaluate((html) => html.setAttribute("data-theme", "light"));
  await page.setViewportSize(desktop);
}

/**
 * While planning a week, the meal picker's history filters and the
 * inspector show how recently the caller ate a recipe. History is set up
 * through the API as logs on past days; what is proven is the picker's list,
 * each filter, turning one off, the typed search under a filter, the failed
 * load, and the inspector section before and after Log.
 */
test("shows when a recipe was last eaten while planning a week", async ({ page }) => {
  const stamp = Date.now().toString(36);
  const title = (name: string) => `History ${name} ${stamp}`;
  await register(page, `recipe-history-${stamp}`);
  const api = await apiAs(page);
  const { today, monday } = await browserWeek(page);
  const plan = planLedger(page);

  const recipe = (name: string, tags: string[]) =>
    api<{ id: string }>("POST", "/api/v1/recipes", {
      title: title(name),
      description: "Set up by the harness's recipe-history scenario.",
      servings: 2,
      tags,
      nutrition: {},
      nutritionSource: "MANUAL",
      ingredients: [{ quantity: 100, unit: "g", name: "flour" }],
      steps: [{ instruction: "Cook." }],
    }).then((created) => created.id);
  const eat = (recipeId: string, daysAgo: number, mealType: string) =>
    api("POST", "/api/v1/logs", { date: addDays(today, -daysAgo), mealType, recipeId, servings: 1 });
  const planned = (recipeId: string, date: string, mealType: string) =>
    api("POST", `/api/v1/plans/${monday}/entries`, { date, mealType, recipeId, servings: 1 });

  await test.step("set up: recipes eaten on past days, and two planned this week", async () => {
    const aubergine = await recipe("Aubergine", ["dinner"]);
    const barley = await recipe("Barley", ["dinner"]);
    const cabbage = await recipe("Cabbage", ["dinner"]);
    const dill = await recipe("Dill", ["dinner"]);
    await recipe("Elder", []);
    const fennel = await recipe("Fennel", ["lunch"]);
    await eat(aubergine, 30, "DINNER");
    await eat(barley, 2, "DINNER");
    await eat(barley, 9, "DINNER");
    await eat(barley, 9, "LUNCH");
    await eat(cabbage, 60, "DINNER");
    await eat(fennel, 3, "LUNCH");
    await planned(barley, monday, "DINNER");
    await planned(barley, addDays(monday, 2), "DINNER");
    await planned(dill, monday, "LUNCH");
    const history = await api<{ recipeId: string; dates: string[]; mealTypes: string[] }[]>(
      "GET",
      `/api/v1/logs/recipes?from=${addDays(monday, -49)}&to=${today}`,
    );
    const mine = history.find((each) => each.recipeId === barley);
    expect(mine?.dates, "two logs on one day are one date").toHaveLength(2);
    expect(mine?.mealTypes).toEqual(["LUNCH", "DINNER"]);
    expect(history.find((each) => each.recipeId === cabbage)?.dates, "eaten before the window").toEqual([]);
  });

  await page.goto("/app/plan");
  await expect(plan.meal(title("Barley")).first()).toBeVisible();
  const picker = page.getByRole("dialog", { name: "Pick a meal" });
  const filters = picker.getByRole("group", { name: "Filter" });
  const filter = (name: string) => filters.getByRole("button", { name });
  const rows = picker.getByRole("listitem");
  const row = (name: string) => rows.filter({ hasText: title(name) });
  const titles = async () =>
    (await rows.allInnerTexts()).map((text) => text.split("\n")[0]!.match(/History \w+/)?.[0] ?? text);
  const openPicker = async () => {
    await page
      .getByRole("table", { name: /^Meals for the week of / })
      .getByRole("button", { name: /^Add Dinner for / })
      .nth(3)
      .click();
    await expect(picker).toBeVisible();
    await expect(row("Barley")).toBeVisible();
  };

  let plain: string[] = [];
  await test.step("with no filter the list is the plain one, and the three filters are off", async () => {
    await openPicker();
    await expect(filters).toBeVisible();
    for (const name of ["Longest ago", "Most often", "Not logged"]) {
      await expect(filter(name)).toHaveAttribute("aria-pressed", "false");
    }
    await expect(row("Barley")).toHaveText(/^History Barley \w+ · 2 servings$/);
    plain = await rows.allInnerTexts();
    expect(plain.length).toBeGreaterThanOrEqual(6);
  });

  await test.step("Longest ago: dinners it was eaten as, oldest first, with only when", async () => {
    await filter("Longest ago").click();
    await expect(filter("Longest ago")).toHaveAttribute("aria-pressed", "true");
    await expect.poll(titles).toEqual(["History Cabbage", "History Aubergine", "History Barley"]);
    await expect(row("Cabbage")).toHaveText(/8 weeks ago$/);
    await expect(row("Aubergine")).toHaveText(/4 weeks ago$/);
    await expect(row("Barley")).toHaveText(/2 days ago$/);
    await expect(row("Barley")).toContainText("Planned Mon, Wed");
    await expect(row("Fennel"), "eaten only as lunch").toHaveCount(0);
    await capture(page, "picker-longest-ago", picker);
  });

  await test.step("Most often: more days first", async () => {
    await filter("Most often").click();
    await expect(filter("Longest ago")).toHaveAttribute("aria-pressed", "false");
    await expect(filter("Most often")).toHaveAttribute("aria-pressed", "true");
    await expect.poll(titles).toEqual(["History Barley", "History Aubergine", "History Cabbage"]);
  });

  await test.step("Not logged: recipes tagged dinner that were never eaten", async () => {
    await filter("Not logged").click();
    await expect(row("Dill")).toContainText("Not logged");
    await expect(row("Elder"), "not tagged dinner").toHaveCount(0);
    await expect(row("Barley")).toHaveCount(0);
    for (const text of await rows.allInnerTexts()) {
      expect(text).toContain("Not logged");
    }
    await capture(page, "picker-not-logged", picker);
  });

  await test.step("choosing the filter that is on turns it off: the plain list again", async () => {
    await filter("Not logged").click();
    await expect(filter("Not logged")).toHaveAttribute("aria-pressed", "false");
    expect(await rows.allInnerTexts()).toEqual(plain);
  });

  await test.step("a typed search under a filter has no meal restriction; unlogged recipes go last", async () => {
    await picker.getByRole("searchbox").fill("History");
    await filter("Longest ago").click();
    await expect
      .poll(titles)
      .toEqual([
        "History Cabbage",
        "History Aubergine",
        "History Fennel",
        "History Barley",
        "History Dill",
        "History Elder",
      ]);
    await filter("Not logged").click();
    await expect.poll(titles).toEqual(["History Dill", "History Elder"]);
    await filter("Not logged").click();
    await picker.getByRole("searchbox").fill("");
    await expect(rows.filter({ hasText: /ago/ })).toHaveCount(0);
  });

  await test.step("a failed load says so under a filter and leaves the plain list alone", async () => {
    await picker.getByRole("button", { name: "Close" }).click();
    await expect(picker).toHaveCount(0);
    await page.route("**/api/v1/logs/recipes*", (route) => route.abort());
    await openPicker();
    await filter("Longest ago").click();
    await expect(picker.getByRole("alert")).toHaveText("Could not load your food log.");
    await expect(rows).toHaveCount(0);
    await filter("Longest ago").click();
    expect(await rows.allInnerTexts()).toEqual(plain);
    await picker.getByRole("button", { name: "Close" }).click();
    await expect(picker).toHaveCount(0);
  });

  await test.step("opening the picker from a selected meal reads again after a failure", async () => {
    const failed = page.waitForEvent("requestfailed", (request) => request.url().includes("/api/v1/logs/recipes"));
    const inspector = await plan.openMeal(title("Barley"));
    await failed;
    await expect(inspector.getByText("Last eaten")).toHaveCount(0);
    await page.unroute("**/api/v1/logs/recipes*");
    await openPicker();
    await filter("Longest ago").click();
    await expect(rows.first()).toContainText("ago");
    await picker.getByRole("button", { name: "Close" }).click();
    await expect(picker).toHaveCount(0);
  });

  await test.step("the inspector of a planned recipe says when it was last eaten, and nothing more", async () => {
    const inspector = await plan.openMeal(title("Barley"));
    const section = inspector.locator(".inspector-section").nth(1);
    await expect(section).toHaveText(/^Last eaten\s*2 days ago$/);
    await expect(inspector.locator(".inspector-section").nth(0)).toContainText("Servings");
    await expect(inspector.locator(".inspector-section").nth(2).getByRole("button", { name: "Log" })).toBeVisible();
    await expect(inspector.getByRole("button", { name: /^Remove / })).toBeVisible();
    await capture(page, "inspector-eaten", inspector);
  });

  await test.step("a recipe never eaten says so, and updates after Log", async () => {
    const inspector = await plan.openMeal(title("Dill"));
    const section = inspector.locator(".inspector-section").nth(1);
    await expect(section).toContainText("Not logged");
    await capture(page, "inspector-not-logged", inspector);

    await inspector.getByRole("button", { name: "Log", exact: true }).click();
    await expect(inspector.getByRole("status")).toContainText("logged");
    await expect(section).not.toContainText("Not logged");
    await expect(section).toHaveText(/^Last eaten\s*(Today|Yesterday|\d days ago)$/);

    const history = await api<{ recipeId: string; dates: string[] }[]>(
      "GET",
      `/api/v1/logs/recipes?from=${addDays(monday, -49)}&to=${today}`,
    );
    expect(history.find((each) => each.dates.includes(monday))).toBeDefined();
  });
});
