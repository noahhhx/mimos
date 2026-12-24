"use client";

import { useEffect, useMemo, useState, type FormEvent } from "react";

import {
  createIngredient,
  getRecipe,
  listLibraryRecipes,
  listMyRecipes,
  type CatalogIngredient,
  type FoodProduct,
  type MealPlanEntryInput,
  type RecipeDetail,
  type RecipeHistory,
  type RecipeSummary,
} from "@mimos/api-client";

import type { RecipeHistoryState } from "@/components/plan/use-recipe-history";
import { NewIngredient } from "@/components/new-ingredient";
import { RecipeChoices } from "@/components/recipe-choices";
import { ScanBarcode } from "@/components/scan-barcode";
import { apiClient } from "@/lib/api";
import { defaultServings } from "@/lib/diners";
import { type MEAL_TYPES, dayLabel, knownKcal, mealLabel, recipeFacts } from "@/lib/format";
import { type HistoryFilter, agoText, pickerOptions } from "@/lib/recipe-history";
import { groupsOf, hasOptions, withOptions } from "@/lib/recipe-options";
import {
  type UnitSymbol,
  type WhatOption,
  describeIngredient,
  productName,
  unitLabel,
  unitsFor,
} from "@/lib/log-entry";
import {
  MAX_FOOD_AMOUNT,
  existingIngredient,
  foodAmountEntry,
  newFoodEntry,
  productIngredient,
} from "@/lib/planned-item";

export type PlanSlot = { date: string; mealType: (typeof MEAL_TYPES)[number] };
export type PlanItem = Pick<MealPlanEntryInput, "recipeId" | "food" | "servings" | "optionIds">;

/** A recipe with options, picked in the list, until its options are chosen: the recipe once read, or why it was not. */
type Choosing = { recipe: RecipeSummary; detail: RecipeDetail | "loading" | "failed"; picked: string[] };

const FILTERS: { key: HistoryFilter; label: string }[] = [
  { key: "ago", label: "Longest ago" },
  { key: "often", label: "Most often" },
  { key: "new", label: "Not logged" },
];

/**
 * The dialog that plans a meal into one slot: a search over the household's
 * and the library's recipes and the ingredient catalog, and a barcode scan
 * that makes a product one of the household's ingredients first. Its search
 * lasts while it stays open, even when another slot's + retargets it. One
 * of three filters, off until chosen, lists recipes by when and how often
 * they were eaten. A recipe with options asks for them before it is planned
 * (ADR-0045), as a food asks for its amount; any other plans in one click.
 */
