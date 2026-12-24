"use client";

import { useCallback, useEffect, useRef, useState } from "react";

import { listRecipeHistory, type RecipeHistory } from "@mimos/api-client";

import { apiClient } from "@/lib/api";
import { historyFrom } from "@/lib/recipe-history";

export type RecipeHistoryState =
  { status: "loading" } | { status: "failed" } | { status: "ready"; byRecipe: ReadonlyMap<string, RecipeHistory> };

/**
 * The caller's eight-week recipe history, read each time `reader` (what is
 * open and shows it, null for nothing) changes and again on `reload`. It never blocks what is on screen: a screen that
 * needs it shows its own loading or failed state.
 */
export function useRecipeHistory(reader: string | null, today: string) {
  const [state, setState] = useState<RecipeHistoryState>({ status: "loading" });
  const latest = useRef(0);

  const load = useCallback(async () => {
    const request = ++latest.current;
    const result = await listRecipeHistory({
      client: apiClient,
      query: { from: historyFrom(today), to: today },
    });
    if (request !== latest.current) {
      return;
    }
    setState(
      result.data
        ? { status: "ready", byRecipe: new Map(result.data.map((each) => [each.recipeId, each])) }
        : { status: "failed" },
    );
  }, [today]);

  useEffect(() => {
    if (reader === null) {
      return;
    }
    setState((current) => (current.status === "ready" ? current : { status: "loading" }));
    void load();
    return () => {
      latest.current++;
    };
  }, [reader, load]);

  return { history: state, reloadHistory: load };
}
