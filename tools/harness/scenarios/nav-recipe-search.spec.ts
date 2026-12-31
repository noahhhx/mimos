import { apiAs, expect, register, test } from "./fixtures.ts";

/**
 * The nav's "Find a recipe" field on pages that have no recipe search of
 * their own: it finds recipes by title and by ingredient, opens one, and
 * sits right of the links on a wide screen. A phone does not show it.
 */
test("finds a recipe from any app page", async ({ page }) => {
  const stamp = Date.now().toString(36);
  const title = `Findable stew ${stamp}`;
  const ingredient = `quince${stamp}`;
  await register(page, `nav-search-${stamp}`);
  const api = await apiAs(page);

  const own = await api<{ id: string }>("POST", "/api/v1/recipes", {
    title,
    description: "Set up by the harness's nav-recipe-search scenario.",
    servings: 2,
    tags: [],
    nutrition: {},
    nutritionSource: "MANUAL",
    ingredients: [{ quantity: 2, name: ingredient }],
    steps: [{ instruction: "Stew." }],
  });
  // With a tab, Recipes opens on the gallery, which has no search.
  await api("POST", "/api/v1/recipe-collections", { name: "Stews", tags: [], filterTags: [], recipeIds: [own.id] });

  const nav = page.getByRole("navigation", { name: "App" });
  const find = page.getByRole("combobox", { name: "Find a recipe" });
  const heading = (name: string) => page.locator("article.recipe").getByRole("heading", { name, level: 1 });

  await test.step("by title from the Plan page", async () => {
    await page.goto("/app/plan");
    await expect(page.getByRole("heading", { name: "Plan", level: 1 })).toBeVisible();
    await find.fill(title);
    const option = page.getByRole("option", { name: new RegExp(`^${title}\\s*Your recipe$`) });
    await expect(option).toBeVisible();
    await option.click();
    await expect(page).toHaveURL(new RegExp(`/app/recipes/${own.id}$`));
    await expect(heading(title)).toBeVisible();
    await expect(find).toHaveValue("");
    await expect(find).not.toBeFocused();
  });

  await test.step("a library recipe with the keyboard from Shopping", async () => {
    await page.goto("/app/shopping-list");
    await find.fill("shaksh");
    await expect(page.getByRole("option", { name: /^Shakshuka\s*Library$/ })).toBeVisible();
    await find.press("Enter");
    await expect(page).toHaveURL(/\/app\/recipes\/(?!.*\?)[^/]+$/);
    await expect(heading("Shakshuka")).toBeVisible();
  });

  await test.step("by ingredient name", async () => {
    await page.goto("/app/log");
    await find.fill(ingredient);
    await expect(page.getByRole("option", { name: new RegExp(`^${title}`) })).toBeVisible();
    await find.press("Enter");
    await expect(heading(title)).toBeVisible();
  });

  await test.step("nothing matches, and Escape closes the list", async () => {
    await page.goto("/app/plan");
    await find.fill(`zzqx${stamp}`);
    await expect(page.getByRole("status").filter({ hasText: "Nothing matches." })).toBeVisible();
    await find.fill(title);
    await expect(page.getByRole("option")).toHaveCount(1);
    await find.press("Escape");
    await expect(page.getByRole("option")).toHaveCount(0);
    await expect(find).toHaveAttribute("aria-expanded", "false");
  });

  await test.step("1280 px: right of the links, on their line; list open", async () => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.goto("/app/plan");
    await expect(find).toBeVisible();
    await page.screenshot({ path: test.info().outputPath("nav-desktop.png"), animations: "disabled" });
    await find.fill(title);
    await expect(page.getByRole("option")).toHaveCount(1);
    const field = (await find.boundingBox())!;
    const bar = (await nav.boundingBox())!;
    const last = (await nav.getByRole("link").last().boundingBox())!;
    const centre = field.y + field.height / 2;
    expect(centre).toBeGreaterThan(bar.y);
    expect(centre).toBeLessThan(bar.y + bar.height);
    expect(field.x).toBeGreaterThan(last.x + last.width);
    await page.screenshot({ path: test.info().outputPath("search-desktop.png"), animations: "disabled" });
  });

  await test.step("390 px: not shown", async () => {
    await page.setViewportSize({ width: 390, height: 844 });
    await page.goto("/app/plan");
    await expect(page.getByRole("heading", { name: "Plan", level: 1 })).toBeVisible();
    await expect(find).toBeHidden();
    await page.screenshot({ path: test.info().outputPath("nav-390.png"), animations: "disabled" });
  });
});
