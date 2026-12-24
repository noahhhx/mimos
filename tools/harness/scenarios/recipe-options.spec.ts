import type { Locator, Page, Route } from "@playwright/test";

import { apiAs, browserWeek, expect, planLedger, register, test } from "./fixtures.ts";

/** The screen at desktop width and at 390 px, saved to the run as `<name>-desktop.png` and `<name>-390.png`. */
async function capture(page: Page, name: string, shown?: Locator): Promise<void> {
  const desktop = page.viewportSize() ?? { width: 1280, height: 720 };
  for (const [size, viewport] of [
    ["desktop", desktop],
    ["390", { width: 390, height: 844 }],
  ] as const) {
    await page.setViewportSize(viewport);
    await shown?.first().evaluate((element) => element.scrollIntoView({ block: "center" }));
    await page.screenshot({ path: test.info().outputPath(`${name}-${size}.png`), fullPage: !shown });
  }
  await page.setViewportSize(desktop);
}

type Recipe = {
  id: string;
  nutrition: { calories?: number };
  optionGroups?: {
    kind: string;
    name?: string;
    options: { id: string; name: string; nutrition: { calories?: number } }[];
  }[];
};
type Entry = { id: string; options?: { id: string; name: string }[]; servings: number };
type Log = { description: string; servings: number; nutrition?: { calories?: number } };
type ShoppingList = { items: { name: string }[] };

const kcalIn = (text: string | null, pattern: RegExp): number => Number(text?.match(pattern)?.[1]?.replace(/,/g, ""));

/**
 * A recipe's options (ADR-0045), end to end: a Versions recipe and a Build
 * your own recipe written through the form (with switching style keeping
 * what was typed), cooked with picks that last for the tab, planned with
 * picks asked for in the meal picker, changed in the plan inspector, shopped
 * for, and logged from the plan and from the Log page. Screenshots of each
 * screen at desktop width and at 390 px go to the run's output folder.
 */
