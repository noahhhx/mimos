"use client";

import { useEffect, useMemo, useState } from "react";

import {
  estimateRecipeNutrition,
  type CatalogIngredient,
  type IngredientLineStatus,
  type Nutrition,
  type NutritionBasis,
  type RecipeSummary,
} from "@mimos/api-client";

import { IngredientPicker } from "@/components/ingredient-picker";
import { NewIngredient } from "@/components/new-ingredient";
import { apiClient } from "@/lib/api";
import { basisForUnit } from "@/lib/catalog-match";
import {
  describeLink,
  dontCount,
  lineHint,
  linkOf,
  pickEntry,
  pickRecipe,
  retype,
  type LineLink,
} from "@/lib/ingredient-links";
import { EMPTY_INGREDIENT, toEstimateInput, unitChoices, type IngredientRow } from "@/lib/recipe-input";

/** The calculated nutrition for some rows as they stand, with a status per row that was sent. */
export type Estimate = { nutrition: Nutrition; statuses: Map<number, IngredientLineStatus> } | "failed";

/**
 * Ingredient lines to type, for the recipe itself and for each of its
 * versions and options alike: amount, unit, a name searched in the catalog
 * and the author's recipes (or added as new), a note, and moving or
 * removing. Each line says what it counts as. With `calculate` the rows
 * are sent to the nutrition estimate as they change, for `servings`, and
 * each line says why it counts or does not; the estimate is also handed
 * up through `onEstimate`. `scope` names the lines for a screen reader
 * where the recipe has several lists ("Version 1 ingredient 1 name").
 */
