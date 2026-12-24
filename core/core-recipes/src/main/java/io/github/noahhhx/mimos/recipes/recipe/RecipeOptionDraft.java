package io.github.noahhhx.mimos.recipes.recipe;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * An option as submitted. The id is one of the recipe's own options, kept
 * so planned meals that picked it keep it, or null for a new one.
 */
public record RecipeOptionDraft(
        @Nullable UUID id, String name, List<Ingredient> ingredients, List<RecipeOptionStep> steps) {}
