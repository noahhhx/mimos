import type { RecipeSummary } from "@mimos/api-client";

export const MAX_RECIPE_MATCHES = 8;

/**
 * The matches the server returned for `query`, title matches first, then the
 * others, each keeping the given order: your own recipes, then the library.
 */
export function rankRecipeMatches(
  query: string,
  mine: readonly RecipeSummary[],
  library: readonly RecipeSummary[],
  limit = MAX_RECIPE_MATCHES,
): RecipeSummary[] {
  const text = query.trim().toLowerCase();
  const inTitle = (recipe: RecipeSummary) => recipe.title.toLowerCase().includes(text);
  const all = [...mine, ...library];
  return [...all.filter(inTitle), ...all.filter((recipe) => !inTitle(recipe))].slice(0, limit);
}
