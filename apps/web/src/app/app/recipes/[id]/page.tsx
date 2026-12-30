"use client";

import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useEffect, useId, useState } from "react";

import {
  clearRecipeRating,
  deleteRecipe,
  duplicateRecipe,
  getRecipe,
  rateRecipe,
  type RecipeDetail,
} from "@mimos/api-client";

import { useAuth } from "@/components/auth-provider";
import { BusyLabel } from "@/components/busy-label";
import { PageHeader } from "@/components/page-header";
import { SignInPrompt } from "@/components/sign-in-prompt";
import { RecipeForm } from "@/components/recipe-form";
import { RecipeView } from "@/components/recipe-view";
import { ShareRecipe } from "@/components/share-recipe";
import { StarRating } from "@/components/star-rating";
import { useAdminMode } from "@/lib/admin-mode";
import { apiClient } from "@/lib/api";
import { parseTrail, readCookState, recipeHref } from "@/lib/cook-trail";
import { nextRating } from "@/lib/rating";
import { recalledList, type RememberedList } from "@/lib/recipe-list-view";

/**
 * One recipe: the cook's view by default, with edit and delete for your
 * own recipes. Library recipes are read-only (with a link to their public
 * page).
 */
export default function RecipeDetailPage() {
  const { user } = useAuth();
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const [recipe, setRecipe] = useState<RecipeDetail | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [editing, setEditing] = useState(false);
  const [notFound, setNotFound] = useState(false);
  const [sharing, setSharing] = useState(false);
  const [duplicating, setDuplicating] = useState(false);
  const adminMode = useAdminMode();
  const shareId = useId();
  const [list, setList] = useState<RememberedList>({ href: "/app/recipes", label: "Recipes", filtered: false });
  const [trail, setTrail] = useState<{ id: string; title: string }[]>([]);

  useEffect(() => {
    try {
      setList(recalledList(window.sessionStorage));
    } catch {
      // Storage unavailable: the plain list.
    }
  }, []);

  useEffect(() => {
    // Read ?via= in an effect, as the plan page reads ?week=, rather than useSearchParams.
    const ids = parseTrail(new URLSearchParams(window.location.search).get("via"), params.id);
    setTrail(
      ids.map((id) => {
        let title: string | undefined;
        try {
          title = readCookState(window.sessionStorage, id)?.title;
        } catch {
          // Storage unavailable: the crumb is still a link, just unnamed.
        }
        return { id, title: title || "Recipe" };
      }),
    );
  }, [params.id]);

  useEffect(() => {
    if (!user || !params.id) {
      return;
    }
    let cancelled = false;
    setSharing(false);
    setDuplicating(false);
    void getRecipe({ client: apiClient, path: { recipeId: params.id } }).then((result) => {
      if (cancelled) {
        return;
      }
      if (result.error) {
        if (result.response?.status === 404) {
          setNotFound(true);
        } else {
          setError("Could not load the recipe.");
        }
        return;
      }
      setRecipe(result.data ?? null);
    });
    return () => {
      cancelled = true;
    };
  }, [user, params.id]);

  if (!user) {
    return (
      <>
        <PageHeader title="Recipe" />
        <SignInPrompt>Sign in to use Mimos.</SignInPrompt>
      </>
    );
  }

  if (notFound) {
    return (
      <>
        <p>
          <Link href={list.href}>← Recipes</Link>
        </p>
        <PageHeader title="Recipe not found" />
        <p className="muted">It may have been deleted, or it belongs to someone else.</p>
      </>
    );
  }

  // Until the followed recipe loads, the trail would name the one being left.
  const shownTrail = recipe?.id === params.id ? trail : [];

  const rate = async (star: number) => {
    if (!recipe) {
      return;
    }
    const next = nextRating(recipe.rating, star);
    if (next === null) {
      const result = await clearRecipeRating({ client: apiClient, path: { recipeId: recipe.id } });
      if (result.error) {
        setError("Could not clear the rating.");
        return;
      }
      setError(null);
      setRecipe({ ...recipe, rating: undefined });
      return;
    }
    const result = await rateRecipe({ client: apiClient, path: { recipeId: recipe.id }, body: { stars: next } });
    if (result.error || !result.data) {
      setError("Could not rate the recipe.");
      return;
    }
    setError(null);
    setRecipe(result.data);
  };

  const remove = async () => {
    if (!recipe || !confirm(`Delete "${recipe.title}"? This cannot be undone.`)) {
      return;
    }
    const result = await deleteRecipe({ client: apiClient, path: { recipeId: recipe.id } });
    if (result.error) {
      setError("Could not delete the recipe.");
      return;
    }
    router.push(list.href);
  };

  const duplicate = async () => {
    if (!recipe) {
      return;
    }
    setDuplicating(true);
    const result = await duplicateRecipe({ client: apiClient, path: { recipeId: recipe.id } });
    if (result.error || !result.data) {
      setError("Could not duplicate the recipe.");
      setDuplicating(false);
      return;
    }
    setError(null);
    router.push(recipeHref(result.data.id, []));
  };

  const duplicateButton = (
    <button type="button" className="button secondary" onClick={() => void duplicate()} disabled={duplicating}>
      <BusyLabel busy={duplicating} working="Duplicating…" idle="Duplicate" />
    </button>
  );

  return (
    <>
      {recipe && (shownTrail.length > 0 || list.filtered) ? (
        <nav className="back trail" aria-label="Recipes followed">
          <ol>
            <li>
              <Link href={list.href}>{list.label}</Link>
            </li>
            {shownTrail.map((crumb, index) => (
              <li key={crumb.id}>
                <Link
                  href={recipeHref(
                    crumb.id,
                    shownTrail.slice(0, index).map((c) => c.id),
                  )}
                >
                  {crumb.title}
                </Link>
              </li>
            ))}
            <li aria-current="page">{recipe.title}</li>
          </ol>
        </nav>
      ) : (
        <p className="back">
          <Link href={list.href}>← Recipes</Link>
        </p>
      )}

      {error && (
        <div className="card error" role="alert">
          <p>{error}</p>
        </div>
      )}

      {!recipe ? (
        <p className="muted">Loading…</p>
      ) : editing ? (
        <>
          <PageHeader title="Edit recipe" />
          <RecipeForm
            initial={recipe}
            onSaved={(saved) => {
              setRecipe(saved);
              setEditing(false);
            }}
            onCancel={() => setEditing(false)}
          />
        </>
      ) : (
        <>
          <div className="toolbar">
            <span className="muted">{whose(recipe)}</span>
            {adminMode && (
              <div className="actions">
                {recipe.isLibrary ? (
                  <>
                    {recipe.slug && (
                      <Link className="button secondary" href={`/recipes/${recipe.slug}`}>
                        Public page
                      </Link>
                    )}
                    {duplicateButton}
                    <span className="muted">Library recipes are read-only.</span>
                  </>
                ) : (
                  <>
                    <button
                      type="button"
                      className="button secondary"
                      aria-expanded={sharing}
                      aria-controls={shareId}
                      onClick={() => setSharing((open) => !open)}
                    >
                      Share
                    </button>
                    <button type="button" className="button secondary" onClick={() => setEditing(true)}>
                      Edit
                    </button>
                    {duplicateButton}
                    <button type="button" className="button danger" onClick={() => void remove()}>
                      Delete
                    </button>
                  </>
                )}
              </div>
            )}
          </div>
          {!recipe.isLibrary && (
            <p className="rating-row">
              <StarRating rating={recipe.rating} onChange={(star) => void rate(star)} />
            </p>
          )}
          {/* Keyed so following an ingredient link to another recipe loads that recipe's own ticks. */}
          <RecipeView key={recipe.id} recipe={recipe} via={shownTrail.map((crumb) => crumb.id)}>
            {adminMode && !recipe.isLibrary && sharing && (
              <div id={shareId}>
                <ShareRecipe recipeId={recipe.id} />
              </div>
            )}
          </RecipeView>
        </>
      )}
    </>
  );
}

/** Whose recipe this is, above its actions. */
function whose(recipe: RecipeDetail): string {
  if (recipe.isLibrary) {
    return "Library recipe";
  }
  return recipe.createdBy && !recipe.createdBy.you ? `Added by ${recipe.createdBy.displayName}` : "Your recipe";
}