export function IngredientRows({
  rows,
  onChange,
  servings,
  calculate,
  catalog,
  recipes,
  onCatalogAdded,
  onEstimate,
  scope,
}: {
  rows: IngredientRow[];
  onChange: (rows: IngredientRow[]) => void;
  servings: string;
  calculate: boolean;
  catalog: CatalogIngredient[];
  recipes: RecipeSummary[];
  onCatalogAdded: (entry: CatalogIngredient) => void;
  onEstimate?: (estimate: Estimate | undefined) => void;
  scope?: string;
}) {
  const [estimate, setEstimate] = useState<Estimate>();
  const [adding, setAdding] = useState<{ index: number; name: string; basis: NutritionBasis }>();
  const bySlug = useMemo(() => new Map(catalog.map((entry) => [entry.slug, entry])), [catalog]);
  const byRecipeId = useMemo(() => new Map(recipes.map((recipe) => [recipe.id, recipe])), [recipes]);
  const request = useMemo(
    () => (calculate ? toEstimateInput({ servings, ingredients: rows }) : undefined),
    [calculate, servings, rows],
  );
  const requestKey = request ? JSON.stringify(request.input) : undefined;
  const noun = scope ? `${scope} ingredient` : "ingredient";
  const label = noun.charAt(0).toUpperCase() + noun.slice(1);

  // biome-ignore lint/correctness/useExhaustiveDependencies: requestKey stands for request, so it refetches when what is sent changes, not on every keystroke elsewhere.
  useEffect(() => {
    if (!request) {
      setEstimate(undefined);
      return;
    }
    let current = true;
    const timer = setTimeout(() => {
      void estimateRecipeNutrition({ client: apiClient, body: request.input }).then((result) => {
        if (!current) {
          return;
        }
        if (!result.data) {
          setEstimate("failed");
          return;
        }
        const statuses = new Map<number, IngredientLineStatus>();
        for (const [line, status] of result.data.lines.entries()) {
          statuses.set(request.rows[line], status);
        }
        setEstimate({ nutrition: result.data.nutrition, statuses });
      });
    }, 300);
    return () => {
      current = false;
      clearTimeout(timer);
    };
  }, [requestKey]);

  // biome-ignore lint/correctness/useExhaustiveDependencies: the parent hears of each estimate, not of its own callback changing.
  useEffect(() => onEstimate?.(estimate), [estimate]);

  const replaceRow = (index: number, next: IngredientRow) => onChange(rows.map((row, i) => (i === index ? next : row)));

  const updateRow = (index: number, patch: Partial<IngredientRow>) => replaceRow(index, { ...rows[index], ...patch });

  const moveRow = (from: number, to: number) => {
    const moved = [...rows];
    const [row] = moved.splice(from, 1);
    moved.splice(to, 0, row);
    onChange(moved);
    if (adding?.index === from) {
      setAdding({ ...adding, index: to });
    } else if (adding?.index === to) {
      setAdding({ ...adding, index: from });
    }
  };

  const removeRow = (index: number) => {
    onChange(rows.filter((_, i) => i !== index));
    setAdding(undefined);
  };

  return (
    <>
      {rows.map((row, index) => (
        // biome-ignore lint/suspicious/noArrayIndexKey: rows have no id; every field is controlled, and the one uncontrolled state, the name's open list, closes when focus leaves for Remove.
        <div className="field-row ingredient-row" key={index}>
          <label className="narrow">
            Amount
            <input
              type="number"
              min={0}
              step="any"
              value={row.quantity}
              onChange={(e) => updateRow(index, { quantity: e.target.value })}
              placeholder="to taste"
              aria-label={`${label} ${index + 1} amount`}
            />
          </label>
          <label className="narrow">
            Unit
            <select
              value={row.unit}
              onChange={(e) => updateRow(index, { unit: e.target.value })}
              aria-label={`${label} ${index + 1} unit`}
            >
              {unitChoices(row.unit, Boolean(row.recipeId)).map((unit) => (
                <option key={unit} value={unit}>
                  {unit === "" ? "pieces" : unit}
                </option>
              ))}
            </select>
          </label>
          <IngredientPicker
            label={`${label} ${index + 1} name`}
            name={row.name}
            catalog={catalog}
            recipes={recipes}
            onType={(name) => replaceRow(index, retype(row, name, catalog, bySlug, byRecipeId))}
            onPick={(entry) => replaceRow(index, pickEntry(row, entry))}
            onPickRecipe={(recipe) => replaceRow(index, pickRecipe(row, recipe))}
            onAdd={(name) => setAdding({ index, name, basis: basisForUnit(row.unit) })}
          />
          <label>
            Note
            <input
              value={row.note ?? ""}
              onChange={(e) => updateRow(index, { note: e.target.value })}
              placeholder="minced"
              maxLength={200}
              aria-label={`${label} ${index + 1} note`}
            />
          </label>
          <button
            type="button"
            className="button secondary"
            onClick={() => moveRow(index, index - 1)}
            disabled={index === 0}
            aria-label={`Move ${noun} ${index + 1} up`}
          >
            Up
          </button>
          <button
            type="button"
            className="button secondary"
            onClick={() => moveRow(index, index + 1)}
            disabled={index === rows.length - 1}
            aria-label={`Move ${noun} ${index + 1} down`}
          >
            Down
          </button>
          <button
            type="button"
            className="button secondary"
            onClick={() => removeRow(index)}
            aria-label={scope ? `Remove ${noun} ${index + 1}` : undefined}
          >
            Remove
          </button>
          <MatchedTo link={linkOf(row, bySlug, byRecipeId)} onUnlink={() => replaceRow(index, dontCount(row))} />
          {calculate && estimate !== "failed" && (
            <IngredientHint hint={lineHint(estimate?.statuses.get(index), linkOf(row, bySlug, byRecipeId))} />
          )}
          {adding?.index === index && (
            <NewIngredient
              initialName={adding.name}
              initialBasis={adding.basis}
              onCreated={(entry) => {
                onCatalogAdded(entry);
                replaceRow(index, pickEntry(row, entry));
                setAdding(undefined);
              }}
              onCancel={() => setAdding(undefined)}
            />
          )}
        </div>
      ))}
      <button
        type="button"
        className="button secondary"
        onClick={() => onChange([...rows, { ...EMPTY_INGREDIENT }])}
        aria-label={scope ? `Add ${noun}` : undefined}
      >
        + Ingredient
      </button>
    </>
  );
}

/** What a linked line counts as, with a way to stop counting it. */
function MatchedTo({ link, onUnlink }: { link: LineLink | undefined; onUnlink: () => void }) {
  if (!link) {
    return null;
  }
  return (
    <p className="ingredient-hint muted">
      {describeLink(link)}{" "}
      <button type="button" className="button secondary small" onClick={onUnlink}>
        Don&apos;t count it
      </button>
    </p>
  );
}

function IngredientHint({ hint }: { hint: string | undefined }) {
  return hint ? <p className="muted ingredient-hint">{hint}</p> : null;
}
