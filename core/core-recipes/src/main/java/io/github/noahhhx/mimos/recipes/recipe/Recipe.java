package io.github.noahhhx.mimos.recipes.recipe;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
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
 * fills it on reading. {@code ingredients}, {@code steps} and {@code nutrition}
 * are the recipe as written; its {@code optionGroups} (ADR-0045) say what can be
 * picked on top, and {@link #withOptions} gives the recipe with some picked.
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
        List<RecipeOptionGroup> optionGroups,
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
                optionGroups,
                createdAt,
                updatedAt,
                null,
                ingredientNutrition);
    }

    public boolean hasOptions() {
        return !optionGroups.isEmpty();
    }

    /** Every line the recipe can have: its own, then those of all its options. */
    public List<Ingredient> allIngredients() {
        return Stream.concat(ingredients.stream(), options().flatMap(option -> option.ingredients().stream()))
                .toList();
    }

    /**
     * A 400 unless every id is one of the recipe's options and no more than
     * one is taken from a group that takes one (ADR-0045).
     */
    public void requireSelection(Set<UUID> optionIds) {
        Set<UUID> unknown = new HashSet<>(optionIds);
        options().forEach(option -> unknown.remove(option.id()));
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException(
                    "the recipe has no option " + unknown.iterator().next());
        }
        for (RecipeOptionGroup group : optionGroups) {
            long picked = group.options().stream()
                    .filter(option -> optionIds.contains(option.id()))
                    .count();
            if (group.kind() != OptionGroupKind.PICK_ANY && picked > 1) {
                throw new IllegalArgumentException(
                        group.name() == null ? "pick at most one version" : "pick at most one of " + group.name());
            }
        }
    }

    /**
     * The picks that stand among {@code optionIds}, in the recipe's order: options the recipe has, and from
     * a group that takes one only the first of its options. A meal planned with several of them, before the
     * recipe was edited so the group takes one, reads as the one that stands, so totals, shopping, log,
     * and export agree with what the plan shows. The picks stay stored as they were (ADR-0045).
     */
    public List<RecipeOption> picked(Set<UUID> optionIds) {
        List<RecipeOption> picked = new ArrayList<>();
        for (RecipeOptionGroup group : optionGroups) {
            List<RecipeOption> here = group.options().stream()
                    .filter(option -> optionIds.contains(option.id()))
                    .toList();
            picked.addAll(
                    group.kind() == OptionGroupKind.PICK_ANY
                            ? here
                            : here.stream().limit(1).toList());
        }
        return picked;
    }

    /**
     * The recipe with the options picked: their lines after its own, their
     * steps after the step they name (before the first for 0), in the
     * recipe's order of options, and per-serving nutrition that is its own
     * plus each option's. A value the recipe does not know stays unknown; one
     * an option does not know adds nothing. What reads a recipe for a plan, a
     * shopping list, or a log reads this, with no rules of its own. The result
     * has no options left to pick.
     */
    public Recipe withOptions(Set<UUID> optionIds) {
        List<RecipeOption> picked = picked(optionIds);
        List<Ingredient> lines = new ArrayList<>(ingredients);
        List<Nutrition> lineNutrition = new ArrayList<>(ingredientNutrition);
        List<RecipeStep> merged = new ArrayList<>();
        Nutrition total = nutrition;
        for (RecipeOption option : picked) {
            lines.addAll(option.ingredients());
            // A typed recipe has no per-line nutrition, so its list stays empty rather than misaligned.
            if (!ingredientNutrition.isEmpty()) {
                lineNutrition.addAll(option.ingredientNutrition());
            }
            total = plus(total, option.nutrition());
        }
        addStepsAfter(0, picked, merged);
        for (int i = 0; i < steps.size(); i++) {
            merged.add(steps.get(i));
            addStepsAfter(i + 1, picked, merged);
        }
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
                total,
                nutritionSource,
                tags,
                List.copyOf(lines),
                List.copyOf(merged),
                List.of(),
                createdAt,
                updatedAt,
                rating,
                List.copyOf(lineNutrition));
    }

    private Stream<RecipeOption> options() {
        return optionGroups.stream().flatMap(group -> group.options().stream());
    }

    /** The picked options' steps that come after step {@code number}; one that points past the end comes last. */
    private void addStepsAfter(int number, List<RecipeOption> picked, List<RecipeStep> into) {
        for (RecipeOption option : picked) {
            for (RecipeOptionStep step : option.steps()) {
                if (step.afterStep() == number || (number == steps.size() && step.afterStep() > number)) {
                    into.add(new RecipeStep(step.instruction()));
                }
            }
        }
    }

    private static Nutrition plus(Nutrition base, Nutrition added) {
        return new Nutrition(
                plus(base.calories(), added.calories()),
                plus(base.proteinG(), added.proteinG()),
                plus(base.carbsG(), added.carbsG()),
                plus(base.fatG(), added.fatG()));
    }

    private static @Nullable Double plus(@Nullable Double base, @Nullable Double added) {
        if (base == null || added == null) {
            return base;
        }
        return Math.round((base + added) * 10) / 10.0;
    }
}
