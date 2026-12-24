import type { CatalogIngredient, MealType, RecipeHistory, RecipeSummary } from "@mimos/api-client";

import { addDays, mondayOf } from "./format.ts";
import { type WhatOption, searchWhat } from "./log-entry.ts";

/** The weeks "Most often" counts over, the current one last (ADR-0022: information only). */
const HISTORY_WEEKS = 8;

export type HistoryFilter = "ago" | "often" | "new";

const DAY_MS = 86_400_000;
const PICKER_LIMIT = 20;

function dayNumber(isoDate: string): number {
  return Date.parse(`${isoDate}T00:00:00Z`) / DAY_MS;
}

/** The Monday of today's week; `today` is an ISO date. */
function thisMonday(today: string): string {
  return mondayOf(new Date(`${today}T12:00:00`));
}

/** The first day of the history window: the Monday seven weeks before this week's. */
export function historyFrom(today: string): string {
  return addDays(thisMonday(today), -7 * (HISTORY_WEEKS - 1));
}

/** "Today", "Yesterday", "5 days ago", then whole weeks: "3 weeks ago". */
export function agoText(date: string, today: string): string {
  const days = dayNumber(today) - dayNumber(date);
  if (days === 0) {
    return "Today";
  }
  if (days === 1) {
    return "Yesterday";
  }
  return days < 14 ? `${days} days ago` : `${Math.floor(days / 7)} weeks ago`;
}

function byTitle(a: RecipeSummary, b: RecipeSummary): number {
  return a.title.localeCompare(b.title);
}

type History = ReadonlyMap<string, RecipeHistory>;

function order(filter: HistoryFilter, history: History): (a: RecipeSummary, b: RecipeSummary) => number {
  return (a, b) => {
    const ha = history.get(a.id);
    const hb = history.get(b.id);
    if (!ha || !hb) {
      return ha ? -1 : hb ? 1 : byTitle(a, b);
    }
    if (filter === "often") {
      return hb.dates.length - ha.dates.length || hb.lastEaten.localeCompare(ha.lastEaten) || byTitle(a, b);
    }
    return ha.lastEaten.localeCompare(hb.lastEaten) || byTitle(a, b);
  };
}

/**
 * What the meal picker lists for a slot. With no filter it is the plain
 * list: every recipe before anything is typed, otherwise the search. With a
 * filter, a blank query lists the recipes eaten as this meal (or, for "new",
 * the unlogged ones tagged with it); a typed query is the same search, in
 * the filter's order, and its ingredients follow the recipes.
 */
export function pickerOptions(input: {
  recipes: RecipeSummary[];
  ingredients: CatalogIngredient[];
  history: History;
  filter: HistoryFilter | null;
  mealType: MealType;
  query: string;
}): WhatOption[] {
  const { recipes, ingredients, history, filter, mealType, query } = input;
  const typed = query.trim() !== "";
  if (filter === null) {
    return typed
      ? searchWhat(query, recipes, ingredients, PICKER_LIMIT)
      : recipes.map((recipe) => ({ kind: "recipe", recipe }));
  }
  const meal = mealType.toLowerCase();
  let found: RecipeSummary[];
  let foods: WhatOption[] = [];
  if (typed) {
    const matches = searchWhat(query, recipes, ingredients, Number.POSITIVE_INFINITY);
    found = matches.flatMap((option) => (option.kind === "recipe" ? [option.recipe] : []));
    foods = matches.filter((option) => option.kind !== "recipe");
  } else if (filter === "new") {
    found = recipes.filter((recipe) => recipe.tags.some((tag) => tag.toLowerCase() === meal));
  } else {
    found = recipes.filter((recipe) => history.get(recipe.id)?.mealTypes.includes(mealType));
  }
  if (filter === "new") {
    found = found.filter((recipe) => !history.has(recipe.id));
  }
  found = filter === "new" ? found.sort(byTitle) : found.sort(order(filter, history));
  return [...found.map((recipe): WhatOption => ({ kind: "recipe", recipe })), ...foods].slice(
    0,
    typed ? PICKER_LIMIT : undefined,
  );
}
