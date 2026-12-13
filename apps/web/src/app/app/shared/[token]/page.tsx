"use client";

import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useEffect, useState } from "react";

import { getSharedRecipe, importSharedRecipe, type SharedRecipe } from "@mimos/api-client";

import { BusyLabel } from "@/components/busy-label";
import { useAuth } from "@/components/auth-provider";
import { PageHeader } from "@/components/page-header";
import { SignInPrompt } from "@/components/sign-in-prompt";
import { anonymousClient, apiClient } from "@/lib/api";
import { importPath, sharedPath } from "@/lib/share";

type Preview = { state: "loading" } | { state: "invalid" } | { state: "ok"; data: SharedRecipe };

/**
 * Adding a shared recipe to your own recipes (ADR-0037): what you will get,
 * then a button that copies it. A visitor who is not signed in signs in (or
 * registers) and comes back here. Each press makes another copy, so the
 * button waits for the request.
 */
export default function ImportSharedRecipePage() {
  const { user } = useAuth();
  const params = useParams<{ token: string }>();
  const router = useRouter();
  const [preview, setPreview] = useState<Preview>({ state: "loading" });
  const [importing, setImporting] = useState(false);
  const [importError, setImportError] = useState<string | null>(null);

  const token = params.token ? decodeURIComponent(params.token) : "";
  const subject = user?.profile.sub ?? null;
  useEffect(() => {
    if (!subject || !token) {
      return;
    }
    let cancelled = false;
    void getSharedRecipe({ client: anonymousClient, path: { token } }).then((result) => {
      if (!cancelled) {
        setPreview(result.data ? { state: "ok", data: result.data } : { state: "invalid" });
      }
    });
    return () => {
      cancelled = true;
    };
  }, [subject, token]);

  if (!user) {
    return (
      <>
        <PageHeader eyebrow="Recipes" title="Add a shared recipe" />
        <SignInPrompt returnTo={importPath(token)}>Sign in or create an account to add this recipe.</SignInPrompt>
        <p>
          <Link href={sharedPath(token)}>Read without signing in</Link>
        </p>
      </>
    );
  }

  if (preview.state === "loading") {
    return (
      <>
        <PageHeader eyebrow="Recipes" title="Add a shared recipe" />
        <p className="muted">Loading…</p>
      </>
    );
  }

  if (preview.state === "invalid") {
    return (
      <>
        <PageHeader eyebrow="Recipes" title="Link not valid" />
        <p className="card error" role="alert">
          This link is invalid, or sharing stopped. Ask for a new one.
        </p>
        <p>
          <Link href="/app/recipes">Your recipes</Link>
        </p>
      </>
    );
  }

  const { recipe, subRecipes } = preview.data;

  const add = async () => {
    setImporting(true);
    setImportError(null);
    const result = await importSharedRecipe({ client: apiClient, path: { token } });
    if (!result.data) {
      setImporting(false);
      const problem = result.error as { detail?: string } | undefined;
      setImportError(problem?.detail ?? "Could not add the recipe.");
      return;
    }
    router.push(`/app/recipes/${result.data.id}`);
  };

  return (
    <>
      <PageHeader eyebrow="Recipes" title={`Add "${recipe.title}" to your recipes?`} />

      <section className="card" aria-labelledby="what-heading">
        <h2 id="what-heading">What you get</h2>
        {recipe.description && <p>{recipe.description}</p>}
        <ul className="consequences">
          <li>Your own copy, with ingredients, steps, tags, nutrition and pictures. Edit it freely.</li>
          {subRecipes.length > 0 && (
            <li>A copy of each recipe it uses: {subRecipes.map((sub) => sub.title).join(", ")}.</li>
          )}
          <li>Ingredients they added come along. Their rating does not.</li>
          <li>The copy does not follow later changes. Adding again makes another copy.</li>
        </ul>
        <p>
          <Link href={sharedPath(token)}>Read it first</Link>
        </p>
      </section>

      {importError && (
        <p className="card error" role="alert">
          {importError}
        </p>
      )}
      <div className="button-row">
        <button type="button" className="button" onClick={() => void add()} disabled={importing}>
          <BusyLabel busy={importing} working="Adding…" idle="Add" />
        </button>
        <Link className="button secondary" href="/app/recipes">
          Not now
        </Link>
      </div>
    </>
  );
}
