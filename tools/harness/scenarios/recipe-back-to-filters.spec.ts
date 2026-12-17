import { expect, test, apiAs } from "./fixtures.ts";

/**
 * A recipe's back link returns to the recipe list as it was left: the tag
 * filter stays on, and the trail names it.
 */
test("goes back to the filtered recipe list", async ({ loggedInPage: page }) => {
  const api = await apiAs(page);
  const stamp = Date.now();
  const tag = `back-${stamp}`;
  const ids: string[] = [];

  await test.step("create recipes", async () => {
    for (const [title, tags] of [
      [`Back Curry ${stamp}`, [tag, "curry"]],
      [`Back Soup ${stamp}`, [tag, "soup"]],
    ] as const) {
      const created = await api<{ id: string }>("POST", "/api/v1/recipes", {
        title,
        description: "Created by the recipe-back-to-filters harness scenario.",
        servings: 2,
        tags,
        nutrition: {},
        nutritionSource: "MANUAL",
        ingredients: [{ name: "water", quantity: 100, unit: "g" }],
        steps: [{ instruction: "Mix." }],
      });
      ids.push(created.id);
    }
  });

  try {
    await test.step("filter the list by tag", async () => {
      await page.getByRole("navigation", { name: "App" }).getByRole("link", { name: "Recipes" }).click();
      await page.getByRole("tab", { name: /My recipes/ }).click();
      await page.getByRole("button", { name: tag }).click();
      await page.getByRole("button", { name: "curry" }).click();
      await expect(page.locator(".recipe-list h2")).toHaveText([`Back Curry ${stamp}`]);
      await expect(page).toHaveURL(/tag=curry/);
      await page.screenshot({ path: test.info().outputPath("filtered-list.png") });
    });

    await test.step("open a recipe; the trail names the filters", async () => {
      await page.getByRole("link", { name: `Back Curry ${stamp}` }).click();
      const trail = page.getByRole("navigation", { name: "Recipes followed" });
      await expect(trail).toContainText("curry");
      await expect(trail).toContainText(`Back Curry ${stamp}`);
      await page.screenshot({ path: test.info().outputPath("recipe-trail.png") });
    });

    await test.step("go back to the same filters", async () => {
      await page
        .getByRole("navigation", { name: "Recipes followed" })
        .getByRole("link", { name: /^Recipes/ })
        .click();
      await expect(page.getByRole("button", { name: "curry" })).toHaveAttribute("aria-pressed", "true");
      await expect(page.locator(".recipe-list h2")).toHaveText([`Back Curry ${stamp}`]);
      await page.screenshot({ path: test.info().outputPath("back-to-filters.png") });
    });
  } finally {
    await test.step("delete created recipes", async () => {
      for (const id of ids) {
        await api("DELETE", `/api/v1/recipes/${id}`);
      }
    });
  }
});
