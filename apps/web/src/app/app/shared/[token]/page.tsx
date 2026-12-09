"use client";

import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useEffect, useState } from "react";

import { getSharedRecipe, importSharedRecipe, type SharedRecipe } from "@mimos/api-client";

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
        <SignInPrompt returnTo={importPath(token)}>
          Someone shared a recipe with you. Sign in, or create an account, to add a copy to your own recipes.
        </SignInPrompt>
        <p>
          <Link href={sharedPath(token)}>Read the recipe without signing in</Link>
        </p>
      </>
    );
  }

  if (preview.state === "loading") {
    return (
      <>
        <PageHeader eyebrow="Recipes" title="Add a shared recipe" />
        <p className="muted">Loading the recipe…</p>
      </>
    );
  }

  if (preview.state === "invalid") {
    return (
      <>
        <PageHeader eyebrow="Recipes" title="This link cannot be used" />
        <p className="card error" role="alert">
          This share link is not valid, or the person stopped sharing the recipe. Ask them for a new one.
        </p>
        <p>
          <Link href="/app/recipes">Go to your recipes</Link>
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
      <PageHeader eyebrow="Recipes" title={`Add “${recipe.title}” to your recipes?`} />

      <section className="card" aria-labelledby="what-heading">
        <h2 id="what-heading">What you get</h2>
        {recipe.description && <p>{recipe.description}</p>}
        <ul className="consequences">
          <li>
            Your own copy of the recipe, with its ingredients, steps, tags, nutrition and pictures. Change it however
            you like.
          </li>
          {subRecipes.length > 0 && (
            <li>
              A copy of each recipe it uses: {subRecipes.map((sub) => sub.title).join(", ")}. Its ingredient lines link
              to your copies.
            </li>
          )}
          <li>Any ingredients the sharer added to their own catalog come along. Their rating does not.</li>
          <li>The copy does not follow later changes to the original. Adding it again makes another copy.</li>
        </ul>
        <p>
          <Link href={sharedPath(token)}>Read the whole recipe first</Link>
        </p>
      </section>

      {importError && (
        <p className="card error" role="alert">
          {importError}
        </p>
      )}
      <div className="button-row">
        <button type="button" className="button" onClick={() => void add()} disabled={importing}>
          {importing ? "Adding…" : "Add to my recipes"}
        </button>
        <Link className="button secondary" href="/app/recipes">
          Not now
        </Link>
      </div>
    </>
  );
}
