import type { Metadata } from "next";
import { notFound } from "next/navigation";

import { SharedRecipeView } from "@/components/shared-recipe";
import { loadSharedRecipe } from "@/lib/shared-recipe";

/** A sub-recipe of a share, which stays readable only while its share is (ADR-0037). */
export const dynamic = "force-dynamic";

type Params = Promise<{ token: string; recipeId: string }>;

export async function generateMetadata({ params }: { params: Params }): Promise<Metadata> {
  const { token, recipeId } = await params;
  const result = await loadSharedRecipe(token);
  const found = result.data?.subRecipes.find((sub) => sub.id === recipeId);
  return {
    title: found ? `${found.title} | Mimos` : "Recipe not found | Mimos",
    robots: { index: false, follow: false },
    referrer: "no-referrer",
  };
}

export default async function SharedSubRecipePage({ params }: { params: Params }) {
  const { token, recipeId } = await params;
  const result = await loadSharedRecipe(token);
  const shared = result.data;
  const recipe = shared?.subRecipes.find((sub) => sub.id === recipeId);
  if (!shared || !recipe) {
    notFound();
  }
  return (
    <SharedRecipeView
      key={recipe.id}
      token={token}
      recipe={recipe}
      reachable={shared.subRecipes.map((sub) => sub.id)}
      rootTitle={shared.recipe.title}
    />
  );
}
