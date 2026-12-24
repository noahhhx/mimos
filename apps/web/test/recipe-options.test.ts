import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";

import type { RecipeOptionGroup } from "@mimos/api-client";

import {
  groupName,
  groupsOf,
  hasOptions,
  optionsSearch,
  parseOptionsQuery,
  pickRule,
  plannedOptionIds,
  plannedOptionNames,
  pickedIds,
  togglePick,
  withOptions,
} from "../src/lib/recipe-options.ts";

// The app's commonTest reads the same file (libraries/test-cases/README.md).
const cases = JSON.parse(
  readFileSync(new URL("../../../libraries/test-cases/recipe-options.json", import.meta.url), "utf8"),
) as {
  recipes: Record<string, Parameters<typeof withOptions>[0]>;
  withOptionsCases: {
    name: string;
    recipe: string;
    picks: string[];
    expected: {
      ingredients: { key: string; name: string; from?: string }[];
      steps: { key: string; instruction: string; from?: string }[];
      ingredientNutrition: unknown[];
      nutrition: unknown;
    };
  }[];
  toggleCases: { name: string; recipe: string; picked: string[]; optionId: string; expected: string[] }[];
  pickedCases: { name: string; recipe: string; ids: string[]; expected: string[] }[];
  hasOptionsCases: {
    name: string;
    recipe: { hasOptions?: boolean; optionGroups?: RecipeOptionGroup[] };
    expected: boolean;
  }[];
  groupRuleCases: { group: RecipeOptionGroup; name: string; rule: string }[];
  plannedCases: { name: string; options: { id: string; name: string }[] | null; ids: string[]; names: string }[];
  queryCases: {
    search: { ids: string[]; search: string }[];
    parse: { value: string | null; expected: string[] }[];
  };
};

const groupsIn = (recipe: string) => groupsOf(cases.recipes[recipe]);

describe("withOptions", () => {
  for (const { name, recipe, picks, expected } of cases.withOptionsCases) {
    it(name, () => {
      const view = withOptions(cases.recipes[recipe], picks);
      assert.deepEqual(
        view.ingredients.map(({ key, name, from }) => ({ key, name, ...(from ? { from } : {}) })),
        expected.ingredients,
      );
      assert.deepEqual(
        view.steps.map(({ key, instruction, from }) => ({ key, instruction, ...(from ? { from } : {}) })),
        expected.steps,
      );
      assert.deepEqual(view.ingredientNutrition, expected.ingredientNutrition);
      assert.deepEqual(view.nutrition, expected.nutrition);
    });
  }

  it("keeps every other field of the recipe", () => {
    const view = withOptions({ ...cases.recipes.pizza, servings: 6 }, []);
    assert.equal(view.servings, 6);
  });
});

describe("togglePick", () => {
  for (const { name, recipe, picked, optionId, expected } of cases.toggleCases) {
    it(name, () => {
      assert.deepEqual(togglePick(groupsIn(recipe), picked, optionId), expected);
    });
  }
});

describe("pickedIds", () => {
  for (const { name, recipe, ids, expected } of cases.pickedCases) {
    it(name, () => {
      assert.deepEqual(pickedIds(groupsIn(recipe), ids), expected);
    });
  }
});

describe("hasOptions", () => {
  for (const { name, recipe, expected } of cases.hasOptionsCases) {
    it(name, () => {
      assert.equal(hasOptions(recipe), expected);
    });
  }
});

describe("a group's name and rule", () => {
  for (const { group, name, rule } of cases.groupRuleCases) {
    it(`${group.kind} reads ${name}, ${rule}`, () => {
      assert.equal(groupName(group), name);
      assert.equal(pickRule(group), rule);
    });
  }
});

describe("a planned meal's options", () => {
  for (const { name, options, ids, names } of cases.plannedCases) {
    it(name, () => {
      const entry = options === null ? {} : { options };
      assert.deepEqual(plannedOptionIds(entry), ids);
      assert.equal(plannedOptionNames(entry), names);
    });
  }
});

describe("?options=", () => {
  for (const { ids, search } of cases.queryCases.search) {
    it(`writes ${JSON.stringify(ids)} as ${JSON.stringify(search)}`, () => {
      assert.equal(optionsSearch(ids), search);
    });
  }
  for (const { value, expected } of cases.queryCases.parse) {
    it(`reads ${JSON.stringify(value)}`, () => {
      assert.deepEqual(parseOptionsQuery(value), expected);
    });
  }
});
