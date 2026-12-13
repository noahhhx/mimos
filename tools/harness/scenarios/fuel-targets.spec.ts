import type { Locator, Page } from "@playwright/test";

import { endpoints } from "../src/config.ts";
import { apiAs, browserWeek, expect, grouped, planLedger, register, test } from "./fixtures.ts";

const golden = {
  enabled: true,
  weightKg: 70,
  sex: "MALE",
  bodyFatPercent: 15,
  ftpWatts: 280,
  goal: "FUEL",
  proteinGPerKg: 1.6,
};

test("the plan shows each day's fuel once targets are on", async ({ page }) => {
  await register(page, `fuel-plan-${Date.now().toString(36)}`);
  const nav = page.getByRole("navigation", { name: "App" });
  const plan = planLedger(page);

  await test.step("targets off: no day shows its fuel or training", async () => {
    await nav.getByRole("link", { name: "Plan" }).click();
    await expect(plan.table.getByRole("columnheader")).toHaveCount(7);
    await expect(plan.planned(0)).toHaveAccessibleName(/: nothing yet$/);
    await expect(plan.table.getByRole("button", { name: /^Training for / })).toHaveCount(0);
    const monday = await plan.openDay(0);
    await expect(monday).not.toContainText("Fuel for the day");
    await expect(monday.getByRole("group", { name: /^Training for / })).toHaveCount(0);
  });

  await test.step("the golden profile is saved from the Fuel page", async () => {
    const banner = page.getByRole("banner");
    await banner.getByRole("button", { name: "Profile" }).click();
    await banner.getByRole("link", { name: "Fuel", exact: true }).click();
    await page.getByRole("checkbox", { name: "Show fuel targets" }).check();
    await page.getByRole("spinbutton", { name: "Weight (kg)" }).fill("70");
    await page.getByRole("radio", { name: "Male", exact: true }).check();
    await page.getByRole("spinbutton", { name: "Body fat (%)" }).fill("15");
    await page.getByRole("spinbutton", { name: "FTP (watts)" }).fill("280");
    await page.getByRole("radio", { name: "Fuel my training" }).check();
    await page.getByRole("button", { name: "Save" }).click();
    await expect(page.getByRole("form", { name: "Fuel profile" }).getByRole("status")).toHaveText("Saved.");
  });

  await test.step("Monday reads Fuel for the day: 2,678 kcal and 350 g carbs", async () => {
    await nav.getByRole("link", { name: "Plan" }).click();
    await expect(page.getByRole("tablist", { name: "Whose meals" }), "a household of one has no toggle").toHaveCount(0);
    await expect(plan.table.getByRole("button", { name: /^Training for / })).toHaveCount(7);
    await expect(plan.planned(0)).toHaveAccessibleName(/: nothing yet of 2,678 kcal$/);
    const monday = await plan.openDay(0);
    const fuel = fuelRow(monday);
    await expect(fuel.getByRole("rowheader")).toHaveText("Fuel for the day");
    await expect(fuel.getByRole("cell").nth(0)).toHaveText("2,678");
    await expect(fuel.getByRole("cell").nth(2)).toHaveText("350 g");
  });

  await test.step("every day's line matches the API", async () => {
    const api = await apiAs(page);
    await expectLinesMatchApi(page, api);
  });

  const api = await apiAs(page);
  const tuesdayInspector = await plan.openDay(1);
  const tuesdayFuel = fuelRow(tuesdayInspector).getByRole("cell");
  const tuesdayTraining = tuesdayInspector.getByRole("group", { name: /^Training for / });
  const tuesday = await tuesdayDay(page, api);
  const restDayText = targetText(tuesday.target!);
  expect(tuesday.target!.basis.loadBand, "a day without training is LIGHT").toBe("LIGHT");

  await test.step("a 0- or 1441-minute session is refused under the field and nothing is added", async () => {
    await tuesdayTraining.getByRole("button", { name: /^Add training for / }).click();
    const form = tuesdayTraining.getByRole("form", { name: /^Add training for / });
    for (const minutes of ["0", "1441"]) {
      await form.getByRole("spinbutton", { name: "Minutes" }).fill(minutes);
      await form.getByRole("button", { name: "Add", exact: true }).click();
      await expect(form.getByText("Enter a whole number of minutes from 1 to 1440.")).toBeVisible();
      await expect(form.getByRole("spinbutton", { name: "Minutes" })).toHaveAttribute("aria-invalid", "true");
    }
    expect((await tuesdayDay(page, api)).sessions, "nothing was added").toHaveLength(0);
    await expect(tuesdayFuel).toHaveText(restDayText);
  });

  await test.step("a 90-minute endurance ride raises Tuesday's target by the ride's energy, without a reload", async () => {
    const form = tuesdayTraining.getByRole("form", { name: /^Add training for / });
    await form.getByRole("combobox", { name: "Sport" }).selectOption({ label: "Ride" });
    await form.getByRole("spinbutton", { name: "Minutes" }).fill("90");
    await form.getByRole("combobox", { name: "Intensity" }).selectOption({ label: "Endurance" });
    await form.getByRole("button", { name: "Add", exact: true }).click();
    await expect(form).toHaveCount(0);
    await expect(tuesdayTraining.locator(".training-parts")).toHaveText(
      "Ride · 90 min · Endurance · Planned · By hand",
    );
    await expect(plan.training(1)).toHaveText("Ride 90 min");

    const ridden = await tuesdayDay(page, api);
    const { calories, carbsG, basis } = ridden.target!;
    expect(basis.sessions).toHaveLength(1);
    expect(calories - tuesday.target!.calories, "calories rise by the ride's exercise energy").toBe(
      basis.sessions[0]!.kcal,
    );
    expect(basis.loadBand, "90 minutes is the HIGH band").toBe("HIGH");
    if (!basis.carbsLeftBand) {
      expect(carbsG, "carbs sit in HIGH's 6 to 10 g/kg").toBeGreaterThanOrEqual(6 * golden.weightKg);
      expect(carbsG).toBeLessThanOrEqual(10 * golden.weightKg);
    }
    await expect(tuesdayFuel).toHaveText(targetText(ridden.target!));
  });

  await test.step("removing the ride brings Tuesday back to its earlier target", async () => {
    await tuesdayTraining.getByRole("button", { name: "Remove Ride, 90 min" }).click();
    await expect(tuesdayTraining.locator(".training-session")).toHaveCount(0);
    await expect(plan.training(1)).toHaveText("Rest");
    await expect(tuesdayFuel).toHaveText(restDayText);
    expect((await tuesdayDay(page, api)).target).toEqual(tuesday.target);
  });

  await test.step("the Log page shows each day's fuel under what was logged", async () => {
    const { monday } = await browserWeek(page);
    const meal = (calories: number, proteinG: number, carbsG: number, fatG: number) => ({
      date: monday,
      mealType: "LUNCH",
      description: `Logged ${calories}`,
      nutrition: { calories, proteinG, carbsG, fatG },
    });
    await api("POST", "/api/v1/logs", meal(600, 30, 80, 20));
    await api("POST", "/api/v1/logs", meal(450, 25, 50, 15));

    await nav.getByRole("link", { name: "Log" }).click();
    const rows = page.getByRole("table").locator("tbody tr");
    await expect(rows, "each day has its logged row and its fuel row").toHaveCount(14);
    const days = await weekDays(page, api);
    for (const [index, day] of days.entries()) {
      const { calories, proteinG, carbsG, fatG } = day.target!;
      await expect(rows.nth(2 * index + 1).getByRole("cell")).toHaveText([
        "Fuel for the day",
        `${grouped(calories)} kcal`,
        `${grouped(proteinG)} g`,
        `${grouped(carbsG)} g`,
        `${grouped(fatG)} g`,
      ]);
    }
    await expect(rows.nth(0).getByRole("cell"), "Monday's two meals").toHaveText([
      /\S/,
      "1,050 kcal",
      "55 g",
      "130 g",
      "35 g",
    ]);
    await expect(rows.nth(2).getByRole("cell"), "a day with nothing logged keeps its dashes").toHaveText([
      /\S/,
      "–",
      "–",
      "–",
      "–",
    ]);
  });
});

