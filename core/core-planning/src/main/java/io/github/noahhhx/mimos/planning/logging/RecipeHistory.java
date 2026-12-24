package io.github.noahhhx.mimos.planning.logging;

import io.github.noahhhx.mimos.planning.plan.MealType;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * When one recipe was eaten: its latest log on or before the range's end,
 * the distinct days it was logged within the range, and the meals it was
 * ever logged as. A recipe logged twice in a day was eaten once that day.
 */
public record RecipeHistory(UUID recipeId, LocalDate lastEaten, List<LocalDate> dates, List<MealType> mealTypes) {

    /** One recipe logged as one meal on one day. */
    public record Eaten(UUID recipeId, LocalDate date, MealType mealType) {}

    /** Groups eaten rows (all dated on or before {@code to}) by recipe. */
    static List<RecipeHistory> summarize(List<Eaten> eaten, LocalDate from, LocalDate to) {
        Map<UUID, List<Eaten>> byRecipe = new LinkedHashMap<>();
        for (Eaten row : eaten) {
            byRecipe.computeIfAbsent(row.recipeId(), id -> new ArrayList<>()).add(row);
        }
        return byRecipe.entrySet().stream()
                .map(entry -> of(entry.getKey(), entry.getValue(), from, to))
                .toList();
    }

    private static RecipeHistory of(UUID recipeId, List<Eaten> rows, LocalDate from, LocalDate to) {
        LocalDate last =
                rows.stream().map(Eaten::date).max(Comparator.naturalOrder()).orElseThrow();
        Set<LocalDate> inRange = new TreeSet<>();
        Set<MealType> meals = EnumSet.noneOf(MealType.class);
        for (Eaten row : rows) {
            if (!row.date().isBefore(from) && !row.date().isAfter(to)) {
                inRange.add(row.date());
            }
            meals.add(row.mealType());
        }
        return new RecipeHistory(recipeId, last, List.copyOf(inRange), List.copyOf(meals));
    }
}
