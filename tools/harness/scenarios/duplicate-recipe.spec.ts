import type { Page } from "@playwright/test";

import { apiAs, expect, register, test } from "./fixtures.ts";

/** The screen at desktop width and at 390 px, saved to the run as `<name>-<size>.png`. */
async function capture(page: Page, name: string): Promise<void> {
  const desktop = page.viewportSize() ?? { width: 1280, height: 720 };
  for (const [size, viewport] of [
    ["desktop", desktop],
    ["phone", { width: 390, height: 844 }],
  ] as const) {
    await page.setViewportSize(viewport);
    await page.screenshot({ path: test.info().outputPath(`${name}-${size}.png`) });
  }
  await page.setViewportSize(desktop);
}

/**
 * Duplicate your own recipe from its page and land on the numbered copy,
 * edit the copy and see the original unchanged, then duplicate a library
 * recipe into a personal one.
 */
test("duplicates a recipe, edits the copy, and copies a library recipe", async ({ page }) => {
  const stamp = Date.now().toString(36);
  const title = `Bread ${stamp}`;
  await register(page, `duplicate-recipe-${stamp}`);
  const api = await apiAs(page);
  const recipe = page.locator("article.recipe");
  const heading = (name: string) => recipe.getByRole("heading", { name, level: 1 });
  const duplicate = page.getByRole("button", { name: "Duplicate" });

  const original = await api<{ id: string }>("POST", "/api/v1/recipes", {
    title,
    description: "Set up by the harness's duplicate-recipe scenario.",
    servings: 4,
    tags: ["bread"],
    nutrition: {},
    nutritionSource: "MANUAL",
    ingredients: [{ quantity: 500, unit: "g", name: "flour" }],
    steps: [{ instruction: "Bake it." }],
  });

  await test.step("the recipe page offers Duplicate", async () => {
    await page.goto(`/app/recipes/${original.id}`);
    await expect(heading(title)).toBeVisible();
    await expect(duplicate).toBeVisible();
    await capture(page, "recipe");
  });

  await test.step("one click opens the copy, titled with a number", async () => {
    await duplicate.click();
    await expect(heading(`${title} (1)`)).toBeVisible();
    await expect(page).not.toHaveURL(new RegExp(original.id));
    await expect(page.getByRole("alert").filter({ hasText: "Could not" })).toHaveCount(0);
    await expect(duplicate).toBeEnabled();
    await expect(recipe).toContainText("flour");
    await expect(recipe).toContainText("Bake it.");
    await capture(page, "copy");
  });

  await test.step("the copy is an ordinary recipe: edit and save it", async () => {
    await page.getByRole("button", { name: "Edit" }).click();
    await page.getByLabel("Title").fill(`${title} with seeds`);
    await page.getByLabel("Servings", { exact: true }).fill("6");
    await page.getByRole("button", { name: "Save" }).click();
    await expect(heading(`${title} with seeds`)).toBeVisible();
  });

  await test.step("the original is unchanged", async () => {
    await page.goto(`/app/recipes/${original.id}`);
    await expect(heading(title)).toBeVisible();
    await expect(recipe).toContainText("Serves 4");
  });

  await test.step("duplicate a library recipe into a personal one", async () => {
    const [first] = await api<{ id: string; title: string }[]>("GET", "/api/v1/recipes/library");
    expect(first, "the library has a recipe").toBeDefined();
    await page.goto(`/app/recipes/${first!.id}`);
    await expect(heading(first!.title)).toBeVisible();
    await capture(page, "library");
    await page.getByRole("button", { name: "Duplicate" }).click();
    await expect(heading(`${first!.title} (1)`)).toBeVisible();
    await expect(page.getByRole("button", { name: "Edit" })).toBeVisible();
    await expect(page.getByText("Your recipe")).toBeVisible();
  });
});