test("Everyone hides fuel in a shared household, and Mine shows only the viewer's", async ({ page, browser }) => {
  const stamp = Date.now().toString(36);
  await register(page, `fuel-host-${stamp}`);
  const hostApi = await apiAs(page);
  await hostApi("PUT", "/api/v1/me/fuel-profile", golden);

  const guestContext = await browser.newContext({ baseURL: endpoints().web });
  try {
    const guestPage = await guestContext.newPage();
    await register(guestPage, `fuel-guest-${stamp}`);
    const guestApi = await apiAs(guestPage);
    await test.step("a guest with their own targets joins the host's household", async () => {
      await guestApi("PUT", "/api/v1/me/fuel-profile", { ...golden, weightKg: 55, sex: "FEMALE", bodyFatPercent: 25 });
      const { token } = await hostApi<{ token: string }>("POST", "/api/v1/household/invites");
      await guestApi("POST", "/api/v1/household/join", { token });
    });
  } finally {
    await guestContext.close();
  }

  await test.step("Mine shows the host's fuel", async () => {
    await page.goto("/app/plan");
    await expect(page.getByRole("tab", { name: "Mine" })).toHaveAttribute("aria-selected", "true");
    await expectLinesMatchApi(page, hostApi);
  });

  await test.step("Everyone shows no fuel", async () => {
    await page.getByRole("tab", { name: "Everyone" }).click();
    await expect(page.getByRole("tab", { name: "Everyone" })).toHaveAttribute("aria-selected", "true");
    const plan = planLedger(page);
    await expect(plan.table.getByRole("columnheader")).toHaveCount(7);
    await expect(page.getByRole("button", { name: /^(Planned|Training) for / })).toHaveCount(0);
    await expect(plan.dayHead(0).getByRole("button"), "a day has no fuel to open").toHaveCount(0);
  });

  await test.step("Mine shows it again", async () => {
    await page.getByRole("tab", { name: "Mine" }).click();
    await expect(page.getByRole("button", { name: /^Planned for / })).toHaveCount(7);
  });
});

