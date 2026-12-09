import type { Metadata } from "next";
import { notFound } from "next/navigation";

import { SharedRecipeView } from "@/components/shared-recipe";
import { loadSharedRecipe } from "@/lib/shared-recipe";

/** A share link is private and can be stopped at any moment, so the page is built per request and kept out of search (ADR-0037). */
export const dynamic = "force-dynamic";

export async function generateMetadata({ params }: { params: Promise<{ token: string }> }): Promise<Metadata> {
  const { token } = await params;
  const result = await loadSharedRecipe(token);
  return {
    title: result.data ? `${result.data.recipe.title} | Mimos` : "Recipe not found | Mimos",
    robots: { index: false, follow: false },
    referrer: "no-referrer",
  };
}

export default async function SharedRecipePage({ params }: { params: Promise<{ token: string }> }) {
  const { token } = await params;
  const result = await loadSharedRecipe(token);
  if (result.error || !result.data) {
    notFound();
  }
  const { recipe, subRecipes } = result.data;
  return <SharedRecipeView token={token} recipe={recipe} reachable={subRecipes.map((sub) => sub.id)} />;
}
