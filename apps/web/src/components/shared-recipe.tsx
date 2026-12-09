"use client";

import Link from "next/link";
import { useCallback } from "react";

import { getSharedRecipePicture, type RecipeDetail } from "@mimos/api-client";

import type { PictureLoader } from "@/components/recipe-pictures";
import { RecipeView } from "@/components/recipe-view";
import { anonymousClient } from "@/lib/api";
import { importPath, sharedPath, sharedRecipePath } from "@/lib/share";

/**
 * One recipe of a share, for a visitor who may have no account (ADR-0037).
 * Its ingredient links stay inside the share: a recipe the link does not
 * reach is shown by name only. `reachable` holds the ids the share covers.
 * `rootTitle` is set on a sub-recipe's page, which links back to the shared
 * recipe.
 */
export function SharedRecipeView({
  token,
  recipe,
  reachable,
  rootTitle,
}: {
  token: string;
  recipe: RecipeDetail;
  reachable: string[];
  rootTitle?: string;
}) {
  const inShare = new Set(reachable);
  const loadPicture = useCallback<PictureLoader>(
    async (recipeId, pictureId, signal) => {
      const result = await getSharedRecipePicture({
        client: anonymousClient,
        path: { token, recipeId, pictureId },
        parseAs: "blob",
        signal,
      });
      return result.data instanceof Blob ? result.data : undefined;
    },
    [token],
  );
  return (
    <>
      {rootTitle && (
        <p className="back">
          <Link href={sharedPath(token)}>← {rootTitle}</Link>
        </p>
      )}
      <RecipeView
        recipe={recipe}
        recipeLink={(recipeId) => (inShare.has(recipeId) ? sharedRecipePath(token, recipeId) : null)}
        loadPicture={loadPicture}
      >
        <p className="muted recipe-cta">
          Want your own copy? <Link href={importPath(token)}>Add it to your recipes</Link> to edit it, plan it, and shop
          for it.
        </p>
      </RecipeView>
    </>
  );
}
