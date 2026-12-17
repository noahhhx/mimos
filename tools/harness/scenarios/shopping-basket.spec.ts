import { apiAs, browserWeek, expect, register, test } from "./fixtures.ts";

/**
 * A ticked item leaves its aisle for one basket at the bottom of the whole
 * list, below every aisle still to shop, and goes back when unticked.
 */
test("a ticked item goes to the basket at the bottom of the list", async ({ page }) => {
  await register(page, `shopping-basket-${Date.now().toString(36)}`);
  const api = await apiAs(page);
  const { monday } = await browserWeek(page);
  await api("POST", `/api/v1/plans/${monday}/entries`, {
    date: monday,
    mealType: "SNACK",
    food: { catalogSlug: "banana" },
    servings: 2,
  });
  await api("POST", `/api/v1/plans/${monday}/shopping-list/items`, { name: "bin bags" });

  await page.goto(`/app/shopping-list?week=${monday}`);
  const headings = page.locator("section.aisle h2");
  const rows = page.locator(".shopping-items li");
  const banana = rows.filter({ hasText: "Banana" });

  await test.step("nothing ticked: the banana's aisle comes first, and there is no basket", async () => {
    await expect(rows.first()).toContainText("Banana");
    await expect(rows.last()).toContainText("bin bags");
    await expect(page.getByRole("heading", { name: "In the basket" })).toHaveCount(0);
    await page.screenshot({ path: test.info().outputPath("before.png"), fullPage: true });
  });

  await test.step("tick the banana: it goes below the bin bags, into the basket", async () => {
    await banana.getByRole("checkbox").check();
    await expect(headings.last()).toHaveText("In the basket");
    await expect(page.getByRole("heading", { name: "Produce" })).toHaveCount(0);
    await expect(rows.last()).toContainText("Banana");
    await expect(rows.first()).toContainText("bin bags");
    await page.screenshot({ path: test.info().outputPath("ticked.png"), fullPage: true });
    const desktop = page.viewportSize();
    await page.setViewportSize({ width: 390, height: 844 });
    await page.screenshot({ path: test.info().outputPath("ticked-phone.png"), fullPage: true });
    if (desktop) await page.setViewportSize(desktop);
  });

  await test.step("after a reload it is still in the basket", async () => {
    await page.reload();
    await expect(headings.last()).toHaveText("In the basket");
    await expect(rows.last()).toContainText("Banana");
    await expect(banana.getByRole("checkbox")).toBeChecked();
  });

  await test.step("untick it: it goes back to its aisle and the basket goes", async () => {
    await banana.getByRole("checkbox").uncheck();
    await expect(rows.first()).toContainText("Banana");
    await expect(page.getByRole("heading", { name: "In the basket" })).toHaveCount(0);
  });
});
