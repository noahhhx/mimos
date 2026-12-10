import type { Locator } from "@playwright/test";

import { apiAs, expect, register, test } from "./fixtures.ts";

/**
 * Typing "egg" offers the Egg ingredient before the recipe "Fresh egg pasta"
 * and never "Salt and pepper chicken", which only has egg as an ingredient.
 * It holds in the Plan meal picker, the recipe form's ingredient picker and
 * the Log's What search alike: one ranking, wherever food is searched.
 */
test("ranks egg the same in the plan, recipe and log pickers", async ({ page }) => {
  const stamp = Date.now().toString(36);
  const pasta = "Fresh egg pasta";
  const chicken = "Salt and pepper chicken";
  await register(page, `food-search-${stamp}`);
  const api = await apiAs(page);
  const recipe = (title: string, ingredients: object[]) =>
    api("POST", "/api/v1/recipes", {
      title,
      description: "Set up by the harness's food-search scenario.",
      servings: 2,
      tags: [],
      nutrition: {},
      nutritionSource: "MANUAL",
      ingredients,
      steps: [{ instruction: "Cook." }],
    });

  await test.step("a recipe titled egg, and one that only has an egg line", async () => {
    await recipe(pasta, [{ quantity: 200, unit: "g", name: "flour" }]);
    await recipe(chicken, [{ quantity: 2, name: "Egg", catalogSlug: "egg" }]);
  });

  /**
   * Waits for the pasta to be offered, then checks the order: the options'
   * text, each starting with the option's own name, so Egg is the one that
   * is "Egg" itself, not "Egg noodles", "Egg white" or "Eggplant".
   */
  const expectEggFirst = async (options: Locator) => {
    await expect(options.filter({ hasText: pasta }).first()).toBeVisible();
    const names = (await options.allTextContents()).map((text) => text.trim());
    const egg = names.findIndex((name) => /^Egg(?![a-z]| [a-z])/.test(name));
    const fresh = names.findIndex((name) => name.startsWith(pasta));
    expect(egg, `Egg is offered in ${JSON.stringify(names)}`).toBeGreaterThanOrEqual(0);
    // Soft, so a failure in one picker does not hide the others'.
    expect.soft(egg, `Egg comes before ${pasta} in ${JSON.stringify(names)}`).toBeLessThan(fresh);
    expect
      .soft(
        names.filter((name) => name.startsWith(chicken)),
        `${chicken} is not offered in ${JSON.stringify(names)}`,
      )
      .toEqual([]);
  };

  await test.step("the Plan meal picker", async () => {
    await page.goto("/app/plan");
    await page
      .getByRole("button", { name: /^Add Dinner for / })
      .first()
      .click();
    const picker = page.getByRole("dialog", { name: "Pick a meal" });
    await picker.getByRole("searchbox").fill("egg");
    const options = picker.locator(".picker-results li button");
    await expectEggFirst(options);
    await page.screenshot({ path: test.info().outputPath("plan-picker-desktop.png") });
    await page.setViewportSize({ width: 390, height: 844 });
    await expect(picker).toBeVisible();
    await page.screenshot({ path: test.info().outputPath("plan-picker-390.png") });
    await page.setViewportSize({ width: 1280, height: 720 });
  });

  await test.step("the recipe form's ingredient picker", async () => {
    await page.goto("/app/recipes/new");
    await page.getByLabel("Ingredient 1 name").fill("egg");
    const options = page.getByRole("listbox").getByRole("option");
    await expectEggFirst(options);
    await page.screenshot({ path: test.info().outputPath("recipe-picker-desktop.png") });
  });

  await test.step("the Log's What search", async () => {
    await page.goto("/app/log");
    await page.getByLabel("What").fill("egg");
    const options = page.getByRole("listbox").getByRole("option");
    await expectEggFirst(options);
    await page.screenshot({ path: test.info().outputPath("log-what-desktop.png") });
  });
});
