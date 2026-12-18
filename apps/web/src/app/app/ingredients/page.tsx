"use client";

import { useEffect, useState } from "react";

import { type CatalogIngredient, deleteIngredient, listIngredients, type NutritionBasis } from "@mimos/api-client";

import { useAuth } from "@/components/auth-provider";
import { NewIngredient } from "@/components/new-ingredient";
import { PageHeader } from "@/components/page-header";
import { SignInPrompt } from "@/components/sign-in-prompt";
import { apiClient } from "@/lib/api";
import { containsAtWordStart } from "@/lib/catalog-match";

type Load<T> = { state: "loading" } | { state: "error" } | { state: "ok"; data: T };

const BASIS: Record<NutritionBasis, string> = {
  PER_100_G: "100 g",
  PER_100_ML: "100 ml",
  PER_PIECE: "one piece",
};

const byName = (a: CatalogIngredient, b: CatalogIngredient) => a.name.localeCompare(b.name);

/**
 * Ingredients (ADR-0016): the household's own, added beyond the shared set.
 * One row is open at a time: the form to add one ("new") or to change one.
 */
export default function IngredientsPage() {
  const { user } = useAuth();
  const [ingredients, setIngredients] = useState<Load<CatalogIngredient[]>>({ state: "loading" });
  const [open, setOpen] = useState<null | "new" | string>(null);
  const [error, setError] = useState<string | null>(null);
  const [query, setQuery] = useState("");

  const subject = user?.profile.sub ?? null;
  useEffect(() => {
    if (!subject) {
      return;
    }
    let cancelled = false;
    void listIngredients({ client: apiClient }).then((result) => {
      if (!cancelled) {
        setIngredients(
          result.data ? { state: "ok", data: result.data.filter((each) => !each.isShared) } : { state: "error" },
        );
      }
    });
    return () => {
      cancelled = true;
    };
  }, [subject]);

  if (!user) {
    return (
      <>
        <PageHeader title="Ingredients" />
        <SignInPrompt>Sign in to use Mimos.</SignInPrompt>
      </>
    );
  }

  const saved = (entry: CatalogIngredient) => {
    setIngredients((current) =>
      current.state === "ok"
        ? { state: "ok", data: [...current.data.filter((each) => each.slug !== entry.slug), entry].sort(byName) }
        : current,
    );
    setOpen(null);
    // A search that would hide what was just saved makes it look lost.
    if (!containsAtWordStart(entry.name, query)) {
      setQuery("");
    }
  };

  const remove = async (entry: CatalogIngredient) => {
    if (!confirm(`Delete "${entry.name}"? Recipe lines that use it stay but stop counting toward nutrition.`)) {
      return;
    }
    setError(null);
    const result = await deleteIngredient({ client: apiClient, path: { ingredientSlug: entry.slug } });
    if (result.error) {
      setError(`Could not delete ${entry.name}.`);
      return;
    }
    setIngredients((current) =>
      current.state === "ok" ? { state: "ok", data: current.data.filter((each) => each.slug !== entry.slug) } : current,
    );
    setOpen((current) => (current === entry.slug ? null : current));
  };

  // The row being edited stays, even when its new name no longer matches.
  const shown =
    ingredients.state === "ok"
      ? ingredients.data.filter(
          (entry) => query.trim() === "" || open === entry.slug || containsAtWordStart(entry.name, query),
        )
      : [];

  return (
    <>
      <PageHeader
        eyebrow="Kitchen"
        title="Ingredients"
        actions={
          open !== "new" && (
            <button type="button" className="button" onClick={() => setOpen("new")}>
              Add ingredient
            </button>
          )
        }
      />

      {open === "new" && (
        <NewIngredient initialName="" initialBasis="PER_100_G" onCreated={saved} onCancel={() => setOpen(null)} />
      )}
      {ingredients.state === "loading" && <p className="muted">Loading ingredients…</p>}
      {ingredients.state === "error" && (
        <p className="card error" role="alert">
          Could not load ingredients.
        </p>
      )}
      {ingredients.state === "ok" && ingredients.data.length === 0 && open !== "new" && (
        <p className="muted">
          These are ingredients you add beyond the shared ones. Add one here, or from a recipe's ingredient search.
        </p>
      )}
      {ingredients.state === "ok" && ingredients.data.length > 0 && (
        <input
          type="search"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Search by name…"
          aria-label="Search ingredients"
        />
      )}
      {ingredients.state === "ok" && ingredients.data.length > 0 && shown.length === 0 && (
        <p className="muted">Nothing matches "{query.trim()}".</p>
      )}
      {shown.length > 0 && (
        <ul className="ingredient-list">
          {shown.map((entry) =>
            open === entry.slug ? (
              <li key={entry.slug}>
                <NewIngredient
                  initialName={entry.name}
                  initialBasis={entry.basis}
                  initialNutrition={entry.nutrition}
                  existing={entry}
                  onCreated={saved}
                  onCancel={() => setOpen(null)}
                />
              </li>
            ) : (
              <li key={entry.slug}>
                <strong>{entry.name}</strong>
                <span className="muted">
                  Per {BASIS[entry.basis]}: {entry.nutrition.calories} kcal · {entry.nutrition.proteinG} g protein ·{" "}
                  {entry.nutrition.carbsG} g carbs · {entry.nutrition.fatG} g fat
                </span>
                <span className="actions">
                  <button
                    type="button"
                    className="button secondary"
                    aria-label={`Edit ${entry.name}`}
                    onClick={() => setOpen(entry.slug)}
                  >
                    Edit
                  </button>
                  <button
                    type="button"
                    className="button secondary"
                    aria-label={`Delete ${entry.name}`}
                    onClick={() => void remove(entry)}
                  >
                    Delete
                  </button>
                </span>
              </li>
            ),
          )}
        </ul>
      )}
      {error && (
        <p className="card error" role="alert">
          {error}
        </p>
      )}
    </>
  );
}
