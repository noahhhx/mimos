import { expect, register, test } from "./fixtures.ts";

/**
 * Step away from the current week on the shopping list, as on the plan,
 * and "This week" brings you back.
 */
test("returns to this week's list after stepping to other weeks", async ({ page }) => {
  await register(page, `shopping-week-${Date.now().toString(36)}`);
  await page.goto("/app/shopping-list");
  const eyebrow = page.getByText(/^Week of /);
  const thisWeek = (await eyebrow.textContent()) ?? "";

  await page.getByRole("button", { name: "Next →" }).click();
  await page.getByRole("button", { name: "Next →" }).click();
  await expect(eyebrow).not.toHaveText(thisWeek);
  await page.getByRole("button", { name: "This week", exact: true }).click();
  await expect(eyebrow).toHaveText(thisWeek);

  await page.getByRole("button", { name: "← Previous" }).click();
  await expect(eyebrow).not.toHaveText(thisWeek);
  await page.getByRole("button", { name: "This week", exact: true }).click();
  await expect(eyebrow).toHaveText(thisWeek);
});
