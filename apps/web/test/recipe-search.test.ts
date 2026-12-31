import assert from "node:assert/strict";
import { describe, it } from "node:test";

import type { RecipeSummary } from "@mimos/api-client";

import { rankRecipeMatches } from "../src/lib/recipe-search.ts";

function recipe(id: string, title: string, isLibrary = false): RecipeSummary {
  return {
    id,
    title,
    description: "",
    servings: 1,
    isLibrary,
    createdAt: "2025-01-01T00:00:00Z",
    updatedAt: "2025-01-01T00:00:00Z",
    tags: [],
    nutrition: {},
  };
}

const ids = (recipes: RecipeSummary[]) => recipes.map((r) => r.id);

describe("rankRecipeMatches", () => {
  it("puts title matches before other matches, ignoring case", () => {
    const mine = [recipe("a", "Soup"), recipe("b", "Green SHAKSHUKA")];
    const library = [recipe("c", "Eggs in tomato", true), recipe("d", "Shakshuka", true)];
    assert.deepEqual(ids(rankRecipeMatches("shak", mine, library)), ["b", "d", "a", "c"]);
  });

  it("keeps own recipes before the library within a group", () => {
    const mine = [recipe("a", "Beans on toast")];
    const library = [recipe("b", "Beans stew", true)];
    assert.deepEqual(ids(rankRecipeMatches(" beans ", mine, library)), ["a", "b"]);
  });

  it("shows at most eight", () => {
    const mine = Array.from({ length: 12 }, (_, i) => recipe(`r${i}`, `Soup ${i}`));
    const shown = rankRecipeMatches("soup", mine, []);
    assert.deepEqual(
      ids(shown),
      mine.slice(0, 8).map((r) => r.id),
    );
  });
});
