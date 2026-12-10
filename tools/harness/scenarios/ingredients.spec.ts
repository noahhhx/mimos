import { apiAs, expect, register, test } from "./fixtures.ts";

type Entry = { name: string; isShared: boolean; nutrition: { calories: number } };

/**
 * The Ingredients tab (ADR-0016): the household's own ingredients, added,
 * changed, and deleted on their own page.
 */
test("adds, edits, and deletes an ingredient of your own", async ({ page }) => {
  await register(page, `ingredients-${Date.now().toString(36)}`);
  const api = await apiAs(page);
  const own = async () => (await api<Entry[]>("GET", "/api/v1/ingredients")).filter((each) => !each.isShared);

  await page.goto("/app/ingredients");

  await test.step("starts empty", async () => {
    await expect(page.getByText("These are ingredients you add beyond the shared ones.")).toBeVisible();
    await page.screenshot({ path: test.info().outputPath("ingredients-empty-desktop.png") });
  });

  await test.step("add one", async () => {
    await page.getByRole("button", { name: "Add ingredient" }).click();
    const form = page.getByRole("group", { name: "New ingredient" });
    await form.getByLabel("Name").fill("Oat milk");
    await form.getByLabel("Nutrition per").selectOption("PER_100_ML");
    await form.getByLabel("Calories").fill("45");
    await form.getByLabel("Protein g").fill("1");
    await form.getByLabel("Carbs g").fill("6.5");
    await form.getByLabel("Fat g").fill("1.5");
    await form.getByRole("button", { name: "Save ingredient" }).click();
    await expect(page.getByText("Oat milk")).toBeVisible();
    await expect(page.getByText("Per 100 ml: 45 kcal")).toBeVisible();
    expect(await own()).toMatchObject([{ name: "Oat milk", nutrition: { calories: 45 } }]);
    await page.screenshot({ path: test.info().outputPath("ingredients-desktop.png") });
    await page.setViewportSize({ width: 390, height: 844 });
    await page.screenshot({ path: test.info().outputPath("ingredients-390.png") });
    await page.setViewportSize({ width: 1280, height: 800 });
  });

  await test.step("edit its name and a value", async () => {
    await page.getByRole("button", { name: "Edit Oat milk" }).click();
    const form = page.getByRole("group", { name: "Edit ingredient" });
    await form.getByLabel("Name").fill("Barista oat milk");
    await form.getByLabel("Calories").fill("55");
    await page.screenshot({ path: test.info().outputPath("ingredients-edit-desktop.png") });
    await form.getByRole("button", { name: "Save changes" }).click();
    await expect(page.getByText("Barista oat milk")).toBeVisible();
    await expect(page.getByText("Per 100 ml: 55 kcal")).toBeVisible();
    expect(await own()).toMatchObject([{ name: "Barista oat milk", nutrition: { calories: 55 } }]);
  });

  await test.step("delete it", async () => {
    page.once("dialog", (dialog) => void dialog.accept());
    await page.getByRole("button", { name: "Delete Barista oat milk" }).click();
    await expect(page.getByText("Barista oat milk")).toHaveCount(0);
    await expect(page.getByText("These are ingredients you add beyond the shared ones.")).toBeVisible();
    expect(await own()).toEqual([]);
  });
});
