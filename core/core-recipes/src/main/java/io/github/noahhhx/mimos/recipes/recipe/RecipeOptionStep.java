package io.github.noahhhx.mimos.recipes.recipe;

/** A step an option adds, coming after the recipe's step number {@code afterStep} (0: before the first). */
public record RecipeOptionStep(int afterStep, String instruction) {}