export function MealPicker({
  slot,
  householdSize,
  ingredients,
  history,
  today,
  plannedDays,
  onIngredientAdded,
  onPlan,
  onError,
  onClose,
  leaving = false,
}: {
  slot: PlanSlot;
  householdSize: number;
  ingredients: CatalogIngredient[];
  history: RecipeHistoryState;
  today: string;
  /** The weekdays each recipe is on the shown week, for the ones you eat. */
  plannedDays: ReadonlyMap<string, string[]>;
  onIngredientAdded: (created: CatalogIngredient) => void;
  onPlan: (item: PlanItem) => Promise<void>;
  onError: (message: string) => void;
  onClose: () => void;
  /** Closed, and fading out (ADR-0040). */
  leaving?: boolean;
}) {
  const [query, setQuery] = useState("");
  const [recipes, setRecipes] = useState<RecipeSummary[] | null>(null);
  const [filter, setFilter] = useState<HistoryFilter | null>(null);
  // A scanned product that lacks a value, until the person fills it in.
  const [unfinished, setUnfinished] = useState<FoodProduct | null>(null);

  // A food picked, until the person says how much of it.
  const [choosing, setChoosing] = useState<{ food: CatalogIngredient; servingSize?: number } | null>(null);
  const [amountText, setAmountText] = useState("");
  const [unit, setUnit] = useState<UnitSymbol>("");
  // A recipe with options picked, until its options are chosen.
  const [choosingRecipe, setChoosingRecipe] = useState<Choosing | null>(null);

  useEffect(() => {
    let cancelled = false;
    void (async () => {
      const [mine, library] = await Promise.all([
        listMyRecipes({ client: apiClient }),
        listLibraryRecipes({ client: apiClient }),
      ]);
      if (cancelled) {
        return;
      }
      setRecipes([...(mine.data ?? []), ...(library.data ?? [])]);
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  const byRecipe = history.status === "ready" ? history.byRecipe : undefined;
  // As the Log's What: recipes and ingredients ranked together by name. Before anything is typed, every recipe.
  const results: WhatOption[] | null = useMemo(
    () =>
      recipes === null || (filter !== null && !byRecipe)
        ? null
        : pickerOptions({
            recipes,
            ingredients,
            history: byRecipe ?? new Map(),
            filter,
            mealType: slot.mealType,
            query,
          }),
    [recipes, ingredients, byRecipe, filter, slot.mealType, query],
  );

  const planRecipe = (recipeId: string, optionIds?: string[]) =>
    onPlan({ recipeId, servings: defaultServings(slot.mealType, householdSize), ...(optionIds ? { optionIds } : {}) });

  // A recipe with options is read first, to pick from; any other is planned at once.
  const chooseRecipe = (recipe: RecipeSummary) => {
    if (!hasOptions(recipe)) {
      void planRecipe(recipe.id);
      return;
    }
    setChoosingRecipe({ recipe, detail: "loading", picked: [] });
    void getRecipe({ client: apiClient, path: { recipeId: recipe.id } }).then((result) =>
      setChoosingRecipe((current) =>
        current?.recipe.id === recipe.id ? { ...current, detail: result.data ?? "failed" } : current,
      ),
    );
  };

  // Asks for the amount, starting at the default one.
  const chooseFood = (food: CatalogIngredient, servingSize?: number) => {
    const start = newFoodEntry({ slug: food.slug, basis: food.basis, servingSize }, slot.mealType, householdSize);
    setAmountText(String(start.servings));
    setUnit((start.food?.unit ?? "") as UnitSymbol);
    setChoosing({ food, servingSize });
  };

  const parsedEntry = choosing ? foodAmountEntry(choosing.food.slug, amountText, unit) : undefined;
  const submitAmount = (event: FormEvent) => {
    event.preventDefault();
    if (parsedEntry) {
      void onPlan(parsedEntry);
    }
  };

  // A product with all four values becomes one of the household's ingredients, once, and is planned.
  const planProduct = async (product: FoodProduct) => {
    const input = productIngredient(product);
    if (!input) {
      setUnfinished(product);
      return;
    }
    let food = existingIngredient(input, ingredients);
    if (!food) {
      const created = await createIngredient({ client: apiClient, body: input });
      if (!created.data) {
        onError("Could not add that product.");
        return;
      }
      food = created.data;
      onIngredientAdded(created.data);
    }
    setUnfinished(null);
    chooseFood(food, product.servingSize);
  };

  return (
    <div
      className="picker card"
      role="dialog"
      aria-label="Pick a meal"
      data-leaving={leaving || undefined}
      inert={leaving}
    >
      <div className="toolbar">
        <h2>
          {mealLabel(slot.mealType)} · {dayLabel(slot.date)}
        </h2>
        <button type="button" className="button secondary" onClick={onClose}>
          Close
        </button>
      </div>
      <div className="picker-search">
        <input
          type="search"
          value={query}
          onChange={(e) => {
            setQuery(e.target.value);
            setChoosing(null);
            setChoosingRecipe(null);
          }}
          placeholder="Search recipes and ingredients…"
          aria-label="Search recipes and ingredients"
          // biome-ignore lint/a11y/noAutofocus: the picker opens on the person's click, and its search is where they type next.
          autoFocus
        />
        <ScanBarcode onFound={(product) => void planProduct(product)} />
        {/* biome-ignore lint/a11y/useSemanticElements: a <fieldset> has the same group role but brings its own border, padding, and form semantics. */}
        <div className="picker-filter" role="group" aria-label="Filter">
          {FILTERS.map((each) => (
            <button
              type="button"
              key={each.key}
              className="button secondary small"
              aria-pressed={filter === each.key}
              onClick={() => setFilter(filter === each.key ? null : each.key)}
            >
              {each.label}
            </button>
          ))}
        </div>
      </div>
      {choosingRecipe ? (
        <RecipeOptions
          choosing={choosingRecipe}
          onPick={(picked) => setChoosingRecipe({ ...choosingRecipe, picked })}
          onPlan={() => void planRecipe(choosingRecipe.recipe.id, choosingRecipe.picked)}
          onBack={() => setChoosingRecipe(null)}
        />
      ) : choosing ? (
        <form className="picker-amount" onSubmit={submitAmount}>
          <strong>{choosing.food.name}</strong>
          <label className="food-amount">
            <input
              type="number"
              inputMode="decimal"
              min={0}
              max={MAX_FOOD_AMOUNT}
              step="any"
              aria-label={`Amount of ${choosing.food.name}`}
              value={amountText}
              onChange={(e) => setAmountText(e.target.value)}
              // biome-ignore lint/a11y/noAutofocus: the person just picked this food; its amount is what they type next.
              autoFocus
            />
            {unitsFor(choosing.food.basis).length > 1 ? (
              <select aria-label="Unit" value={unit} onChange={(e) => setUnit(e.target.value as UnitSymbol)}>
                {unitsFor(choosing.food.basis).map((each) => (
                  <option key={each} value={each}>
                    {unitLabel(each)}
                  </option>
                ))}
              </select>
            ) : (
              <span>{unitLabel(unit, Number(amountText))}</span>
            )}
          </label>
          <button type="submit" className="button" disabled={parsedEntry === undefined}>
            Plan
          </button>
          <button type="button" className="button secondary" onClick={() => setChoosing(null)}>
            Back
          </button>
        </form>
      ) : unfinished ? (
        <NewIngredient
          initialName={productName(unfinished)}
          initialBasis={unfinished.basis}
          initialNutrition={unfinished.nutrition}
          onCreated={(created) => {
            onIngredientAdded(created);
            const servingSize = created.basis === unfinished.basis ? unfinished.servingSize : undefined;
            setUnfinished(null);
            chooseFood(created, servingSize);
          }}
          onCancel={() => setUnfinished(null)}
        />
      ) : filter !== null && history.status === "failed" ? (
        <p className="error-text" role="alert">
          Could not load your food log.
        </p>
      ) : results === null ? (
        <p className="muted">Searching…</p>
      ) : results.length === 0 ? (
        <p className="muted">Nothing matches.</p>
      ) : (
        <ul className="picker-results">
          {results.map((option) =>
            option.kind === "recipe" ? (
              <li key={`recipe:${option.recipe.id}`}>
                <button type="button" className="button secondary" onClick={() => chooseRecipe(option.recipe)}>
                  {filter === null ? (
                    <span>
                      {option.recipe.title}
                      <span className="muted"> · {recipeFacts(option.recipe)}</span>
                    </span>
                  ) : (
                    <>
                      <span className="picker-title">
                        {option.recipe.title}
                        <span className="muted">
                          {" "}
                          · {recipeFacts(option.recipe)}
                          {plannedDays.has(option.recipe.id)
                            ? ` · Planned ${plannedDays.get(option.recipe.id)?.join(", ")}`
                            : ""}
                        </span>
                      </span>
                      <span className="picker-when">{lastEatenText(byRecipe?.get(option.recipe.id), today)}</span>
                    </>
                  )}
                </button>
              </li>
            ) : (
              <li key={`food:${option.entry.slug}`}>
                <button type="button" className="button secondary" onClick={() => chooseFood(option.entry)}>
                  {option.entry.name}
                  <span className="muted"> · {describeIngredient(option.entry)}</span>
                </button>
              </li>
            ),
          )}
        </ul>
      )}
    </div>
  );
}

/** The options of a recipe about to be planned, to pick from, with what they come to per serving. */
function RecipeOptions({
  choosing,
  onPick,
  onPlan,
  onBack,
}: {
  choosing: Choosing;
  onPick: (picked: string[]) => void;
  onPlan: () => void;
  onBack: () => void;
}) {
  const { detail, picked, recipe } = choosing;
  const ready = typeof detail === "object";
  const kcal = ready ? knownKcal(withOptions(detail, picked).nutrition.calories) : null;
  return (
    <div className="picker-amount">
      <strong>{recipe.title}</strong>
      {detail === "loading" && <p className="muted">Loading…</p>}
      {detail === "failed" && (
        <p className="error-text" role="alert">
          Could not load the options.
        </p>
      )}
      {ready && (
        <RecipeChoices groups={groupsOf(detail)} picked={picked} onChange={onPick} versionsAs="select" compact />
      )}
      {kcal && <p className="muted">{kcal} per serving</p>}
      <button type="button" className="button" disabled={!ready} onClick={onPlan}>
        Plan
      </button>
      <button type="button" className="button secondary" onClick={onBack}>
        Back
      </button>
    </div>
  );
}

function lastEatenText(eaten: RecipeHistory | undefined, today: string): string {
  return eaten ? agoText(eaten.lastEaten, today) : "Not logged";
}
