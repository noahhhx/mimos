import { expect, register, test } from "./fixtures.ts";

test("hides a recipe tab, keeps it hidden across a reload, and shows it again", async ({ page }) => {
  await register(page, `hide-${Date.now().toString(36)}`);
  const tabs = page.getByRole("tablist");
  const library = tabs.getByRole("tab", { name: /^Library/ });
  const hideTab = page.getByRole("button", { name: "Hide tab" });

  const shoot = async (name: string) => {
    await page.screenshot({ path: test.info().outputPath(`${name}-desktop.png`) });
    await page.setViewportSize({ width: 390, height: 844 });
    await page.screenshot({ path: test.info().outputPath(`${name}-390.png`) });
    await page.setViewportSize({ width: 1280, height: 800 });
  };

  await page.goto("/app/recipes");
  await test.step("both built-in tabs show, with nothing to reveal", async () => {
    await expect(tabs.getByRole("tab")).toHaveText([/^My recipes/, /^Library/]);
    await expect(tabs.getByRole("button", { name: /^Show hidden/ })).toHaveCount(0);
    await shoot("before-hiding");
  });

  await test.step("hide Library from its own tab", async () => {
    await library.click();
    await expect(hideTab).toHaveAttribute("aria-pressed", "false");
    await hideTab.click();
    await expect(hideTab).toHaveAttribute("aria-pressed", "true");
    // The open tab stays until you leave it.
    await expect(library).toBeVisible();
    await tabs.getByRole("tab", { name: /^My recipes/ }).click();
    await expect(library).toHaveCount(0);
    await expect(tabs.getByRole("button", { name: "Show hidden (1)" })).toBeVisible();
    await shoot("after-hiding");
  });

  await test.step("it stays hidden after a reload", async () => {
    await page.reload();
    await expect(tabs.getByRole("tab", { name: /^My recipes/ })).toBeVisible();
    await expect(library).toHaveCount(0);
  });

  await test.step("Show hidden brings it back, dimmed, and it opens", async () => {
    await tabs.getByRole("button", { name: "Show hidden (1)" }).click();
    await expect(library).toBeVisible();
    await shoot("hidden-revealed");
    await library.click();
    await expect(hideTab).toHaveAttribute("aria-pressed", "true");
  });

  await test.step("unpressing Hide tab puts it back for good", async () => {
    await hideTab.click();
    await expect(hideTab).toHaveAttribute("aria-pressed", "false");
    await expect(tabs.getByRole("button", { name: /^(Show hidden|Hide again)/ })).toHaveCount(0);
    await tabs.getByRole("tab", { name: /^My recipes/ }).click();
    await page.reload();
    await expect(library).toBeVisible();
  });
});
