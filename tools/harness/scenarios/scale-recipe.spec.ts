import { apiAs, expect, test } from "./fixtures.ts";

/**
 * The servings stepper above a recipe's ingredients scales their amounts:
 * a recipe for 4 shows half at 2 and a quarter more at 5, plurals follow the
 * scaled count, so do an egg's calories (72 each), an unmeasured line stays as
 * it is, and Reset goes back.
 */
test("scales the ingredients to other servings", async ({ loggedInPage: page }) => {
  const api = await apiAs(page);
  const recipe = await api<{ id: string }>("POST", "/api/v1/recipes", {
    title: `Harness scaled recipe ${Date.now().toString(36)}`,
    description: "Written by the harness's scale-recipe scenario.",
    servings: 4,
    tags: [],
    nutrition: {},
    nutritionSource: "INGREDIENTS",
    ingredients: [
      { quantity: 2, name: "Egg", catalogSlug: "egg" },
      { quantity: 400, unit: "g", name: "All-purpose flour" },
      { name: "Salt", note: "to taste" },
    ],
    steps: [{ instruction: "Mix everything together." }],
  });

  await page.goto(`/app/recipes/${recipe.id}`);
  const lines = page.locator("ul.ingredients li");
  const fewer = page.getByRole("button", { name: "Fewer servings" });
  const more = page.getByRole("button", { name: "More servings" });
  const reset = page.getByRole("button", { name: "Reset" });
  await expect(page.locator(".stepper span")).toHaveText("4 servings");
  await expect(reset).toHaveCount(0);

  await fewer.click();
  await fewer.click();
  await expect(page.locator(".stepper span")).toHaveText("2 servings");
  await expect(lines.nth(0)).toHaveText(/^\s*1 Egg\s*72 kcal$/);
  await expect(lines.nth(1)).toHaveText(/^\s*200 g All-purpose flour$/);
  await expect(lines.nth(2)).toHaveText(/^\s*Salt to taste$/);
  await expect(page.locator(".recipe-meta")).toContainText("Serves 4");

  await reset.click();
  await more.click();
  await expect(lines.nth(0)).toHaveText(/^\s*2½ Eggs\s*180 kcal$/);
  await expect(lines.nth(1)).toHaveText(/^\s*500 g All-purpose flour$/);
  await page
    .locator("section", { has: page.getByRole("heading", { name: "Ingredients" }) })
    .screenshot({ path: test.info().outputPath("scaled.png") });

  await reset.click();
  await expect(lines.nth(0)).toHaveText(/^\s*2 Eggs\s*144 kcal$/);
  await expect(reset).toHaveCount(0);
});
