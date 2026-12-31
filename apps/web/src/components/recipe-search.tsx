"use client";

import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";

import { listLibraryRecipes, listMyRecipes, type RecipeSummary } from "@mimos/api-client";

import { Combobox } from "@/components/combobox";
import { apiClient } from "@/lib/api";
import { rankRecipeMatches } from "@/lib/recipe-search";

type Found = { query: string; recipes: RecipeSummary[] } | { query: string; failed: true } | null;

/** Finds a recipe from any app page and opens it. */
export function RecipeSearch() {
  const router = useRouter();
  const root = useRef<HTMLDivElement>(null);
  const [text, setText] = useState("");
  const [found, setFound] = useState<Found>(null);
  const query = text.trim();

  useEffect(() => {
    if (query === "") {
      return;
    }
    let stale = false;
    const params = { client: apiClient, query: { q: query } };
    Promise.all([listMyRecipes(params), listLibraryRecipes(params)])
      .then(([mine, library]) =>
        mine.error || library.error
          ? { query, failed: true as const }
          : {
              query,
              recipes: rankRecipeMatches(query, mine.data ?? [], library.data ?? []),
            },
      )
      .catch(() => ({ query, failed: true as const }))
      .then((result) => {
        if (!stale) {
          setFound(result);
        }
      });
    return () => {
      stale = true;
    };
  }, [query]);

  const current = found?.query === query ? found : null;
  const recipes = current && "recipes" in current ? current.recipes : [];
  const emptyText =
    current === null
      ? undefined
      : "failed" in current
        ? "Could not search recipes."
        : recipes.length === 0
          ? "Nothing matches."
          : undefined;

  return (
    <search className="nav-search" ref={root}>
      <svg aria-hidden="true" width="16" height="16" viewBox="0 0 16 16" fill="none" stroke="currentColor">
        <circle cx="6.5" cy="6.5" r="5" />
        <path d="M10.2 10.2 15 15" />
      </svg>
      <Combobox
        label="Find a recipe"
        ariaLabel="Find a recipe"
        value={text}
        emptyText={emptyText}
        options={recipes}
        keyOf={(recipe) => recipe.id}
        onType={setText}
        onChoose={(recipe) => {
          router.push(`/app/recipes/${recipe.id}`);
          setText("");
          setFound(null);
          root.current?.querySelector("input")?.blur();
        }}
        renderOption={(recipe) => (
          <>
            <span className="nav-search-title">{recipe.title}</span>
            <span className="muted">{recipe.isLibrary ? "Library" : "Your recipe"}</span>
          </>
        )}
      />
    </search>
  );
}
