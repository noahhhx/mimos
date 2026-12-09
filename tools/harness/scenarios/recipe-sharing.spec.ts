import { endpoints, passwordOf } from "../src/config.ts";
import { apiAs, expect, test } from "./fixtures.ts";

/**
 * Sharing a recipe by link (ADR-0037). `test` writes a focaccia and a
 * sandwich that uses it, and shares the sandwich from its page. A signed-out
 * browser opens the link, reads the recipe, and follows the sandwich's
 * focaccia line to the sub-recipe under the same link. It then signs in as
 * `test2` from the page's Add button and imports: both recipes appear in
 * `test2`'s recipes, the sandwich's line linking to the copied focaccia.
 * Last, `test` stops sharing and the link stops working.
 */
test("share a recipe by link, read it signed out, import it, and stop sharing", async ({
  loggedInPage: page,
  browser,
}, testInfo) => {
  test.slow();
  const stamp = Date.now().toString(36);
  const focaccia = `Harness shared focaccia ${stamp}`;
  const sandwich = `Harness shared sandwich ${stamp}`;
  const api = await apiAs(page);

  const input = (title: string, ingredients: unknown[], steps: string[]) => ({
    title,
    description: `Written by the harness's recipe-sharing scenario, ${title}.`,
    servings: 2,
    tags: [],
    nutrition: {},
    nutritionSource: "MANUAL",
    ingredients,
    steps: steps.map((instruction) => ({ instruction })),
  });

  await test.step("write a focaccia and a sandwich that uses it", async () => {
    const created = await api<{ id: string }>(
      "POST",
      "/api/v1/recipes",
      input(focaccia, [{ quantity: 500, unit: "g", name: "Flour" }], ["Mix, prove, and bake."]),
    );
    await api(
      "POST",
      "/api/v1/recipes",
      input(
        sandwich,
        [
          { quantity: 2, unit: "servings", name: "Shared focaccia", recipeId: created.id },
          { quantity: 2, name: "Tomatoes" },
        ],
        ["Split the focaccia and fill it."],
      ),
    );
  });

  let link = "";
  await test.step("share the sandwich from its page", async () => {
    await page.goto("/app/recipes");
    await page
      .getByRole("link", { name: new RegExp(sandwich) })
      .first()
      .click();
    await expect(page.getByRole("heading", { name: sandwich, level: 1 })).toBeVisible();
    await expect(page.getByRole("button", { name: "Share by link" })).toHaveCount(0);
    await page.getByRole("button", { name: "Share", exact: true }).click();
    await page.getByRole("button", { name: "Share by link" }).click();
    link = await page.getByLabel("Share link").inputValue();
    expect(link).toMatch(/\/shared\/[A-Za-z0-9_-]{43}$/);
    await expect(page.getByRole("button", { name: "Stop sharing" })).toBeVisible();
  });

  const guestContext = await browser.newContext({
    baseURL: endpoints().web,
    recordHar: { path: testInfo.outputPath("guest.har"), content: "embed" },
  });
  const guest = await guestContext.newPage();
  try {
    await test.step("a signed-out visitor reads the recipe and follows the sub-recipe", async () => {
      await guest.goto(link);
      const recipe = guest.locator("article.recipe");
      await expect(recipe.getByRole("heading", { name: sandwich, level: 1 })).toBeVisible();
      await expect(guest.locator('meta[name="robots"]')).toHaveAttribute("content", /noindex/);
      await recipe.getByRole("link", { name: "Shared focaccia" }).click();
      await expect(guest).toHaveURL(/\/shared\/[A-Za-z0-9_-]{43}\/recipes\/[0-9a-f-]{36}$/);
      await expect(guest.locator("article.recipe").getByRole("heading", { name: focaccia, level: 1 })).toBeVisible();
      await guest.getByRole("link", { name: new RegExp(`← ${sandwich}`) }).click();
      await expect(guest.locator("article.recipe").getByRole("heading", { name: sandwich, level: 1 })).toBeVisible();
    });

    await test.step("sign in as test2 from the Add link and import", async () => {
      await guest.getByRole("link", { name: "Add it to your recipes" }).click();
      await expect(guest.getByRole("heading", { name: "Add a shared recipe" })).toBeVisible();
      await guest.getByRole("button", { name: "Sign in" }).click();
      await guest.locator("#username").fill("test2");
      await guest.locator("#password").fill(passwordOf("test2") ?? "");
      await guest.locator("#kc-login").click();
      await expect(guest.getByRole("heading", { name: `Add “${sandwich}” to your recipes?` })).toBeVisible();
      await expect(guest.getByText(`A copy of each recipe it uses: ${focaccia}.`)).toBeVisible();
      await guest.getByRole("button", { name: "Add to my recipes" }).click();
      await expect(guest).toHaveURL(/\/app\/recipes\/[0-9a-f-]{36}$/);
      await expect(guest.locator("article.recipe").getByRole("heading", { name: sandwich, level: 1 })).toBeVisible();
    });

    await test.step("the copy links to its own focaccia", async () => {
      const copy = guest.locator("article.recipe");
      await copy.getByRole("link", { name: "Shared focaccia" }).click();
      await expect(guest.locator("article.recipe").getByRole("heading", { name: focaccia, level: 1 })).toBeVisible();
      await expect(guest).toHaveURL(/\/app\/recipes\/[0-9a-f-]{36}\?via=/);
    });

    await test.step("stopping the share ends the link", async () => {
      await page.getByRole("button", { name: "Stop sharing" }).click();
      await expect(page.getByRole("button", { name: "Share by link" })).toBeVisible();
      const gone = await guestContext.request.get(link);
      expect(gone.status()).toBe(404);
    });
  } finally {
    await guestContext.close();
  }
});
