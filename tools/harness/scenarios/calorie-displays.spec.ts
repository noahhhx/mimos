import type { Locator, Page } from "@playwright/test";

import { apiAs, browserWeek, expect, planLedger, register, test } from "./fixtures.ts";

/** The screen at desktop width and at 390 px, saved to the run as `<name>-<size>.png`. */
async function capture(page: Page, name: string, shown: Locator): Promise<void> {
  const desktop = page.viewportSize() ?? { width: 1280, height: 720 };
  for (const [size, viewport] of [
    ["desktop", desktop],
    ["phone", { width: 390, height: 844 }],
  ] as const) {
    await page.setViewportSize(viewport);
    await shown.scrollIntoViewIfNeeded();
    await page.screenshot({ path: test.info().outputPath(`${name}-${size}.png`) });
  }
  await page.setViewportSize(desktop);
}

/**
 * Calories show where a meal is chosen and cooked: per serving in the plan's
 * meal picker and inspector, and per line in the recipe's ingredient list.
 * The aglio numbers (0.2 kg pasta 742, 2 tbsp olive oil 243.9, 2 garlic
 * cloves 8) make 497 kcal a serving for 2; a recipe with nothing counted
 * shows no calories.
 */
test("shows calories in the meal picker, the plan inspector, and the ingredient list", async ({ page }) => {
  const stamp = Date.now().toString(36);
  const aglio = `Aglio ${stamp}`;
  const plain = `Plain ${stamp}`;
  await register(page, `calorie-displays-${stamp}`);
  const api = await apiAs(page);
  const { monday } = await browserWeek(page);
  const plan = planLedger(page);

  const aglioRecipe = await api<{ id: string }>("POST", "/api/v1/recipes", {
    title: aglio,
    description: "Set up by the harness's calorie-displays scenario.",
    servings: 2,
    tags: ["dinner"],
    nutrition: {},
    nutritionSource: "INGREDIENTS",
    ingredients: [
      { quantity: 0.2, unit: "kg", name: "dried pasta", catalogSlug: "pasta" },
      { quantity: 2, unit: "tbsp", name: "olive oil", catalogSlug: "olive-oil" },
      { quantity: 2, name: "garlic cloves", catalogSlug: "garlic-clove" },
      { quantity: 1, unit: "handful", name: "a long-named herb that is not in the catalog at all" },
    ],
    steps: [{ instruction: "Cook." }],
  });
  await api("POST", "/api/v1/recipes", {
    title: plain,
    description: "Set up by the harness's calorie-displays scenario.",
    servings: 3,
    tags: [],
    nutrition: {},
    nutritionSource: "MANUAL",
    ingredients: [{ quantity: 100, unit: "g", name: "flour" }],
    steps: [{ instruction: "Cook." }],
  });
  await api("POST", `/api/v1/plans/${monday}/entries`, {
    date: monday,
    mealType: "DINNER",
    recipeId: aglioRecipe.id,
    servings: 2,
  });

  await page.goto("/app/plan");
  const picker = page.getByRole("dialog", { name: "Pick a meal" });
  const row = (title: string) => picker.getByRole("listitem").filter({ hasText: title });

  await test.step("the picker shows calories per serving after the servings, and none when unknown", async () => {
    await plan.table
      .getByRole("button", { name: /^Add Dinner for / })
      .nth(1)
      .click();
    await picker.getByRole("searchbox").fill(stamp);
    await expect(row(aglio)).toHaveText(`${aglio} · 2 servings · 497 kcal per serving`);
    await expect(row(plain)).toHaveText(`${plain} · 3 servings`);
    await capture(page, "picker", picker);
    await picker.getByRole("button", { name: "Not logged" }).click();
    await expect(row(aglio)).toContainText("2 servings · 497 kcal per serving");
    await picker.getByRole("button", { name: "Close" }).click();
    await expect(picker).toHaveCount(0);
  });

  await test.step("the inspector shows them under the servings stepper", async () => {
    const inspector = await plan.openMeal(aglio);
    const servings = inspector.locator(".inspector-section").first();
    await expect(servings).toContainText("2 servings");
    await expect(servings).toContainText("497 kcal per serving");
    await capture(page, "inspector", inspector);
  });

  await test.step("the recipe lists calories per line, scaled with the servings", async () => {
    await page.goto(`/app/recipes/${aglioRecipe.id}`);
    const lines = page.locator("ul.ingredients li");
    await expect(lines.nth(0)).toHaveText(/742 kcal$/);
    await expect(lines.nth(1)).toHaveText(/244 kcal$/);
    await expect(lines.nth(2)).toHaveText(/8 kcal$/);
    await expect(lines.nth(3)).not.toContainText("kcal");
    await capture(page, "recipe", page.locator("ul.ingredients"));
    await page.getByRole("button", { name: "More servings" }).click();
    await expect(lines.nth(0)).toHaveText(/1,113 kcal$/);
    // The figure stays on one line at 390 px.
    await page.setViewportSize({ width: 390, height: 844 });
    const box = await lines.nth(0).locator(".line-kcal").boundingBox();
    expect(box?.height ?? 0).toBeLessThan(24);
  });
});
