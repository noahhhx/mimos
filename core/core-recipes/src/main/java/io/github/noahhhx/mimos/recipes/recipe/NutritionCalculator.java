package io.github.noahhhx.mimos.recipes.recipe;

import io.github.noahhhx.mimos.recipes.recipe.NutritionEstimate.LineStatus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Calculates a recipe's per-serving nutrition from what its lines link to:
 * catalog entries (ADR-0015) and the owner's own recipes (ADR-0018).
 */
final class NutritionCalculator {

    private NutritionCalculator() {}

    /** Nutrition for an amount of one dimension: what a line's link is counted against. */
    private record Measure(MetricUnit.Dimension dimension, double amount, Nutrition nutrition, double recipeServings) {

        double sizeOf(MetricUnit unit) {
            return unit == MetricUnit.RECIPE ? recipeServings : unit.size;
        }
    }

    /** A linked recipe: how many servings it makes, and what one serving holds. */
    record LinkedRecipe(int servings, Nutrition perServing) {}

    /** What lines link to: catalog entries by slug, and linked recipes' per-serving nutrition by id. */
    record Links(Map<String, CatalogIngredient> catalog, Map<UUID, LinkedRecipe> recipes) {

        private @Nullable Measure measureOf(Ingredient line) {
            String slug = line.catalogSlug();
            if (slug != null) {
                CatalogIngredient entry = catalog.get(slug);
                return entry == null
                        ? null
                        : new Measure(entry.basis().dimension, entry.basis().amount, entry.nutrition(), 0);
            }
            UUID recipeId = line.recipeId();
            LinkedRecipe linked = recipeId == null ? null : recipes.get(recipeId);
            return linked == null
                    ? null
                    : new Measure(MetricUnit.Dimension.SERVING, 1, linked.perServing(), linked.servings());
        }
    }

    /** An option's lines, which are calculated whatever the recipe's own source is (ADR-0045). */
    record OptionLines(UUID id, List<Ingredient> lines) {}

    /** A recipe as far as its per-serving nutrition goes. */
    record Node(
            int servings, NutritionSource source, Nutrition typed, List<Ingredient> lines, List<OptionLines> options) {

        /** The lines whose links the calculation reads: the recipe's own when calculated, and its options'. */
        Stream<Ingredient> linesRead() {
            return Stream.concat(
                    source == NutritionSource.INGREDIENTS ? lines.stream() : Stream.empty(),
                    options.stream().flatMap(option -> option.lines().stream()));
        }
    }

    /** What each recipe holds per serving, and what each option adds per serving of its recipe. */
    record Estimates(Map<UUID, NutritionEstimate> recipes, Map<UUID, NutritionEstimate> options) {}