test("writes, cooks, plans, shops, and logs a recipe with options", async ({ page }) => {
  test.slow();
  const stamp = Date.now().toString(36);
  const pizza = `Harness pizza ${stamp}`;
  const sandwich = `Harness sandwich ${stamp}`;
  await register(page, `recipe-options-${stamp}`);
  const api = await apiAs(page);
  const { monday } = await browserWeek(page);
  const plan = planLedger(page);
  const formError = page.locator("main").getByRole("alert");
  const recipe = page.locator("article.recipe");
  // The choices show once on a screen: the other copy is hidden by the width.
  const choices = recipe.locator(".recipe-choices:visible");
  const steps = recipe.locator("ol.steps li");
  const lines = recipe.locator(".ingredients li:not(.from-row)");

  /** Fills the recipe's own part: a title, one linked ingredient and one step. */
  async function writeBase(title: string, step: string) {
    await page.goto("/app/recipes/new");
    await page.getByLabel("Title").fill(title);
    await page.getByLabel("Description").fill("Written by the harness's recipe-options scenario.");
    await page.getByLabel("Servings").fill("2");
    await page.getByLabel("Ingredient 1 amount", { exact: true }).fill("200");
    await page.getByLabel("Ingredient 1 unit", { exact: true }).selectOption("g");
    await page.getByLabel("Ingredient 1 name", { exact: true }).fill("all-purpose");
    await page.getByRole("option", { name: /^All-purpose flour\s*364 kcal/ }).click();
    await page.getByLabel("Step 1", { exact: true }).fill(step);
    await page.getByRole("button", { name: "+ Step" }).first().click();
    await page.getByLabel("Step 2", { exact: true }).fill("Serve it.");
  }

  /** Types an option's olive oil line, which is counted, so the form says what it adds. */
  async function addOil(scope: string) {
    await page.getByLabel(`${scope} ingredient 1 amount`).fill("20");
    await page.getByLabel(`${scope} ingredient 1 unit`).selectOption("ml");
    await page.getByLabel(`${scope} ingredient 1 name`).fill("olive oil");
    await page.getByRole("option", { name: /^Olive oil\s*813 kcal/ }).click();
    await expect(page.getByText(/^Adds \d+ kcal per serving\.$/)).toBeVisible();
  }

  async function save() {
    await page.getByRole("button", { name: "Create recipe" }).click();
    await expect(formError.or(recipe.getByRole("heading", { level: 1 }))).toBeVisible();
    expect(await formError.allInnerTexts(), "the form reported an error").toEqual([]);
    await expect(page).toHaveURL(/\/app\/recipes\/[0-9a-f-]{36}$/);
  }

  await test.step("a Versions recipe: the form names the version and the row at fault", async () => {
    await writeBase(pizza, "Bake it.");
    await page.getByRole("radio", { name: "Versions" }).check();
    await page.getByLabel("Version 1 name").fill("Oily");
    await page.getByLabel("Version 1 ingredient 1 amount").fill("0");
    await page.getByLabel("Version 1 ingredient 1 name").fill("olive oil");
    await page.getByRole("option", { name: /^Olive oil\s*813 kcal/ }).click();
    await page.getByRole("button", { name: "Create recipe" }).click();
    await expect(formError).toContainText('Version "Oily", ingredient 1\'s amount must be more than 0, or blank.');
    await page.getByLabel("Version 1 ingredient 1 amount").fill("20");
    await page.getByLabel("Version 1 ingredient 1 unit").selectOption("ml");
    await expect(page.getByText(/^Adds \d+ kcal per serving\.$/)).toBeVisible();
  });

  await test.step("a version's step says which step it comes after", async () => {
    await page.getByRole("button", { name: "Add step to version 1" }).click();
    await page.getByLabel("Version 1 step 1", { exact: true }).fill("Drizzle the oil.");
    await page.getByLabel("Version 1 step 1 comes after").selectOption("1");
  });

  await test.step("switching style keeps what was typed", async () => {
    await page.getByRole("radio", { name: "Build your own" }).check();
    await expect(page.getByLabel("Group 1 name")).toHaveValue("Version");
    await expect(page.getByLabel("Group 1 option 1 name")).toHaveValue("Oily");
    await page.getByRole("radio", { name: "Versions" }).check();
    await expect(page.getByLabel("Version 1 name")).toHaveValue("Oily");
    await page.getByRole("radio", { name: "None" }).check();
    await expect(page.getByLabel("Version 1 name")).toHaveCount(0);
    await page.getByRole("radio", { name: "Versions" }).check();
    await expect(page.getByLabel("Version 1 name")).toHaveValue("Oily");
  });

  await test.step("a second version, with a line that is not in the catalog", async () => {
    await page.getByRole("button", { name: "+ Version" }).click();
    await expect(page.getByLabel("Version 2 name")).toBeFocused();
    await page.getByLabel("Version 2 name").fill("Zaatar");
    await page.getByLabel("Version 2 ingredient 1 amount").fill("2");
    await page.getByLabel("Version 2 ingredient 1 unit").selectOption("tbsp");
    await page.getByLabel("Version 2 ingredient 1 name").fill("zaatar");
    await capture(page, "form-versions", page.getByRole("heading", { name: "Options" }));
    await save();
  });

  await test.step("the recipe page has Original and a tab for each version, before the ingredients on a phone", async () => {
    await expect(choices.getByRole("button", { name: "Original" })).toHaveAttribute("aria-pressed", "true");
    await expect(choices.getByRole("button", { name: "Oily" })).toHaveAttribute("aria-pressed", "false");
    await expect(choices.getByRole("button", { name: "Zaatar" })).toBeVisible();
    await page.setViewportSize({ width: 390, height: 844 });
    const [choicesTop, ingredientsTop] = await Promise.all([
      choices.boundingBox(),
      recipe.getByRole("heading", { name: "Ingredients" }).boundingBox(),
    ]);
    expect(choicesTop!.y, "on a phone the choices come before the ingredients").toBeLessThan(ingredientsTop!.y);
    await page.setViewportSize({ width: 1280, height: 720 });
    await capture(page, "cook-versions-original");
  });

  await test.step("picking a version adds its lines under its name, its step in the method, and its calories", async () => {
    const original = kcalIn(await recipe.locator(".nutrition").textContent(), /Calories\s*([\d,]+) kcal/);
    await choices.getByRole("button", { name: "Oily" }).click();
    await expect(choices.getByRole("button", { name: "Oily" })).toHaveAttribute("aria-pressed", "true");
    await expect(choices.getByRole("button", { name: "Oily" })).toBeFocused();
    await expect(recipe.locator("li.from-row")).toHaveText("Oily");
    await expect(lines.filter({ hasText: "olive oil" })).toBeVisible();
    await expect(steps).toHaveCount(3);
    await expect(steps.nth(1)).toContainText("Drizzle the oil.");
    await expect(steps.nth(1)).toHaveClass(/extra/);
    await expect(recipe.locator(".nutrition")).toContainText("kcal");
    const withOil = kcalIn(await recipe.locator(".nutrition").textContent(), /Calories\s*([\d,]+) kcal/);
    expect(withOil, "the version adds its calories").toBeGreaterThan(original);
    await expect(page).toHaveURL(/\?options=[0-9a-f-]{36}$/);
    await capture(page, "cook-versions-oily");
  });

  await test.step("ticks survive changing the pick, and the pick lasts for the tab", async () => {
    await steps.nth(1).locator("input").check({ force: true });
    await lines.filter({ hasText: "olive oil" }).getByRole("checkbox").check();
    await choices.getByRole("button", { name: "Zaatar" }).click();
    await expect(lines.filter({ hasText: "zaatar" })).toBeVisible();
    await expect(lines.filter({ hasText: "olive oil" })).toHaveCount(0);
    await choices.getByRole("button", { name: "Oily" }).click();
    await expect(lines.filter({ hasText: "olive oil" }).getByRole("checkbox")).toBeChecked();
    await expect(steps.nth(1).locator("input")).toBeChecked();
    // Away and back with no ?options=, as following a linked recipe's crumb does.
    const id = page.url().match(/recipes\/([0-9a-f-]{36})/)![1];
    await page.goto("/app/recipes");
    await page.goto(`/app/recipes/${id}`);
    await expect(choices.getByRole("button", { name: "Oily" })).toHaveAttribute("aria-pressed", "true");
    await choices.getByRole("button", { name: "Original" }).click();
    await expect(recipe.locator("li.from-row")).toHaveCount(0);
    await expect(steps).toHaveCount(2);
    await expect(page).not.toHaveURL(/options=/);
  });

  await test.step("a Build your own recipe: groups with a name and a rule, and options of the same shape", async () => {
    await writeBase(sandwich, "Assemble it.");
    await page.getByRole("radio", { name: "Build your own" }).check();
    await page.getByLabel("Group 1 name").fill("Filling");
    await page.getByLabel("Group 1 rule").selectOption("Pick one");
    await page.getByLabel("Group 1 option 1 name").fill("Oil");
    await addOil("Group 1 option 1");
    await page.getByRole("button", { name: "Add option to group 1" }).click();
    await page.getByLabel("Group 1 option 2 name").fill("Zaatar");
    await page.getByLabel("Group 1 option 2 ingredient 1 name").fill("zaatar");
    await page.getByRole("button", { name: "+ Group" }).click();
    await page.getByLabel("Group 2 name").fill("Extras");
    await page.getByLabel("Group 2 rule").selectOption("Pick any");
    await page.getByLabel("Group 2 option 1 name").fill("Salt");
    await page.getByLabel("Group 2 option 1 ingredient 1 name").fill("flaky salt");
    await page.getByRole("button", { name: "Add step to group 2 option 1" }).click();
    await page.getByLabel("Group 2 option 1 step 1", { exact: true }).fill("Finish with the salt.");
    await page.getByLabel("Group 2 option 1 step 1 comes after").selectOption("2");
    await capture(page, "form-build-your-own", page.getByRole("heading", { name: "Options" }));
    await save();
  });

  await test.step("the page shows each group's tiles with the calories they add and their rule", async () => {
    await expect(recipe.getByRole("heading", { name: "Build your own" })).toBeVisible();
    await expect(choices.getByRole("group", { name: "Filling" })).toContainText("Pick one");
    await expect(choices.getByRole("group", { name: "Extras" })).toContainText("Pick any");
    await expect(choices.getByRole("button", { name: /^Oil\s*\+\d+ kcal$/ })).toHaveAttribute("aria-pressed", "false");
    await capture(page, "cook-build-your-own-original");
  });

  await test.step("Pick one replaces and clears; Pick any adds", async () => {
    const oil = choices.getByRole("button", { name: /^Oil/ });
    const zaatar = choices.getByRole("button", { name: /^Zaatar/ });
    const salt = choices.getByRole("button", { name: /^Salt/ });
    await oil.click();
    await zaatar.click();
    await expect(oil).toHaveAttribute("aria-pressed", "false");
    await expect(zaatar).toHaveAttribute("aria-pressed", "true");
    await zaatar.click();
    await expect(zaatar).toHaveAttribute("aria-pressed", "false");
    await oil.click();
    await salt.click();
    await expect(oil).toHaveAttribute("aria-pressed", "true");
    await expect(salt).toHaveAttribute("aria-pressed", "true");
    await expect(recipe.locator("li.from-row")).toHaveText(["Extras"]);
    await expect(steps.last()).toContainText("Finish with the salt.");
    await capture(page, "cook-build-your-own-picked");
    await salt.click();
    await expect(recipe.locator("li.from-row")).toHaveText(["Extras"]);
    await expect(lines.filter({ hasText: "flaky salt" })).toHaveCount(0);
  });

  const detail = async (title: string) => {
    const mine = await api<{ id: string; title: string }[]>("GET", "/api/v1/recipes");
    return api<Recipe>("GET", `/api/v1/recipes/${mine.find((each) => each.title === title)!.id}`);
  };
  const optionId = (recipeDetail: Recipe, name: string) =>
    recipeDetail.optionGroups!.flatMap((group) => group.options).find((each) => each.name === name)!.id;

  await test.step("the API has the options the form sent, in order", async () => {
    const pizzaDetail = await detail(pizza);
    const sandwichDetail = await detail(sandwich);
    expect(pizzaDetail.optionGroups?.map((group) => [group.kind, group.options.map((each) => each.name)])).toEqual([
      ["VERSION", ["Oily", "Zaatar"]],
    ]);
    expect(
      sandwichDetail.optionGroups?.map((group) => [group.kind, group.name, group.options.map((each) => each.name)]),
    ).toEqual([
      ["PICK_ONE", "Filling", ["Oil", "Zaatar"]],
      ["PICK_ANY", "Extras", ["Salt"]],
    ]);
  });

  const picker = page.getByRole("dialog", { name: "Pick a meal" });

  await test.step("the meal picker asks for a recipe's options before planning it", async () => {
    await page.goto("/app/plan");
    await plan.table
      .getByRole("button", { name: /^Add Dinner for / })
      .nth(0)
      .click();
    await picker.getByRole("searchbox").fill(pizza);
    await picker.getByRole("button", { name: new RegExp(`^${pizza}`) }).click();
    await expect(picker.getByLabel("Version", { exact: true })).toBeVisible();
    await expect(picker.getByRole("button", { name: "Plan", exact: true })).toBeEnabled();
    await picker.getByLabel("Version", { exact: true }).selectOption({ label: "Oily" });
    await expect(picker.getByText(/\d+ kcal per serving/)).toBeVisible();
    await capture(page, "plan-picker-options", picker);
    await picker.getByRole("button", { name: "Plan", exact: true }).click();
    await expect(picker).toHaveCount(0);
    await expect(plan.meal(pizza).first()).toContainText("Oily");
  });

  await test.step("the sandwich is planned with a pick from each group", async () => {
    await plan.table
      .getByRole("button", { name: /^Add Dinner for / })
      .nth(1)
      .click();
    await picker.getByRole("searchbox").fill(sandwich);
    await picker.getByRole("button", { name: new RegExp(`^${sandwich}`) }).click();
    await picker.getByRole("button", { name: /^Oil/ }).click();
    await picker.getByRole("button", { name: /^Salt/ }).click();
    await picker.getByRole("button", { name: "Plan", exact: true }).click();
    await expect(plan.meal(sandwich).first()).toContainText("Oil, Salt");
  });

  await test.step("a recipe without options still plans in one click", async () => {
    const plain = `Harness plain ${stamp}`;
    await api("POST", "/api/v1/recipes", {
      title: plain,
      description: "Set up by the harness's recipe-options scenario.",
      servings: 2,
      tags: [],
      nutrition: {},
      nutritionSource: "MANUAL",
      ingredients: [{ quantity: 1, name: "bread" }],
      steps: [{ instruction: "Toast it." }],
    });
    await page.reload();
    await plan.plan(2, "Dinner", plain);
  });

  await test.step("the inspector shows the choices; each change is saved and the calories follow", async () => {
    const open = await plan.openMeal(pizza);
    const select = open.getByLabel("Version", { exact: true });
    await expect(select).toHaveValue(optionId(await detail(pizza), "Oily"));
    const before = kcalIn(await open.locator(".inspector-kind").last().textContent(), /([\d,]+) kcal per serving/);
    await capture(page, "plan-inspector-versions", open);
    await select.selectOption({ label: "Zaatar" });
    await expect(plan.meal(pizza).first()).toContainText("Zaatar");
    await expect(plan.meal(pizza).first()).not.toContainText("Oily");
    await expect
      .poll(async () => kcalIn(await open.locator(".inspector-kind").last().textContent(), /([\d,]+) kcal per serving/))
      .toBeLessThan(before);
    await expect(open.getByRole("link", { name: pizza })).toHaveAttribute("href", /\?options=[0-9a-f-]{36}$/);

    const sandwichOpen = await plan.openMeal(sandwich);
    await capture(page, "plan-inspector-groups", sandwichOpen);
    await sandwichOpen.getByRole("button", { name: /^Salt/ }).click();
    await expect(plan.meal(sandwich).first()).not.toContainText("Salt");
    await expect(plan.meal(sandwich).first()).toContainText("Oil");
    await sandwichOpen.getByRole("button", { name: /^Salt/ }).click();
    await expect(plan.meal(sandwich).first()).toContainText("Oil, Salt");

    // Quick picks go one request at a time, in order, and both are saved.
    let inFlight = 0;
    let mostAtOnce = 0;
    const slow = async (route: Route) => {
      if (route.request().method() !== "PATCH") {
        return route.fallback();
      }
      inFlight++;
      mostAtOnce = Math.max(mostAtOnce, inFlight);
      await new Promise((done) => setTimeout(done, 400));
      await route.fallback();
      inFlight--;
    };
    await page.route("**/api/v1/plans/*/entries/*", slow);
    await sandwichOpen.getByRole("button", { name: /^Salt/ }).click();
    await sandwichOpen.getByRole("button", { name: /^Zaatar/ }).click();
    await expect(sandwichOpen.getByRole("button", { name: /^Zaatar/ })).toHaveAttribute("aria-pressed", "true");
    await expect(sandwichOpen.getByRole("button", { name: /^Salt/ })).toHaveAttribute("aria-pressed", "false");
    await expect(plan.meal(sandwich).first()).toContainText("Zaatar");
    await page.unroute("**/api/v1/plans/*/entries/*", slow);
    expect(mostAtOnce, "one change at a time").toBe(1);
    await page.reload();
    await expect(plan.meal(sandwich).first()).toContainText("Zaatar");
    await expect(plan.meal(sandwich).first()).not.toContainText("Salt");
    const quick = await api<{ entries: Entry[] }>("GET", `/api/v1/plans/${monday}`);
    expect(
      quick.entries
        .find((entry) => entry.options?.some((each) => each.name === "Zaatar"))
        ?.options?.map((each) => each.name),
    ).toEqual(["Zaatar"]);
    // Back to Oil and Salt for the steps after.
    const again = await plan.openMeal(sandwich);
    await again.getByRole("button", { name: /^Oil/ }).click();
    await again.getByRole("button", { name: /^Salt/ }).click();
    await expect(plan.meal(sandwich).first()).toContainText("Oil, Salt");

    const pizzaId = (await detail(pizza)).id;
    const week = await api<{ entries: (Entry & { recipeId?: string })[] }>("GET", `/api/v1/plans/${monday}`);
    const pizzaEntry = week.entries.find((entry) => entry.recipeId === pizzaId)!;
    expect(pizzaEntry.options?.map((each) => each.name)).toEqual(["Zaatar"]);
  });

  await test.step("the shopping list has the picked options' ingredients, and not the ones put back", async () => {
    const list = await api<ShoppingList>("POST", `/api/v1/plans/${monday}/shopping-list`);
    const names = list.items.map((item) => item.name.toLowerCase());
    expect(
      names.some((name) => name.includes("zaatar")),
      "the pizza's version",
    ).toBe(true);
    expect(
      names.some((name) => name.includes("flaky salt")),
      "the sandwich's extra",
    ).toBe(true);
    expect(
      names.some((name) => name.includes("olive oil")),
      "the sandwich's oil",
    ).toBe(true);
    await page.goto(`/app/shopping-list?week=${monday}`);
    await expect(page.locator(".shopping-items li").filter({ hasText: /zaatar/i })).toBeVisible();
    await capture(page, "shopping-list");
  });

  await test.step("logging from the inspector sends the picks, and the log's description and calories include them", async () => {
    await page.goto("/app/plan");
    const open = await plan.openMeal(pizza);
    await open.getByLabel("Version", { exact: true }).selectOption({ label: "Oily" });
    await expect(plan.meal(pizza).first()).toContainText("Oily");
    await open.getByRole("button", { name: "Log", exact: true }).click();
    await expect(open.getByRole("status")).toContainText("logged");
    const logs = await api<Log[]>("GET", `/api/v1/logs?from=${monday}&to=${monday}`);
    const logged = logs.find((log) => log.description.includes(pizza))!;
    expect(logged.description).toContain("Oily");
    const pizzaDetail = await detail(pizza);
    const oilyKcal =
      pizzaDetail.optionGroups![0]!.options.find((each) => each.name === "Oily")!.nutrition.calories ?? 0;
    expect(oilyKcal, "the version's calories are calculated from its lines").toBeGreaterThan(0);
    const expected = ((pizzaDetail.nutrition.calories ?? 0) + oilyKcal) * logged.servings;
    expect(Math.abs((logged.nutrition?.calories ?? 0) - expected)).toBeLessThanOrEqual(2);
  });

  await test.step("the Log page offers a recipe's options and previews the total with them", async () => {
    await page.goto("/app/log");
    await page.getByLabel("What").fill(sandwich);
    await page.getByRole("option", { name: new RegExp(`^${sandwich}`) }).click();
    const total = page.locator(".log-total");
    await expect(total).toHaveText(/^Comes to \d+ kcal/);
    const without = kcalIn(await total.textContent(), /^Comes to ([\d,]+) kcal/);
    await page.getByRole("button", { name: /^Oil/ }).click();
    await expect
      .poll(async () => kcalIn(await total.textContent(), /^Comes to ([\d,]+) kcal/))
      .toBeGreaterThan(without);
    await capture(page, "log-options", page.getByRole("button", { name: /^Oil/ }));
    await page.getByRole("button", { name: "Log meal" }).click();
    await expect(page.locator(".log-entries li").filter({ hasText: sandwich })).toContainText("Oil");
    await expect(page.locator("main").getByRole("alert")).toHaveCount(0);
  });
});

