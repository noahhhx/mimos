import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";

import type { CatalogIngredient, MealType, RecipeHistory, RecipeSummary } from "@mimos/api-client";

import { type HistoryFilter, agoText, historyFrom, pickerOptions } from "../src/lib/recipe-history.ts";

type Sketch = { id: string; title: string; tags: string[] };
type Eaten = Omit<RecipeHistory, "recipeId">;

// The app's commonTest reads the same file (libraries/test-cases/README.md).
const cases = JSON.parse(
  readFileSync(new URL("../../../libraries/test-cases/recipe-history.json", import.meta.url), "utf8"),
) as {
  today: string;
  recipes: Record<string, Sketch>;
  history: Record<string, Eaten>;
  ingredients: Record<string, string>;
  historyFromCases: { today: string; expected: string }[];
  agoTextCases: { date: string; today: string; expected: string }[];
  pickerCases: {
    about: string;
    recipes: string[];
    filter: HistoryFilter | null;
    mealType: MealType;
    query: string;
    expected: string[];
  }[];
};

const recipe = (key: string): RecipeSummary => {
  const sketch = cases.recipes[key];
  return {
    id: sketch.id,
    title: sketch.title,
    tags: sketch.tags,
    description: "",
    servings: 2,
    isLibrary: false,
    createdAt: "2025-01-01T00:00:00Z",
    updatedAt: "2025-01-01T00:00:00Z",
    nutrition: {},
  };
};

const ingredient = (slug: string): CatalogIngredient =>
  ({
    slug,
    name: cases.ingredients[slug],
    isShared: true,
    basis: "PER_100_G",
    nutrition: { calories: 100 },
  }) as CatalogIngredient;

describe("the shared recipe history cases", () => {
  for (const each of cases.historyFromCases) {
    it(`the window opens ${each.expected} on ${each.today}`, () => {
      assert.equal(historyFrom(each.today), each.expected);
    });
  }

  for (const each of cases.agoTextCases) {
    it(`${each.date} reads ${each.expected} on ${each.today}`, () => {
      assert.equal(agoText(each.date, each.today), each.expected);
    });
  }

  const history = new Map(
    Object.entries(cases.history).map(([key, eaten]) => [
      cases.recipes[key].id,
      { recipeId: cases.recipes[key].id, ...eaten },
    ]),
  );
  for (const each of cases.pickerCases) {
    it(`the picker: ${each.about}`, () => {
      const options = pickerOptions({
        recipes: each.recipes.map(recipe),
        ingredients: Object.keys(cases.ingredients).map(ingredient),
        history,
        filter: each.filter,
        mealType: each.mealType,
        query: each.query,
      });
      const keyOf = (option: (typeof options)[number]) =>
        option.kind === "recipe"
          ? `recipe:${option.recipe.id.slice(2)}`
          : `ingredient:${option.kind === "ingredient" ? option.entry.slug : ""}`;
      assert.deepEqual(options.map(keyOf), each.expected);
    });
  }
});
