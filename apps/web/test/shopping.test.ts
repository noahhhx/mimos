import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";

import type { ShoppingListItem, ShoppingListItemInput } from "@mimos/api-client";

import {
  ADD_ITEM_UNITS,
  aislesToShop,
  basketView,
  fieldsOf,
  itemInput,
  plannedItemInput,
  unitChoices,
  type AddItemFields,
} from "../src/lib/shopping.ts";

// The app's commonTest reads the same file (libraries/test-cases/README.md).
const cases = JSON.parse(
  readFileSync(new URL("../../../libraries/test-cases/shopping.json", import.meta.url), "utf8"),
) as {
  aisleCases: {
    about: string;
    items: { name: string; category: string; checked?: boolean }[];
    expected: { category: string; names: string[] }[];
  }[];
  basketCases: {
    about: string;
    items: { name: string; category: string; checked?: boolean }[];
    aisles: { category: string; names: string[] }[];
    basket: string[];
  }[];
  units: string[];
  addedItemCases: { fields: AddItemFields; input?: ShoppingListItemInput; error?: string }[];
  longName: { length: number; error: string };
};

const item = (sketch: { name: string; category: string; checked?: boolean }): ShoppingListItem => ({
  id: sketch.name,
  name: sketch.name,
  category: sketch.category,
  checked: sketch.checked ?? false,
  added: false,
});

describe("aislesToShop", () => {
  for (const each of cases.aisleCases) {
    it(each.about, () => {
      assert.deepEqual(
        aislesToShop(each.items.map(item)).map((aisle) => ({
          category: aisle.category,
          names: aisle.items.map((i) => i.name),
        })),
        each.expected,
      );
    });
  }
});

describe("basketView", () => {
  for (const each of cases.basketCases) {
    it(each.about, () => {
      const view = basketView(each.items.map(item));
      assert.deepEqual(
        {
          aisles: view.aisles.map((aisle) => ({ category: aisle.category, names: aisle.items.map((i) => i.name) })),
          basket: view.basket.map((i) => i.name),
        },
        { aisles: each.aisles, basket: each.basket },
      );
    });
  }
});

describe("itemInput", () => {
  it("offers the recipe form's metric units, pieces first", () => {
    assert.deepEqual(ADD_ITEM_UNITS, cases.units);
  });

  it("makes the item to add, or says what to fix", () => {
    for (const each of cases.addedItemCases) {
      const expected = each.input ? { input: each.input } : { error: each.error };
      assert.deepEqual(itemInput(each.fields), expected, JSON.stringify(each.fields));
    }
  });

  it("refuses a name over 200 characters", () => {
    assert.deepEqual(itemInput({ name: "a".repeat(cases.longName.length), quantity: "", unit: "" }), {
      error: cases.longName.error,
    });
  });
});

describe("plannedItemInput", () => {
  const lentils = { name: "lentils", unit: "g" };

  it("sends the new amount with the plan's name and unit", () => {
    assert.deepEqual(plannedItemInput(lentils, " 150 "), { input: { name: "lentils", quantity: 150, unit: "g" } });
    assert.deepEqual(plannedItemInput({ name: "eggs" }, "6"), { input: { name: "eggs", quantity: 6 } });
  });

  it("lets a counted item go unmeasured, but not a measured one", () => {
    assert.deepEqual(plannedItemInput({ name: "eggs" }, ""), { input: { name: "eggs" } });
    assert.deepEqual(plannedItemInput(lentils, " "), { error: "Give an amount." });
  });

  it("refuses an amount the API would", () => {
    const error = "The amount must be more than 0 and at most 10000.";
    for (const typed of ["0", "-2", "10001", "lots"]) {
      assert.deepEqual(plannedItemInput(lentils, typed), { error }, typed);
    }
  });
});

describe("fieldsOf", () => {
  it("starts an edit with the item as it shows", () => {
    const base = { id: "1", category: "Pantry", checked: false, added: true };
    assert.deepEqual(fieldsOf({ ...base, name: "milk", quantity: 1.5, unit: "l" }), {
      name: "milk",
      quantity: "1.5",
      unit: "l",
    });
    assert.deepEqual(fieldsOf({ ...base, name: "bin bags" }), { name: "bin bags", quantity: "", unit: "" });
  });
});

describe("unitChoices", () => {
  it("adds an item's own free-text unit to the usual ones, and lets it be kept", () => {
    assert.deepEqual(unitChoices("kg"), ADD_ITEM_UNITS);
    assert.deepEqual(unitChoices(undefined), ADD_ITEM_UNITS);
    assert.deepEqual(unitChoices("pack"), [...ADD_ITEM_UNITS, "pack"]);
    assert.deepEqual(itemInput({ name: "bin bags", quantity: "2", unit: "pack" }, unitChoices("pack")), {
      input: { name: "bin bags", quantity: 2, unit: "pack" },
    });
    assert.deepEqual(itemInput({ name: "bin bags", quantity: "2", unit: "pack" }), {
      error: "Choose a unit from the list.",
    });
  });
});
