import { apiAs, expect, test } from "./fixtures.ts";

/**
 * The recipe form's Tags field suggests tags that already exist. Picking
 * one fills it in, ready for the next; a new tag can still be typed.
 */
test("suggests existing tags in the recipe form", async ({ loggedInPage: page }) => {
  const api = await apiAs(page);
  const stamp = Date.now().toString(36);
  const existing = `weeknight-${stamp}`;
  const title = `Tag suggestions ${new Date().toISOString()}`;

  await test.step("a recipe already has a tag", async () => {
    await api("POST", "/api/v1/recipes", {
      title: `Tagged ${stamp}`,
      description: "Created by the recipe-tag-suggestions harness scenario.",
      servings: 2,
      tags: [existing],
      nutrition: {},
      nutritionSource: "MANUAL",
      ingredients: [{ name: "water", quantity: 100, unit: "g" }],
      steps: [{ instruction: "Mix." }],
    });
  });

  const tags = page.getByRole("combobox", { name: "Tags (comma-separated)" });

  await test.step("typing part of it suggests it", async () => {
    await page.getByRole("navigation", { name: "App" }).getByRole("link", { name: "Recipes" }).click();
    await page.getByRole("link", { name: "+ New recipe" }).click();
    await expect(page.getByRole("heading", { name: "New recipe" })).toBeVisible();
    await page.getByLabel("Title").fill(title);
    await page.getByLabel("Description").fill("Picks a suggested tag.");
    await tags.fill(`dinner, ${stamp}`);
    await expect(page.getByRole("option", { name: existing })).toBeVisible();
    await page.screenshot({ path: test.info().outputPath("suggested.png") });
  });

  await test.step("choosing it fills it in, and a new tag can follow", async () => {
    await page.getByRole("option", { name: existing }).click();
    await expect(tags).toHaveValue(`dinner, ${existing}, `);
    await tags.pressSequentially(`brand-new-${stamp}`);
    await page.getByLabel("Ingredient 1 name").fill("water");
    await page.getByLabel("Step 1").fill("Mix.");
    await page.screenshot({ path: test.info().outputPath("chosen.png") });
  });

  await test.step("the recipe saves with all three tags", async () => {
    await page.getByRole("button", { name: "Create recipe" }).click();
    await expect(page.getByRole("heading", { name: title, level: 1 })).toBeVisible();
    const main = page.locator("main");
    await expect(main.getByText(existing, { exact: true })).toBeVisible();
    await expect(main.getByText(`brand-new-${stamp}`, { exact: true })).toBeVisible();
    await expect(main.getByText("dinner", { exact: true })).toBeVisible();
  });
});
