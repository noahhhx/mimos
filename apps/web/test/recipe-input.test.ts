import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";

import type { RecipeDetail } from "@mimos/api-client";

import {
  afterStepChoices,
  formValuesOf,
  tagSuggestions,
  toEstimateInput,
  toRecipeInput,
  withTag,
  unitChoices,
  withStepRemoved,
  withStyle,
  type OptionStyle,
  type OptionsValues,
  type RecipeFormValues,
} from "../src/lib/recipe-input.ts";

// The app's commonTest reads the same file (libraries/test-cases/README.md).
const cases = JSON.parse(
  readFileSync(new URL("../../../libraries/test-cases/recipe-input.json", import.meta.url), "utf8"),
) as {
  base: RecipeFormValues;
  inputCases: {
    name: string;
    patch: Partial<RecipeFormValues>;
    expected: { input: Record<string, unknown> } | { errors: string[] };
  }[];
  draftCases: {
    name: string;
    recipe: RecipeDetail | null;
    expected: RecipeFormValues;
    input?: Record<string, unknown>;
  }[];
  estimateCases: {
    name: string;
    patch: Partial<RecipeFormValues>;
    expected: { input: unknown; rows: number[] } | null;
  }[];
  unitChoiceCases: { current: string; isRecipe: boolean; expected: string[] }[];
  stepRemovalCases: { name: string; options: OptionsValues; removed: number; expected: OptionsValues }[];
  afterStepChoiceCases: { name: string; typed: string; rows: number; expected: string[] }[];
  styleCases: { name: string; options: OptionsValues; style: OptionStyle; expected: OptionsValues }[];
};

/** What the API is sent: undefined fields are left out, as `JSON.stringify` leaves them. */
const wire = (value: unknown) => JSON.parse(JSON.stringify(value)) as Record<string, unknown>;

/** Each field the case names, as sent; fields it does not name are another case's business. */
function assertFields(actual: unknown, expected: Record<string, unknown>) {
  const sent = wire(actual);
  for (const [field, value] of Object.entries(expected)) {
    assert.deepEqual(sent[field], value, field);
  }
}

describe("toRecipeInput", () => {
  for (const { name, patch, expected } of cases.inputCases) {
    it(name, () => {
      const result = toRecipeInput({ ...cases.base, ...patch });
      if ("errors" in expected) {
        assert.deepEqual("errors" in result ? result.errors : [], expected.errors);
      } else {
        assert.ok("input" in result, `unexpected errors: ${"errors" in result ? result.errors.join(" ") : ""}`);
        assertFields(result.input, expected.input);
      }
    });
  }
});

describe("formValuesOf", () => {
  for (const { name, recipe, expected, input } of cases.draftCases) {
    it(name, () => {
      const form = formValuesOf(recipe ?? undefined);
      assert.deepEqual(form, expected);
      if (input) {
        const result = toRecipeInput(form);
        assert.ok("input" in result);
        assertFields(result.input, input);
      }
    });
  }
});

describe("toEstimateInput", () => {
  for (const { name, patch, expected } of cases.estimateCases) {
    it(name, () => {
      const estimate = toEstimateInput({ ...cases.base, ...patch });
      assert.deepEqual(estimate === undefined ? null : wire(estimate), expected);
    });
  }
});

describe("unitChoices", () => {
  for (const { current, isRecipe, expected } of cases.unitChoiceCases) {
    it(`offers ${JSON.stringify(expected)} for ${JSON.stringify(current)}${isRecipe ? " on a recipe row" : ""}`, () => {
      assert.deepEqual(unitChoices(current, isRecipe), expected);
    });
  }
});

describe("withStyle", () => {
  for (const { name, options, style, expected } of cases.styleCases) {
    it(name, () => {
      assert.deepEqual(withStyle(options, style), expected);
    });
  }
});

describe("withStepRemoved", () => {
  for (const { name, options, removed, expected } of cases.stepRemovalCases) {
    it(name, () => {
      assert.deepEqual(withStepRemoved(options, removed), expected);
    });
  }
});

describe("afterStepChoices", () => {
  for (const { name, typed, rows, expected } of cases.afterStepChoiceCases) {
    it(name, () => {
      assert.deepEqual(afterStepChoices(typed, rows), expected);
    });
  }
});

describe("tagSuggestions", () => {
  const known = ["dinner", "lunch", "vegan", "vegetarian", "side dinner"];
  const table: { name: string; typed: string; known?: string[]; expected: string[] }[] = [
    {
      name: "empty term offers every tag",
      typed: "",
      expected: ["dinner", "lunch", "side dinner", "vegan", "vegetarian"],
    },
    { name: "prefix before substring", typed: "din", expected: ["dinner", "side dinner"] },
    { name: "case-insensitive", typed: "VEG", expected: ["vegan", "vegetarian"] },
    { name: "uses the last segment", typed: "lunch, ve", expected: ["vegan", "vegetarian"] },
    { name: "excludes entered tags", typed: "dinner, ", expected: ["lunch", "side dinner", "vegan", "vegetarian"] },
    { name: "no match", typed: "zzz", expected: [] },
    {
      name: "caps at 8",
      typed: "",
      known: Array.from({ length: 12 }, (_, i) => `t${String(i).padStart(2, "0")}`),
      expected: ["t00", "t01", "t02", "t03", "t04", "t05", "t06", "t07"],
    },
  ];
  for (const { name, typed, known: list, expected } of table) {
    it(name, () => {
      assert.deepEqual(tagSuggestions(typed, list ?? known), expected);
    });
  }
});

describe("withTag", () => {
  const table = [
    { typed: "", tag: "dinner", expected: "dinner, " },
    { typed: "din", tag: "dinner", expected: "dinner, " },
    { typed: "dinner, veg", tag: "vegetarian", expected: "dinner, vegetarian, " },
    { typed: "a,b ,c", tag: "cake", expected: "a, b, cake, " },
  ];
  for (const { typed, tag, expected } of table) {
    it(`${JSON.stringify(typed)} + ${tag}`, () => {
      assert.equal(withTag(typed, tag), expected);
    });
  }
});
