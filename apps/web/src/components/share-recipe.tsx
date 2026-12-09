"use client";

import { useEffect, useState } from "react";

import { getRecipeShare, shareRecipe, unshareRecipe, type RecipeShare } from "@mimos/api-client";

import { apiClient } from "@/lib/api";
import { appBaseUrl } from "@/lib/config";
import { shareLink } from "@/lib/share";

type Share = { state: "loading" } | { state: "off" } | { state: "on"; share: RecipeShare };

/**
 * Share a personal recipe by link (ADR-0037): make the link, copy it, and
 * stop sharing. Anyone with the link can read the recipe and its
 * sub-recipes, so stopping says what it ends.
 */
export function ShareRecipe({ recipeId }: { recipeId: string }) {
  const [share, setShare] = useState<Share>({ state: "loading" });
  const [busy, setBusy] = useState(false);
  const [copied, setCopied] = useState<"yes" | "failed" | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    setShare({ state: "loading" });
    setCopied(null);
    void getRecipeShare({ client: apiClient, path: { recipeId } }).then((result) => {
      if (cancelled) {
        return;
      }
      if (result.data) {
        setShare({ state: "on", share: result.data });
      } else {
        setShare({ state: "off" });
        if (result.response?.status !== 404) {
          setError("Could not check whether this recipe is shared.");
        }
      }
    });
    return () => {
      cancelled = true;
    };
  }, [recipeId]);

  const start = async () => {
    setBusy(true);
    setError(null);
    const result = await shareRecipe({ client: apiClient, path: { recipeId } });
    setBusy(false);
    if (!result.data) {
      setError("Could not share the recipe.");
      return;
    }
    setShare({ state: "on", share: result.data });
  };

  const stop = async () => {
    setBusy(true);
    setError(null);
    const result = await unshareRecipe({ client: apiClient, path: { recipeId } });
    setBusy(false);
    if (result.error) {
      setError("Could not stop sharing the recipe.");
      return;
    }
    setCopied(null);
    setShare({ state: "off" });
  };

  const link = share.state === "on" ? shareLink(appBaseUrl, share.share.token) : "";
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(link);
      setCopied("yes");
    } catch {
      setCopied("failed");
    }
  };

  if (share.state === "loading") {
    return null;
  }

  return (
    <section className="card" aria-labelledby={`share-heading-${recipeId}`}>
      <h2 id={`share-heading-${recipeId}`}>Share this recipe</h2>
      {share.state === "off" ? (
        <>
          <p>
            Make a link anyone can open without an account. They see this recipe and the recipes it uses, and can add a
            copy to their own.
          </p>
          <div className="button-row">
            <button type="button" className="button secondary" onClick={() => void start()} disabled={busy}>
              {busy ? "Sharing…" : "Share by link"}
            </button>
          </div>
        </>
      ) : (
        <>
          <p>
            Anyone with this link can read this recipe and the recipes it uses. Edits show the next time they open it.
          </p>
          <label>
            Share link
            <input type="text" readOnly value={link} onFocus={(event) => event.target.select()} />
          </label>
          <div className="button-row">
            <button type="button" className="button" onClick={() => void copy()}>
              Copy link
            </button>
            <button type="button" className="button secondary" onClick={() => void stop()} disabled={busy}>
              {busy ? "Stopping…" : "Stop sharing"}
            </button>
          </div>
          <p className="muted" role="status">
            {copied === "yes" && "Link copied."}
            {copied === "failed" && "Could not copy. Select the link and copy it."}
          </p>
        </>
      )}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
    </section>
  );
}
