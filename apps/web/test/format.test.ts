import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";

import {
  countedName,
  formatNumber,
  formatQuantity,
  formatServings,
  hasNutrition,
  knownKcal,
  nutritionCells,
  recipeFacts,
  todayIso,
  whenText,
} from "../src/lib/format.ts";

// The app's commonTest reads the same file (libraries/test-cases/README.md).
const text = JSON.parse(
  readFileSync(new URL("../../../libraries/test-cases/recipe-text.json", import.meta.url), "utf8"),
) as {
  quantityCases: { quantity: number | null; unit: string | null; expected: string }[];
  nameCases: { name: string; quantity: number | null; unit: string | null; expected: string }[];
  servingsCases: { servings: number; expected: string }[];
};

describe("formatQuantity", () => {
  for (const { quantity, unit, expected } of text.quantityCases) {
    it(`formats ${quantity} ${JSON.stringify(unit)} as ${JSON.stringify(expected)}`, () => {
      assert.equal(formatQuantity(quantity, unit), expected);
    });
  }

  it("formats an unmeasured ingredient as its unit or nothing", () => {
    assert.equal(formatQuantity(undefined, "pinch"), "pinch");
    assert.equal(formatQuantity(undefined, undefined), "");
  });
});

describe("countedName", () => {
  for (const { name, quantity, unit, expected } of text.nameCases) {
    it(`reads ${JSON.stringify(name)}, ${quantity} ${JSON.stringify(unit)}, as ${JSON.stringify(expected)}`, () => {
      assert.equal(countedName(name, quantity, unit), expected);
    });
  }
});

describe("hasNutrition", () => {
  it("is true when any value is known, carbs or fat alone included", () => {
    assert.equal(hasNutrition({ carbsG: 40 }), true);
    assert.equal(hasNutrition({ fatG: 0 }), true);
    assert.equal(hasNutrition({}), false);
    assert.equal(hasNutrition(undefined), false);
  });
});

describe("todayIso", () => {
  const original = process.env.TZ;
  const inZone = (zone: string, run: () => void) => {
    process.env.TZ = zone;
    try {
      run();
    } finally {
      if (original === undefined) {
        delete process.env.TZ;
      } else {
        process.env.TZ = original;
      }
    }
  };

  it("is the local date in the evening west of UTC, where the UTC date is already tomorrow", () => {
    inZone("America/Los_Angeles", () => {
      assert.equal(todayIso(new Date("2026-10-03T06:30:00Z")), "2026-10-02"); // 23:30 local
    });
  });

  it("is the local date in the early morning east of UTC, where the UTC date is still yesterday", () => {
    inZone("Asia/Tokyo", () => {
      assert.equal(todayIso(new Date("2026-10-01T15:30:00Z")), "2026-10-02"); // 00:30 local
    });
  });
});

describe("formatServings", () => {
  for (const { servings, expected } of text.servingsCases) {
    it(`reads ${servings} as ${JSON.stringify(expected)}`, () => {
      assert.equal(formatServings(servings), expected);
    });
  }

  it("is plural for a fraction of a serving", () => {
    assert.equal(formatServings(0.5), "0.5 servings");
    assert.equal(formatServings(1.5), "1.5 servings");
  });
});

describe("knownKcal", () => {
  it("scales and rounds, and is null when unknown", () => {
    assert.equal(knownKcal(742), "742 kcal");
    assert.equal(knownKcal(243.9, 2), "488 kcal");
    assert.equal(knownKcal(0), "0 kcal");
    assert.equal(knownKcal(undefined), null);
  });
});

describe("recipeFacts", () => {
  it("lists servings, calories per serving, and library", () => {
    assert.equal(
      recipeFacts({ servings: 4, nutrition: { calories: 497 }, isLibrary: true }),
      "4 servings · 497 kcal per serving · library",
    );
    assert.equal(
      recipeFacts({ servings: 1, nutrition: { calories: 120 }, isLibrary: false }),
      "1 serving · 120 kcal per serving",
    );
  });

  it("leaves out calories that are unknown", () => {
    assert.equal(recipeFacts({ servings: 4, nutrition: {}, isLibrary: false }), "4 servings");
    assert.equal(recipeFacts({ servings: 2, isLibrary: true }), "2 servings · library");
  });
});

describe("nutritionCells", () => {
  it("formats calories and each macro in the Log table's column order", () => {
    assert.deepEqual(nutritionCells({ calories: 2678.4, proteinG: 112, carbsG: 349.6, fatG: 83 }), [
      `${formatNumber(2678)} kcal`,
      "112 g",
      "350 g",
      "83 g",
    ]);
  });

  it("shows a dash for each unknown value and a zero as a zero", () => {
    assert.deepEqual(nutritionCells({ calories: 0, carbsG: 40 }), ["0 kcal", "–", "40 g", "–"]);
  });

  it("shows four dashes for a day with nothing logged", () => {
    assert.deepEqual(nutritionCells(undefined), ["–", "–", "–", "–"]);
  });
});

describe("formatNumber", () => {
  it("rounds to a whole number and groups thousands for the locale", () => {
    const grouped = new Intl.NumberFormat(undefined).format(2209);
    assert.equal(formatNumber(2208.6), grouped);
    assert.equal(formatNumber(2209).replace(/\D/g, ""), "2209");
    assert.equal(formatNumber(633.2), "633");
    assert.equal(formatNumber(0), "0");
  });
});

describe("whenText", () => {
  const now = new Date(2026, 10, 25, 18, 30); // Wed 25 Nov 2026, local
  const at = (month: number, day: number, hour: number, minute: number) =>
    new Date(2026, month, day, hour, minute).toISOString();
  const time = (hour: number, minute: number) =>
    new Date(2026, 0, 1, hour, minute).toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit" });

  it("says today and yesterday with the time", () => {
    assert.equal(whenText(at(10, 25, 15, 14), now), `today at ${time(15, 14)}`);
    assert.equal(whenText(at(10, 24, 0, 5), now), `yesterday at ${time(0, 5)}`);
  });

  it("names the weekday within the last 7 days", () => {
    const monday = new Date(2026, 10, 23).toLocaleDateString(undefined, { weekday: "long" });
    assert.equal(whenText(at(10, 23, 9, 0), now), `${monday} at ${time(9, 0)}`);
    assert.match(whenText(at(10, 19, 9, 0), now), / at /);
  });

  it("gives a medium date from 7 days on", () => {
    const expected = new Date(2026, 10, 18).toLocaleDateString(undefined, { dateStyle: "medium" });
    assert.equal(whenText(at(10, 18, 9, 0), now), expected);
    assert.doesNotMatch(whenText(at(9, 1, 9, 0), now), / at /);
  });
});
