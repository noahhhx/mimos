import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";

import type { FuelTarget, PlanNote, PlannedDayTotal, TrainingSession } from "@mimos/api-client";

import { formatNumber } from "../src/lib/format.ts";
import {
  dayHead,
  laneNotes,
  ledgerFuel,
  ledgerFuelLabel,
  noteProblem,
  sessionShort,
  standingSelection,
  toggleSelection,
} from "../src/lib/plan-ledger.ts";

// The app's commonTest reads the same file (libraries/test-cases/README.md).
const fuelCases = JSON.parse(
  readFileSync(new URL("../../../libraries/test-cases/fuel.json", import.meta.url), "utf8"),
) as {
  sessionCases: { about: string; session: Pick<TrainingSession, "sport" | "durationMinutes">; short: string }[];
  ledgerFuelCases: {
    about: string;
    target?: Pick<FuelTarget, "calories">;
    planned?: Pick<PlannedDayTotal, "meals" | "total">;
    expected: ReturnType<typeof ledgerFuel>;
  }[];
};

describe("toggleSelection", () => {
  it("selects a meal or a day", () => {
    assert.deepEqual(toggleSelection(null, { kind: "entry", id: "a" }), { kind: "entry", id: "a" });
    assert.deepEqual(toggleSelection({ kind: "entry", id: "a" }, { kind: "day", date: "2026-11-09" }), {
      kind: "day",
      date: "2026-11-09",
    });
    assert.deepEqual(toggleSelection({ kind: "entry", id: "a" }, { kind: "entry", id: "b" }), {
      kind: "entry",
      id: "b",
    });
  });

  it("closes the inspector when the selected one is chosen again", () => {
    assert.equal(toggleSelection({ kind: "entry", id: "a" }, { kind: "entry", id: "a" }), null);
    assert.equal(toggleSelection({ kind: "day", date: "2026-11-09" }, { kind: "day", date: "2026-11-09" }), null);
  });
});

describe("standingSelection", () => {
  const days = ["2026-11-09", "2026-11-10"];

  it("keeps a meal that is still shown and a day in the week", () => {
    assert.deepEqual(standingSelection({ kind: "entry", id: "a" }, ["a", "b"], days), { kind: "entry", id: "a" });
    assert.deepEqual(standingSelection({ kind: "day", date: "2026-11-10" }, [], days), {
      kind: "day",
      date: "2026-11-10",
    });
  });

  it("drops a meal that was removed or is hidden, and a day from another week", () => {
    assert.equal(standingSelection({ kind: "entry", id: "gone" }, ["a"], days), null);
    assert.equal(standingSelection({ kind: "day", date: "2026-11-16" }, ["a"], days), null);
    assert.equal(standingSelection(null, ["a"], days), null);
  });
});

describe("standingSelection and notes", () => {
  const days = ["2026-11-09", "2026-11-10"];

  it("keeps a note that is still there and a note not yet saved, and drops one that is gone", () => {
    assert.deepEqual(standingSelection({ kind: "note", id: "n" }, [], days, ["n"]), { kind: "note", id: "n" });
    assert.equal(standingSelection({ kind: "note", id: "n" }, [], days, ["other"]), null);
    assert.deepEqual(standingSelection({ kind: "new-note", date: "2026-11-10" }, [], [], []), {
      kind: "new-note",
      date: "2026-11-10",
    });
  });

  it("toggles a note and a new note like anything else", () => {
    assert.equal(toggleSelection({ kind: "note", id: "n" }, { kind: "note", id: "n" }), null);
    assert.deepEqual(toggleSelection({ kind: "note", id: "n" }, { kind: "new-note", date: "2026-11-09" }), {
      kind: "new-note",
      date: "2026-11-09",
    });
    assert.equal(
      toggleSelection({ kind: "new-note", date: "2026-11-09" }, { kind: "new-note", date: "2026-11-09" }),
      null,
    );
  });
});

