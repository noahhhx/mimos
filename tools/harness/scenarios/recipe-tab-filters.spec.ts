import { apiAs, expect, register, test } from "./fixtures.ts";

const DESKTOP = { name: "desktop", width: 1280, height: 900 };
const SIZES = [DESKTOP, { name: "phone", width: 390, height: 844 }];

test("a tab limits its Filter by tag row to the tags it chose", async ({ page }) => {
  await register(page, `tabfilters-${Date.now().toString(36)}`);
  const tabs = page.getByRole("tablist");
  const formError = page.locator("main").getByRole("alert");
  const row = page.getByRole("group", { name: "Filter by tag" });
  const rowTags = () => row.getByRole("button").filter({ hasNotText: "Clear tags" });
  // The seed library has breakfast recipes too, so the tab holds more than ours and its row more tags.
  const everyTag = ["breakfast", "eggs", "jam", "milk", "sausage", "toast", "vegetarian"];
  const showsEveryTag = async () => {
    await expect(row).toBeVisible();
    await expect.poll(async () => await rowTags().allTextContents()).toEqual(expect.arrayContaining(everyTag));
  };
  const filters = page.getByRole("group", { name: "Filters" });
  const name = "Breakfast";

  await page.goto("/app/recipes");
  const api = await apiAs(page);
  const recipes: [string, string[]][] = [
    ["Harness omelette", ["breakfast", "eggs", "milk"]],
    ["Harness sausage roll", ["breakfast", "sausage", "toast"]],
    ["Harness jam toast", ["breakfast", "toast", "jam"]],
  ];
  for (const [title, tags] of recipes) {
    await api("POST", "/api/v1/recipes", {
      title,
      description: "For the tab filter scenario.",
      servings: 1,
      tags,
      nutrition: {},
      nutritionSource: "MANUAL",
      ingredients: [{ quantity: 1, name: "bread" }],
      steps: [{ instruction: "Cook." }],
    });
  }

  const shoot = async (label: string, target: "tab" | "form") => {
    for (const size of SIZES) {
      await page.setViewportSize({ width: size.width, height: size.height });
      const locator = target === "tab" ? row : filters;
      await locator.scrollIntoViewIfNeeded();
      await page.screenshot({ path: test.info().outputPath(`${label}-${target}-${size.name}.png`), fullPage: true });
    }
    await page.setViewportSize(DESKTOP);
  };

  await test.step("make a Breakfast tab gathering the breakfast tag", async () => {
    await page.reload();
    await page.getByRole("link", { name: "+ New tab" }).click();
    await page.getByLabel("Name").fill(name);
    await page.getByRole("group", { name: "Tags" }).getByRole("button", { name: "breakfast", exact: true }).click();
    await page.getByRole("button", { name: "Create tab" }).click();
    await expect(formError.or(tabs.getByRole("tab", { name, selected: true }))).toBeVisible();
    expect(await formError.allInnerTexts(), "the form reported an error").toEqual([]);
  });

  await test.step("by default the row shows every tag", async () => {
    for (const [title] of recipes) {
      await expect(page.getByRole("link", { name: title })).toBeVisible();
    }
    await showsEveryTag();
    await shoot("default", "tab");
  });

  const chooseFilters = async (tags: string[]) => {
    await page.getByRole("link", { name: "Edit tab" }).click();
    await expect(page.getByLabel("Name")).toHaveValue(name);
    await expect(filters).toBeVisible();
    for (const tag of tags) {
      await filters.getByRole("button", { name: tag, exact: true }).click();
    }
  };

  await test.step("choose eggs, milk, sausage under Filters", async () => {
    await chooseFilters(["eggs", "milk", "sausage"]);
    for (const tag of ["eggs", "milk", "sausage"]) {
      await expect(filters.getByRole("button", { name: tag, exact: true })).toHaveAttribute("aria-pressed", "true");
    }
    await shoot("chosen", "form");
    const saved = page.waitForResponse(
      (r) => /\/recipe-collections\/[^/]+$/.test(r.url()) && r.request().method() === "PUT",
    );
    await page.getByRole("button", { name: "Save", exact: true }).click();
    expect((await saved).status()).toBe(200);
    await expect(formError.or(tabs.getByRole("tab", { name, selected: true }))).toBeVisible();
    expect(await formError.allInnerTexts(), "the form reported an error").toEqual([]);
  });

  await test.step("the row shows exactly the chosen tags, and filtering still works", async () => {
    await expect(rowTags()).toHaveText(["eggs", "milk", "sausage"]);
    for (const gone of ["toast", "jam", "breakfast"]) {
      await expect(row.getByRole("button", { name: gone, exact: true })).toHaveCount(0);
    }
    await shoot("narrowed", "tab");
    await row.getByRole("button", { name: "eggs", exact: true }).click();
    await expect(page.getByRole("link", { name: "Harness omelette" })).toBeVisible();
    await expect(page.getByRole("link", { name: "Harness jam toast" })).toHaveCount(0);
    await expect(page.getByRole("link", { name: "Harness sausage roll" })).toHaveCount(0);
    await row.getByRole("button", { name: "eggs", exact: true }).click();
    await expect(page.getByRole("link", { name: "Harness jam toast" })).toBeVisible();
  });

  await test.step("the choice survives a reload and shows in the form", async () => {
    await page.reload();
    await expect(tabs.getByRole("tab", { name, selected: true })).toBeVisible();
    await expect(rowTags()).toHaveText(["eggs", "milk", "sausage"]);
    await page.getByRole("link", { name: "Edit tab" }).click();
    for (const tag of ["eggs", "milk", "sausage"]) {
      await expect(filters.getByRole("button", { name: tag, exact: true })).toHaveAttribute("aria-pressed", "true");
    }
    for (const tag of ["toast", "jam", "breakfast"]) {
      await expect(filters.getByRole("button", { name: tag, exact: true })).toHaveAttribute("aria-pressed", "false");
    }
  });

  await test.step("choosing none brings every tag back", async () => {
    for (const tag of ["eggs", "milk", "sausage"]) {
      await filters.getByRole("button", { name: tag, exact: true }).click();
    }
    await shoot("cleared", "form");
    await page.getByRole("button", { name: "Save", exact: true }).click();
    await expect(formError.or(tabs.getByRole("tab", { name, selected: true }))).toBeVisible();
    expect(await formError.allInnerTexts(), "the form reported an error").toEqual([]);
    await showsEveryTag();
    await page.reload();
    await showsEveryTag();
    await shoot("restored", "tab");
  });
});
