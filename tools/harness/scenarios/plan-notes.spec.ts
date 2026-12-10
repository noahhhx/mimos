import { apiAs, browserWeek, expect, planLedger, register, test } from "./fixtures.ts";

const addDays = (iso: string, days: number) => {
  const date = new Date(`${iso}T00:00:00Z`);
  date.setUTCDate(date.getUTCDate() + days);
  return date.toISOString().slice(0, 10);
};

type Week = { notes: { text: string; startDate: string; endDate: string }[] };

/**
 * Notes on the plan (ADR-0038): one for a day, one for a run of days that
 * crosses into the next week, a third that overlaps it and so stacks, each
 * made and changed in the inspector.
 */
test("keeps notes on one day and on a run of days, across weeks", async ({ page }) => {
  await register(page, `plan-notes-${Date.now().toString(36)}`);
  const api = await apiAs(page);
  const { monday } = await browserWeek(page);
  const plan = planLedger(page);
  const nextMonday = addDays(monday, 7);

  const addNote = async (day: number, text: string, last?: string) => {
    await plan.addNote(day);
    const note = plan.inspector;
    await note.getByLabel("Note", { exact: true }).fill(text);
    if (last) {
      await note.getByLabel("To", { exact: true }).fill(last);
    }
    await note.getByRole("button", { name: "Save" }).click();
    await expect(plan.note(text)).toBeVisible();
  };

  await page.goto("/app/plan");

  await test.step("a note on one day", async () => {
    await addNote(2, "Going to a restaurant!");
    const week = await api<Week>("GET", `/api/v1/plans/${monday}`);
    expect(week.notes).toMatchObject([
      { text: "Going to a restaurant!", startDate: addDays(monday, 2), endDate: addDays(monday, 2) },
    ]);
  });

  await test.step("a holiday from Friday to next Tuesday, and a note over part of it that stacks beneath", async () => {
    await addNote(4, "Holiday in Spain", addDays(monday, 8));
    await addNote(5, "Packing");
    const holiday = await plan.note("Holiday in Spain").boundingBox();
    const packing = await plan.note("Packing").boundingBox();
    expect(packing!.y).toBeGreaterThan(holiday!.y);
    // The holiday covers Friday to Sunday this week.
    expect(holiday!.width).toBeGreaterThan(packing!.width * 2);
    await page.screenshot({ path: test.info().outputPath("plan-notes-desktop.png") });
    await page.setViewportSize({ width: 390, height: 844 });
    await page.screenshot({ path: test.info().outputPath("plan-notes-390.png") });
    await page.setViewportSize({ width: 1280, height: 800 });
  });

  await test.step("the holiday carries into next week, clipped at Tuesday", async () => {
    await page.getByRole("button", { name: "Next →" }).click();
    await expect(plan.note("Holiday in Spain")).toBeVisible();
    await expect(plan.note("Going to a restaurant!")).toHaveCount(0);
    const week = await api<Week>("GET", `/api/v1/plans/${nextMonday}`);
    expect(week.notes.map((note) => note.text)).toEqual(["Holiday in Spain"]);
    await page.getByRole("button", { name: "← Previous" }).click();
  });

  await test.step("change a note's text and days", async () => {
    await plan.note("Holiday in Spain").click();
    await expect(plan.inspector.getByLabel("Note", { exact: true })).toHaveValue("Holiday in Spain");
    await expect(plan.inspector.getByLabel("From")).toHaveValue(addDays(monday, 4));
    await expect(plan.inspector.getByLabel("To", { exact: true })).toHaveValue(addDays(monday, 8));
    await page.screenshot({ path: test.info().outputPath("plan-note-inspector.png") });
    await plan.inspector.getByLabel("Note", { exact: true }).fill("Holiday in Portugal");
    await plan.inspector.getByLabel("To", { exact: true }).fill(addDays(monday, 5));
    await plan.inspector.getByRole("button", { name: "Save" }).click();
    await expect(plan.note("Holiday in Portugal")).toBeVisible();
    await page.getByRole("button", { name: "Next →" }).click();
    await expect(plan.note("Holiday in Portugal")).toHaveCount(0);
    await page.getByRole("button", { name: "← Previous" }).click();
  });

  await test.step("remove a note", async () => {
    await plan.note("Packing").click();
    await plan.inspector.getByRole("button", { name: "Remove note" }).click();
    await expect(plan.note("Packing")).toHaveCount(0);
    const week = await api<Week>("GET", `/api/v1/plans/${monday}`);
    expect(week.notes.map((note) => note.text)).toEqual(["Going to a restaurant!", "Holiday in Portugal"]);
  });
});