describe("laneNotes", () => {
  const week = ["2026-12-07", "2026-12-08", "2026-12-09", "2026-12-10", "2026-12-11", "2026-12-12", "2026-12-13"];
  const note = (id: string, startDate: string, endDate = startDate): PlanNote => ({
    id,
    startDate,
    endDate,
    text: id,
    createdAt: "2026-12-01T00:00:00Z",
  });
  const placed = (notes: PlanNote[]) =>
    laneNotes(notes, week).chips.map(({ note: { id }, lane, column, span }) => ({ id, lane, column, span }));

  it("has one empty lane to add to when there are no notes", () => {
    assert.deepEqual(laneNotes([], week), { chips: [], lanes: 1, addLane: [0, 0, 0, 0, 0, 0, 0] });
  });

  it("puts a one-day note over its day and a run over its days", () => {
    assert.deepEqual(placed([note("dinner", "2026-12-10"), note("trip", "2026-12-11", "2026-12-12")]), [
      { id: "dinner", lane: 0, column: 3, span: 1 },
      { id: "trip", lane: 0, column: 4, span: 2 },
    ]);
  });

  it("clips a note that starts before or ends after the week", () => {
    const chips = laneNotes([note("holiday", "2026-12-04", "2026-12-19")], week).chips;
    assert.deepEqual(
      chips.map(({ column, span, startsBefore, endsAfter }) => ({ column, span, startsBefore, endsAfter })),
      [{ column: 0, span: 7, startsBefore: true, endsAfter: true }],
    );
    assert.deepEqual(placed([note("tail", "2026-12-01", "2026-12-08")]), [{ id: "tail", lane: 0, column: 0, span: 2 }]);
  });

  it("leaves out notes that are not in the week, including ones touching only its edge", () => {
    assert.deepEqual(placed([note("before", "2026-12-01", "2026-12-06"), note("after", "2026-12-14")]), []);
    assert.deepEqual(placed([note("sunday", "2026-12-13", "2026-12-14")]), [
      { id: "sunday", lane: 0, column: 6, span: 1 },
    ]);
  });

  it("stacks notes that overlap and lets the others share a lane", () => {
    assert.deepEqual(
      placed([
        note("holiday", "2026-12-08", "2026-12-12"),
        note("dinner", "2026-12-10"),
        note("monday", "2026-12-07"),
        note("weekend", "2026-12-12", "2026-12-13"),
      ]),
      [
        { id: "monday", lane: 0, column: 0, span: 1 },
        { id: "holiday", lane: 0, column: 1, span: 5 },
        { id: "dinner", lane: 1, column: 3, span: 1 },
        { id: "weekend", lane: 1, column: 5, span: 2 },
      ],
    );
  });

  it("keeps the given order for notes that start together", () => {
    assert.deepEqual(placed([note("a", "2026-12-09"), note("b", "2026-12-09", "2026-12-10")]), [
      { id: "a", lane: 0, column: 2, span: 1 },
      { id: "b", lane: 1, column: 2, span: 2 },
    ]);
  });

  it("gives each day an add lane that is free on that day, and a row for it", () => {
    const layout = laneNotes([note("holiday", "2026-12-08", "2026-12-09"), note("dinner", "2026-12-08")], week);
    assert.deepEqual(layout.addLane, [0, 2, 1, 0, 0, 0, 0]);
    assert.equal(layout.lanes, 3);
  });
});

describe("noteProblem", () => {
  it("accepts a note on one day, a run of days, and a year", () => {
    assert.equal(noteProblem("Dinner out", "2026-12-10", "2026-12-10"), null);
    assert.equal(noteProblem(" Holiday ", "2026-12-12", "2026-12-19"), null);
    assert.equal(noteProblem("A year", "2026-01-01", "2027-01-02"), null);
  });

  it("names what is wrong", () => {
    assert.equal(noteProblem("  ", "2026-12-10", "2026-12-10"), "Write a note.");
    assert.match(noteProblem("x".repeat(201), "2026-12-10", "2026-12-10") ?? "", /200/);
    assert.equal(noteProblem("Hi", "", "2026-12-10"), "Pick both dates.");
    assert.equal(noteProblem("Hi", "2026-12-10", "2026-12-09"), "To is before From.");
    assert.equal(noteProblem("Too long", "2026-01-01", "2027-01-03"), "A note can cover at most a year.");
  });
});

describe("dayHead", () => {
  it("splits a date into its weekday and day of the month", () => {
    const head = dayHead("2026-11-09");
    assert.equal(head.date, 9);
    assert.equal(
      head.weekday,
      new Date("2026-11-09T00:00:00Z").toLocaleDateString(undefined, { weekday: "short", timeZone: "UTC" }),
    );
  });
});

describe("sessionShort", () => {
  for (const each of fuelCases.sessionCases) {
    it(each.about, () => {
      assert.equal(sessionShort(each.session), each.short);
    });
  }
});

// The shared fixtures hold plain digits; the web app groups thousands for the locale.
const ungrouped = (text: string) => text.replace(/(\d)[,.\s\u00a0\u202f](?=\d{3}(?!\d))/g, "$1");

describe("ledgerFuel", () => {
  for (const each of fuelCases.ledgerFuelCases) {
    it(each.about, () => {
      const actual = ledgerFuel(each.target, each.planned);
      assert.deepEqual(
        {
          value: ungrouped(actual.value),
          detail: actual.detail && ungrouped(actual.detail),
          said: ungrouped(actual.said),
        },
        each.expected,
      );
    });
  }
});

describe("ledgerFuelLabel", () => {
  it("names the day and the figures", () => {
    assert.match(
      ledgerFuelLabel("2026-11-09", ledgerFuel({ calories: 3120 }, { meals: 1, total: { calories: 1697 } })),
      new RegExp(`^Planned for .+: ${formatNumber(1697)} of ${formatNumber(3120)} kcal$`),
    );
    assert.match(
      ledgerFuelLabel("2026-11-09", ledgerFuel({ calories: 3120 }, undefined)),
      new RegExp(`: nothing yet of ${formatNumber(3120)} kcal$`),
    );
    assert.match(ledgerFuelLabel("2026-11-09", ledgerFuel(undefined, undefined)), /: nothing yet$/);
  });
});

describe("ledger copy", () => {
  it("has no em dash and no judging words", () => {
    const copy = [
      ledgerFuel({ calories: 3120 }, { meals: 2, total: { calories: 4000 } }).detail ?? "",
      ledgerFuel(undefined, { meals: 1, total: { calories: 500 } }).detail ?? "",
      ledgerFuelLabel("2026-11-09", ledgerFuel({ calories: 3120 }, { meals: 2, total: { calories: 4000 } })),
      ledgerFuelLabel("2026-11-09", ledgerFuel(undefined, { meals: 1, total: {} })),
      sessionShort({ sport: "STRENGTH", durationMinutes: 30 }),
    ];
    for (const text of copy) {
      assert.doesNotMatch(text, /—/, text);
      assert.doesNotMatch(text, /\b(over|under|missed|exceeded)\b/i, text);
    }
  });
});
