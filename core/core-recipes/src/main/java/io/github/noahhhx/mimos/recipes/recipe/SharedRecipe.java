package io.github.noahhhx.mimos.recipes.recipe;

import java.util.List;

/**
 * What a share link shows (ADR-0037): the shared recipe and the recipes it
 * reaches that belong to its household. None carries the household's rating.
 */
public record SharedRecipe(Recipe recipe, List<Recipe> subRecipes) {}
