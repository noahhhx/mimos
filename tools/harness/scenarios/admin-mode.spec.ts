import type { Page } from "@playwright/test";

import { apiAs, expect, register, test } from "./fixtures.ts";

/** The screen at 1280 px and at 390 px, saved to the run as `<name>-desktop.png` and `<name>-390.png`. */
async function capture(page: Page, name: string): Promise<void> {
  for (const [size, viewport] of [
    ["390", { width: 390, height: 844 }],
    ["desktop", { width: 1280, height: 800 }],
  ] as const) {
    await page.setViewportSize(viewport);
    await page.screenshot({ path: test.info().outputPath(`${name}-${size}.png`), animations: "disabled" });
  }
}

/**
 * Admin mode is on by default. Off, the controls that manage the recipe
 * book are gone; reading, rating, planning and URLs still work.
 */
test("admin mode hides the recipe book controls and brings them back", async ({ page }) => {
  const stamp = Date.now().toString(36);
  const title = `Soup ${stamp}`;
  await register(page, `admin-mode-${stamp}`);
  const api = await apiAs(page);
  await page.setViewportSize({ width: 1280, height: 800 });

  const own = await api<{ id: string }>("POST", "/api/v1/recipes", {
    title,
    description: "Set up by the harness's admin-mode scenario.",
    servings: 4,
    tags: ["soup"],
    nutrition: {},
    nutritionSource: "MANUAL",
    ingredients: [{ quantity: 500, name: "tomatoes" }],
    steps: [{ instruction: "Simmer." }],
  });
  const makeTab = (name: string) =>
    api<{ id: string }>("POST", "/api/v1/recipe-collections", {
      name,
      tags: [],
      filterTags: [],
      recipeIds: [own.id],
    });
  const salads = await makeTab("Salads");
  await makeTab("Stews");
  const [library] = await api<{ id: string; title: string }[]>("GET", "/api/v1/recipes/library");
  expect(library, "the library has a recipe").toBeDefined();

  const tabs = page.getByRole("tablist");
  const recipe = page.locator("article.recipe");
  const heading = (name: string) => recipe.getByRole("heading", { name, level: 1 });
  const admin = page.getByRole("switch", { name: "Admin mode" });
  const nav = page.getByRole("navigation", { name: "App" });
  const ingredients = nav.getByRole("link", { name: "Ingredients" });
  const button = (name: string) => page.getByRole("button", { name });
  const link = (name: string) => page.getByRole("link", { name });

  const setAdmin = async (on: boolean) => {
    // Not the switch's visibility: a closing menu still shows it while it fades.
    const profile = page.getByRole("button", { name: "Profile" });
    if ((await profile.getAttribute("aria-expanded")) !== "true") {
      await profile.click();
    }
    await expect(admin).toBeVisible();
    if ((await admin.getAttribute("aria-checked")) !== String(on)) {
      await admin.click();
    }
    await expect(admin).toHaveAttribute("aria-checked", String(on));
    // The menu stays open.
    await expect(admin).toBeVisible();
  };

  const present = async (on: boolean, ...locators: ReturnType<Page["locator"]>[]) => {
    for (const l of locators) {
      if (on) {
        await expect(l).toBeVisible();
      } else {
        await expect(l).toHaveCount(0);
      }
    }
  };

  const listControls = (on: boolean) => present(on, link("+ New tab"), link("+ New recipe"), ingredients);

  await test.step("on by default: the list, an open tab, the gallery and the nav", async () => {
    await page.goto("/app/recipes?tab=mine");
    await expect(tabs.getByRole("tab", { name: /^My recipes \(1\)$/ })).toBeVisible();
    await listControls(true);
    await expect(button("Hide tab")).toBeVisible();
    await capture(page, "list-on");

    await page.goto(`/app/recipes?tab=${salads.id}`);
    await expect(tabs.getByRole("tab", { name: "Salads", selected: true })).toBeVisible();
    await present(true, link("Edit tab"), button("Open by default"), button("Hide tab"));

    await page.goto("/app/recipes?tab=tabs");
    await expect(page.getByRole("list", { name: "Tabs" })).toBeVisible();
    await present(true, page.getByRole("link", { name: /New tab/ }).last());
  });

  await test.step("on by default: your recipe and a library recipe", async () => {
    await page.goto(`/app/recipes/${own.id}`);
    await expect(heading(title)).toBeVisible();
    await present(true, button("Share"), button("Edit"), button("Duplicate"), button("Delete"));
    await capture(page, "recipe-on");

    await page.goto(`/app/recipes/${library!.id}`);
    await expect(heading(library!.title)).toBeVisible();
    await present(true, button("Duplicate"), link("Public page"), page.getByText("Library recipes are read-only."));
  });

  await test.step("a revealed hidden tab is in the bar", async () => {
    await page.goto("/app/recipes");
    await tabs.getByRole("tab", { name: "Stews" }).click();
    await button("Hide tab").click();
    await tabs.getByRole("tab", { name: /^My recipes/ }).click();
    await expect(tabs.getByRole("tab", { name: "Stews" })).toHaveCount(0);
    await button("Show hidden (1)").click();
    await expect(tabs.getByRole("tab", { name: "Stews" })).toBeVisible();
  });

  await test.step("switch it off in the profile menu", async () => {
    await setAdmin(true);
    await capture(page, "menu-on");
    await setAdmin(false);
    await capture(page, "menu-off");
    await page.keyboard.press("Escape");
    await expect(admin).toHaveCount(0);
  });

  await test.step("off: the list, even with the hidden tab revealed before", async () => {
    await expect(tabs.getByRole("tab", { name: /^My recipes/ })).toBeVisible();
    await listControls(false);
    await expect(tabs.getByRole("tab", { name: "Stews" })).toHaveCount(0);
    await expect(tabs.getByRole("button", { name: /^(Show hidden|Hide again)/ })).toHaveCount(0);
    await expect(button("Hide tab")).toHaveCount(0);
    await expect(page.getByRole("searchbox", { name: "Search recipes" })).toBeVisible();
    await expect(page.getByRole("combobox", { name: "Sort by" })).toBeVisible();
    await capture(page, "list-off");
  });

  await test.step("off: it survives a reload", async () => {
    await page.reload();
    await expect(tabs.getByRole("tab", { name: /^My recipes/ })).toBeVisible();
    await listControls(false);
    await expect(tabs.getByRole("tab", { name: "Stews" })).toHaveCount(0);
    await expect(button("Show hidden (1)")).toHaveCount(0);
  });

  await test.step("off: the Ingredients link does not flash before the page's scripts run", async () => {
    await page.route("**/_next/**/*.js*", (route) => route.abort());
    await page.reload();
    await expect(nav.getByRole("link", { name: "Kitchen" })).toBeVisible();
    await expect(nav.locator('a[href="/app/ingredients"]')).toHaveCount(1);
    await expect(ingredients).toBeHidden();
    await page.unroute("**/_next/**/*.js*");
  });

  await test.step("off: an open tab and the gallery", async () => {
    await page.goto(`/app/recipes?tab=${salads.id}`);
    await expect(tabs.getByRole("tab", { name: "Salads", selected: true })).toBeVisible();
    await expect(page.getByRole("link", { name: title })).toBeVisible();
    await present(false, link("Edit tab"), button("Open by default"), button("Hide tab"));

    await page.goto("/app/recipes?tab=tabs");
    await expect(page.getByRole("list", { name: "Tabs" }).getByRole("link", { name: /Salads/ })).toBeVisible();
    await present(false, page.getByRole("link", { name: /New tab/ }));
  });

  await test.step("off: your recipe keeps its label, rating and servings", async () => {
    await page.goto(`/app/recipes/${own.id}`);
    await expect(heading(title)).toBeVisible();
    await present(false, button("Share"), button("Edit"), button("Duplicate"), button("Delete"));
    await expect(page.getByText("Your recipe")).toBeVisible();
    await expect(page.getByRole("group", { name: "Rating" })).toBeVisible();
    await expect(recipe).toContainText("Serves 4");
    await capture(page, "recipe-off");
  });

  await test.step("off: a library recipe", async () => {
    await page.goto(`/app/recipes/${library!.id}`);
    await expect(heading(library!.title)).toBeVisible();
    await present(false, button("Duplicate"), link("Public page"), page.getByText("Library recipes are read-only."));
    await expect(page.getByText("Library recipe", { exact: true })).toBeVisible();
  });

  await test.step("off: the Ingredients page still opens by URL", async () => {
    await page.goto("/app/ingredients");
    await expect(page.getByRole("heading", { name: "Ingredients", level: 1 })).toBeVisible();
    await expect(ingredients).toHaveCount(0);
  });

  await test.step("switching off with the edit form open keeps the typed text", async () => {
    await setAdmin(true);
    await page.goto(`/app/recipes/${own.id}`);
    await expect(heading(title)).toBeVisible();
    await button("Edit").click();
    await page.getByLabel("Title").fill("Unsaved title");
    await setAdmin(false);
    await expect(page.getByLabel("Title")).toHaveValue("Unsaved title");
    await button("Cancel").click();
    await expect(heading(title)).toBeVisible();
    await present(false, button("Edit"));
  });

  await test.step("on again: everything is back", async () => {
    await setAdmin(true);
    await present(true, button("Share"), button("Edit"), button("Duplicate"), button("Delete"), ingredients);
    await page.goto("/app/recipes");
    await expect(tabs.getByRole("tab", { name: /^My recipes/ })).toBeVisible();
    await listControls(true);
    await expect(button("Show hidden (1)")).toBeVisible();
  });
});
