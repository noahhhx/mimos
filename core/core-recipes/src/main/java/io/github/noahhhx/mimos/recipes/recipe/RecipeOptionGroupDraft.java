package io.github.noahhhx.mimos.recipes.recipe;

import java.util.List;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

/** A group of options as submitted, before validation. */
public record RecipeOptionGroupDraft(
        OptionGroupKind kind, @Nullable String name, List<RecipeOptionDraft> options) {

    /** The group as it is stored, ids kept, steps that point past {@code stepCount} moved to the end. */
    static RecipeOptionGroupDraft keeping(RecipeOptionGroup group, int stepCount) {
        return of(group, true, UnaryOperator.identity(), stepCount);
    }

    /** A copy of the group for another recipe: new options, with their lines passed through {@code lines}. */
    static RecipeOptionGroupDraft copyOf(RecipeOptionGroup group, UnaryOperator<List<Ingredient>> lines) {
        return of(group, false, lines, Integer.MAX_VALUE);
    }

    private static RecipeOptionGroupDraft of(
            RecipeOptionGroup group, boolean keepIds, UnaryOperator<List<Ingredient>> lines, int stepCount) {
        return new RecipeOptionGroupDraft(
                group.kind(),
                group.name(),
                group.options().stream()
                        .map(option -> new RecipeOptionDraft(
                                keepIds ? option.id() : null,
                                option.name(),
                                lines.apply(option.ingredients()),
                                option.steps().stream()
                                        .map(step -> new RecipeOptionStep(
                                                Math.min(step.afterStep(), stepCount), step.instruction()))
                                        .toList()))
                        .toList());
    }
}