/**
 * The Kitchen home counts tonight's picks: the dinner names them, its
 * calories include them, and Start cooking opens the recipe with them
 * picked. Set up by the API on a fresh account, planned for today.
 */
test("tonight's dinner shows its picks, counts them, and opens the recipe with them", async ({ page }) => {
  const stamp = Date.now().toString(36);
  const title = `Harness toastie ${stamp}`;
  await register(page, `recipe-options-home-${stamp}`);
  const api = await apiAs(page);
  const { today, monday } = await browserWeek(page);

  const created = await api<Recipe>("POST", "/api/v1/recipes", {
    title,
    description: "Set up by the harness's recipe-options scenario.",
    servings: 2,
    tags: [],
    nutrition: { calories: 400 },
    nutritionSource: "MANUAL",
    ingredients: [{ quantity: 4, name: "slices of bread" }],
    steps: [{ instruction: "Toast it." }],
    optionGroups: [
      {
        kind: "PICK_ANY",
        name: "Fillings",
        options: [
          {
            name: "Extra oil",
            ingredients: [{ quantity: 40, unit: "ml", name: "olive oil", catalogSlug: "olive-oil" }],
            steps: [{ afterStep: 1, instruction: "Brush with the oil." }],
          },
        ],
      },
    ],
  });
  const oil = created.optionGroups![0]!.options[0]!;
  await api("POST", `/api/v1/plans/${monday}/entries`, {
    date: today,
    mealType: "DINNER",
    recipeId: created.id,
    servings: 2,
    optionIds: [oil.id],
  });

  await page.goto("/app");
  const tonight = page.getByRole("region", { name: "Tonight" });
  await expect(tonight.getByRole("heading", { name: title, level: 3 })).toBeVisible();
  await expect(tonight.locator(".tonight-options")).toHaveText("Extra oil");
  const total = Math.round(400 + (oil.nutrition.calories ?? 0));
  expect(total, "the option adds calories").toBeGreaterThan(400);
  await expect(tonight.locator(".facts")).toContainText(String(total));
  await capture(page, "kitchen-home", tonight);

  await tonight.getByRole("link", { name: "Start cooking" }).click();
  await expect(page).toHaveURL(new RegExp(`/app/recipes/${created.id}\\?options=${oil.id}$`));
  await expect(page.locator(".recipe-choices:visible").getByRole("button", { name: /^Extra oil/ })).toHaveAttribute(
    "aria-pressed",
    "true",
  );
  await expect(page.locator("article.recipe li.from-row")).toHaveText("Extras");

  // A meal with no picks opens with none, though this tab stored the picks just made.
  const meal = (await api<{ entries: { id: string }[] }>("GET", `/api/v1/plans/${monday}`)).entries[0]!;
  await api("PATCH", `/api/v1/plans/${monday}/entries/${meal.id}`, { optionIds: [] });
  await page.goto("/app");
  await page.getByRole("region", { name: "Tonight" }).getByRole("link", { name: "Start cooking" }).click();
  await expect(page).toHaveURL(new RegExp(`/app/recipes/${created.id}\\?options=$`));
  await expect(page.locator(".recipe-choices:visible").getByRole("button", { name: /^Extra oil/ })).toHaveAttribute(
    "aria-pressed",
    "false",
  );
  await expect(page.locator("article.recipe li.from-row")).toHaveCount(0);
});
