package io.github.noahhhx.mimos.recipes.recipe;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A recipe: curated library recipe (no owner, public slug) or personal
 * recipe, owned by an opaque owner id and recording the profile that
 * created it (null when that profile is gone, and for library recipes).
 * Nutrition is per serving: typed in, or calculated from the ingredient
 * lines when the source is {@link NutritionSource#INGREDIENTS} (ADR-0015).
 * The household's star rating (1 to 5) is null until set and always null for
 * library recipes (ADR-0035). {@code ingredientNutrition} holds what each
 * ingredient line contributes, in order, when the source is
 * {@link NutritionSource#INGREDIENTS} and is empty otherwise; the repository
 * fills it on reading.
 */
public record Recipe(
        UUID id,
        @Nullable UUID ownerId,
        @Nullable UUID createdByProfileId,
        @Nullable String slug,
        String title,
        String description,
        int servings,
        @Nullable Integer prepMinutes,
        @Nullable Integer cookMinutes,
        Nutrition nutrition,
        NutritionSource nutritionSource,
        List<String> tags,
        List<Ingredient> ingredients,
        List<RecipeStep> steps,
        Instant createdAt,
        Instant updatedAt,
        @Nullable Integer rating,
        List<Nutrition> ingredientNutrition) {

    public boolean isLibrary() {
        return ownerId == null;
    }

    /** The recipe without the household's rating, which is not for other eyes (ADR-0037). */
    public Recipe unrated() {
        return new Recipe(
                id,
                ownerId,
                createdByProfileId,
                slug,
                title,
                description,
                servings,
                prepMinutes,
                cookMinutes,
                nutrition,
                nutritionSource,
                tags,
                ingredients,
                steps,
                createdAt,
                updatedAt,
                null,
                ingredientNutrition);
    }
}
