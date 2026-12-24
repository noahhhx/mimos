package io.github.noahhhx.mimos.recipes.recipe;

import java.util.List;
import java.util.UUID;

/**
 * Something to pick on top of a recipe (ADR-0045): lines and steps that
 * are added to the recipe's. {@code nutrition} is what picking it adds per
 * serving of the recipe, calculated from the lines whatever the recipe's own
 * source is, and {@code ingredientNutrition} what each line adds (as
 * {@link Recipe#ingredientNutrition()}); the repository fills both on reading.
 */
public record RecipeOption(
        UUID id,
        String name,
        List<Ingredient> ingredients,
        List<RecipeOptionStep> steps,
        Nutrition nutrition,
        List<Nutrition> ingredientNutrition) {}
