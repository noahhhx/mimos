package io.github.noahhhx.mimos.recipes.recipe;

import java.util.List;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

/**
 * A recipe as submitted for creation or replacement, before validation.
 * {@code optionGroups} null on a replacement keeps the options the recipe
 * has (clients from before options never send them); an empty list removes
 * them (ADR-0045).
 */
public record RecipeDraft(
        String title,
        String description,
        int servings,
        @Nullable Integer prepMinutes,
        @Nullable Integer cookMinutes,
        List<String> tags,
        Nutrition nutrition,
        NutritionSource nutritionSource,
        List<Ingredient> ingredients,
        List<RecipeStep> steps,
        @Nullable List<RecipeOptionGroupDraft> optionGroups) {

    /**
     * The draft that would make a recipe like this one for another owner,
     * with the given ingredient lines and its options' lines passed through
     * {@code optionLines}; the options are new ones.
     */
    public static RecipeDraft copyOf(
            Recipe recipe, List<Ingredient> lines, UnaryOperator<List<Ingredient>> optionLines) {
        return new RecipeDraft(
                recipe.title(),
                recipe.description(),
                recipe.servings(),
                recipe.prepMinutes(),
                recipe.cookMinutes(),
                recipe.tags(),
                recipe.nutrition(),
                recipe.nutritionSource(),
                lines,
                recipe.steps(),
                recipe.optionGroups().stream()
                        .map(group -> RecipeOptionGroupDraft.copyOf(group, optionLines))
                        .toList());
    }
}