    static NutritionEstimate estimate(List<Ingredient> lines, int servings, Links links) {
        List<LineStatus> statuses = new ArrayList<>();
        List<Nutrition> contributions = new ArrayList<>();
        double calories = 0;
        double proteinG = 0;
        double carbsG = 0;
        double fatG = 0;
        boolean anyCounted = false;
        for (Ingredient line : lines) {
            Measure measure = links.measureOf(line);
            Double quantity = line.quantity();
            if (measure == null) {
                statuses.add(LineStatus.NOT_LINKED);
                contributions.add(Nutrition.UNKNOWN);
                continue;
            }
            if (quantity == null) {
                statuses.add(LineStatus.UNMEASURED);
                contributions.add(Nutrition.UNKNOWN);
                continue;
            }
            Optional<MetricUnit> unit =
                    MetricUnit.parse(line.unit()).filter(candidate -> candidate.dimension == measure.dimension());
            if (unit.isEmpty()) {
                statuses.add(LineStatus.UNIT_NOT_SUPPORTED);
                contributions.add(Nutrition.UNKNOWN);
                continue;
            }
            Nutrition per = measure.nutrition();
            Double perCalories = per.calories();
            Double perProteinG = per.proteinG();
            Double perCarbsG = per.carbsG();
            Double perFatG = per.fatG();
            if (perCalories == null || perProteinG == null || perCarbsG == null || perFatG == null) {
                statuses.add(LineStatus.NUTRITION_UNKNOWN);
                contributions.add(Nutrition.UNKNOWN);
                continue;
            }
            double amounts = quantity * measure.sizeOf(unit.get()) / measure.amount();
            contributions.add(new Nutrition(
                    tenths(amounts * perCalories),
                    tenths(amounts * perProteinG),
                    tenths(amounts * perCarbsG),
                    tenths(amounts * perFatG)));
            calories += amounts * perCalories;
            proteinG += amounts * perProteinG;
            carbsG += amounts * perCarbsG;
            fatG += amounts * perFatG;
            anyCounted = true;
            statuses.add(LineStatus.COUNTED);
        }
        Nutrition perServing = anyCounted
                ? new Nutrition(
                        (double) Math.round(calories / servings),
                        tenths(proteinG / servings),
                        tenths(carbsG / servings),
                        tenths(fatG / servings))
                : Nutrition.UNKNOWN;
        return new NutritionEstimate(perServing, List.copyOf(statuses), List.copyOf(contributions));
    }

    /**
     * The estimates of every recipe in {@code recipes}, which must
     * hold each recipe their lines link to; {@code catalog} holds the
     * entries their lines link to. A linked recipe counts as written, so
     * options are worked out after the recipes and never take part in a walk.
     */
    static Estimates estimates(Map<UUID, Node> recipes, Map<String, CatalogIngredient> catalog) {
        Walk walk = new Walk(recipes, catalog);
        recipes.keySet().forEach(walk::estimate);
        Map<UUID, NutritionEstimate> options = new HashMap<>();
        recipes.values()
                .forEach(node -> node.options()
                        .forEach(option -> options.put(
                                option.id(),
                                NutritionCalculator.estimate(
                                        option.lines(), node.servings(), walk.linksOf(option.lines())))));
        return new Estimates(walk.done, options);
    }

    /** A memoised depth-first walk of the recipes' links. */
    private static final class Walk {

        private final Map<UUID, Node> recipes;
        private final Map<String, CatalogIngredient> catalog;
        private final Map<UUID, NutritionEstimate> done = new HashMap<>();
        private final Set<UUID> walking = new HashSet<>();

        Walk(Map<UUID, Node> recipes, Map<String, CatalogIngredient> catalog) {
            this.recipes = recipes;
            this.catalog = catalog;
        }

        NutritionEstimate estimate(UUID id) {
            NutritionEstimate known = done.get(id);
            if (known != null) {
                return known;
            }
            Node node = recipes.get(id);
            // Saving refuses a cycle, but two saves at once can still make one: a link back to a recipe
            // still being worked out counts as unknown instead of recursing forever.
            if (node == null || !walking.add(id)) {
                return new NutritionEstimate(Nutrition.UNKNOWN, List.of(), List.of());
            }
            NutritionEstimate result = new NutritionEstimate(node.typed(), List.of(), List.of());
            if (node.source() == NutritionSource.INGREDIENTS) {
                result = NutritionCalculator.estimate(node.lines(), node.servings(), linksOf(node.lines()));
            }
            walking.remove(id);
            done.put(id, result);
            return result;
        }

        Links linksOf(List<Ingredient> lines) {
            Map<UUID, LinkedRecipe> linked = new HashMap<>();
            for (Ingredient line : lines) {
                UUID recipeId = line.recipeId();
                if (recipeId != null) {
                    Node target = recipes.get(recipeId);
                    linked.put(
                            recipeId,
                            new LinkedRecipe(
                                    target == null ? 1 : target.servings(),
                                    estimate(recipeId).perServing()));
                }
            }
            return new Links(catalog, linked);
        }
    }

    private static double tenths(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