type Target = {
  calories: number;
  proteinG: number;
  carbsG: number;
  fatG: number;
  basis: { loadBand: string; carbsLeftBand: boolean; sessions: { kcal: number }[] };
};
type Day = { date: string; target?: Target; sessions: unknown[] };

/** A target as the day's fuel table shows it: calories, then each macro in grams. */
function targetText({ calories, proteinG, carbsG, fatG }: Target): string[] {
  return [grouped(calories), `${grouped(proteinG)} g`, `${grouped(carbsG)} g`, `${grouped(fatG)} g`];
}

/** The Fuel for the day row of a day's inspector. */
function fuelRow(inspector: Locator): Locator {
  return inspector.getByRole("row", { name: /^Fuel for the day/ });
}

async function tuesdayDay(page: Page, api: Awaited<ReturnType<typeof apiAs>>): Promise<Day> {
  const { monday } = await browserWeek(page);
  const tuesday = new Date(`${monday}T00:00:00Z`);
  tuesday.setUTCDate(tuesday.getUTCDate() + 1);
  const date = tuesday.toISOString().slice(0, 10);
  const { days } = await api<{ days: Day[] }>("GET", `/api/v1/me/fuel?from=${date}&to=${date}`);
  return days[0]!;
}

async function weekDays(page: Page, api: Awaited<ReturnType<typeof apiAs>>): Promise<Day[]> {
  const { monday } = await browserWeek(page);
  const sunday = new Date(`${monday}T00:00:00Z`);
  sunday.setUTCDate(sunday.getUTCDate() + 6);
  const { days } = await api<{ days: Day[] }>(
    "GET",
    `/api/v1/me/fuel?from=${monday}&to=${sunday.toISOString().slice(0, 10)}`,
  );
  expect(days).toHaveLength(7);
  return days;
}

/** Each day's Planned cell names its target, and its inspector's Fuel for the day row matches the API. */
async function expectLinesMatchApi(page: Page, api: Awaited<ReturnType<typeof apiAs>>): Promise<void> {
  const plan = planLedger(page);
  const days = await weekDays(page, api);
  for (const [index, day] of days.entries()) {
    await expect(plan.planned(index)).toHaveAccessibleName(new RegExp(`of ${grouped(day.target!.calories)} kcal$`));
    const inspector = await plan.openDay(index);
    await expect(fuelRow(inspector).getByRole("cell")).toHaveText(targetText(day.target!));
  }
}
