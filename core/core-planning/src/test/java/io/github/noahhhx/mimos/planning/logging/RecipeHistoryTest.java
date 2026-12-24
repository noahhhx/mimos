package io.github.noahhhx.mimos.planning.logging;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.noahhhx.mimos.planning.logging.RecipeHistory.Eaten;
import io.github.noahhhx.mimos.planning.plan.MealType;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecipeHistoryTest {

    private static final LocalDate FROM = LocalDate.of(2026, 10, 5);
    private static final LocalDate TO = LocalDate.of(2026, 10, 25);
    private static final UUID STEW = UUID.randomUUID();
    private static final UUID SOUP = UUID.randomUUID();

    @Test
    void lastEatenCanPredateTheRangeWhileDatesStayInsideIt() {
        List<RecipeHistory> history = RecipeHistory.summarize(
                List.of(
                        new Eaten(STEW, LocalDate.of(2026, 9, 1), MealType.DINNER),
                        new Eaten(SOUP, LocalDate.of(2026, 9, 20), MealType.LUNCH),
                        new Eaten(SOUP, LocalDate.of(2026, 10, 7), MealType.LUNCH)),
                FROM,
                TO);

        assertThat(history).hasSize(2);
        RecipeHistory stew = byRecipe(history, STEW);
        assertThat(stew.lastEaten()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(stew.dates()).isEmpty();
        assertThat(byRecipe(history, SOUP).dates()).containsExactly(LocalDate.of(2026, 10, 7));
    }

    @Test
    void aRecipeLoggedAsTwoMealsOnADayIsOneDateWithBothMealsInMealOrder() {
        LocalDate day = LocalDate.of(2026, 10, 10);
        List<RecipeHistory> history = RecipeHistory.summarize(
                List.of(
                        new Eaten(STEW, day, MealType.SNACK),
                        new Eaten(STEW, day, MealType.LUNCH),
                        new Eaten(STEW, day.plusDays(2), MealType.LUNCH),
                        new Eaten(STEW, day.minusDays(30), MealType.BREAKFAST)),
                FROM,
                TO);

        RecipeHistory stew = history.getFirst();
        assertThat(stew.dates()).containsExactly(day, day.plusDays(2));
        assertThat(stew.mealTypes()).containsExactly(MealType.BREAKFAST, MealType.LUNCH, MealType.SNACK);
        assertThat(stew.lastEaten()).isEqualTo(day.plusDays(2));
    }

    private static RecipeHistory byRecipe(List<RecipeHistory> history, UUID recipeId) {
        return history.stream()
                .filter(h -> h.recipeId().equals(recipeId))
                .findFirst()
                .orElseThrow();
    }
}
