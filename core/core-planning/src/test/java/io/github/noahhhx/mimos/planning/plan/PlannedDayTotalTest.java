package io.github.noahhhx.mimos.planning.plan;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.noahhhx.mimos.recipes.recipe.Nutrition;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlannedDayTotalTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 5);
    private static final UUID ME = UUID.randomUUID();
    private static final UUID PARTNER = UUID.randomUUID();
    private static final PlannedItem STEW = recipe();
    private static final PlannedItem SOUP = recipe();
    private static final PlannedItem SOUP_WITH_CALORIES = recipe();
    private static final PlannedItem CRUMB = recipe();
    private static final PlannedItem NO_PROTEIN = recipe();
    private static final PlannedItem NO_CARBS = recipe();
    private static final PlannedItem NO_FAT = recipe();
    private static final PlannedItem BROTH = recipe();
    private static final PlannedItem BANANA = new PlannedItem.Food("banana", null);
    private static final PlannedItem BAGEL_GRAMS = new PlannedItem.Food("bagel", "g");
    private static final PlannedItem OIL_IN_GRAMS = new PlannedItem.Food("olive-oil", "g");
    private static final Map<PlannedItem, Nutrition> PER_UNIT = Map.ofEntries(
            Map.entry(STEW, new Nutrition(400.0, 20.0, 40.0, 10.0)),
            Map.entry(SOUP, new Nutrition(null, 5.0, 12.0, 3.0)),
            Map.entry(SOUP_WITH_CALORIES, new Nutrition(100.0 / 3, 0.1, 0.0, 1.0)),
            Map.entry(CRUMB, new Nutrition(0.05, 0.05, 0.05, 0.05)),
            Map.entry(NO_PROTEIN, new Nutrition(300.0, null, 30.0, 10.0)),
            Map.entry(NO_CARBS, new Nutrition(200.0, 15.0, null, 5.0)),
            Map.entry(NO_FAT, new Nutrition(100.0, 10.0, 20.0, null)),
            Map.entry(BROTH, new Nutrition(null, 0.0, 0.0, 0.0)),
            Map.entry(BANANA, new Nutrition(105.0, 1.3, 27.0, 0.4)),
            Map.entry(BAGEL_GRAMS, new Nutrition(2.7, 0.1, 0.5, 0.01)),
            Map.entry(OIL_IN_GRAMS, Nutrition.UNKNOWN));

    @Test
    void aMealEatenAloneCountsEveryServing() {
        PlannedDayTotal monday = monday(entry(MONDAY, STEW, 2, ME));

        assertThat(monday.total()).isEqualTo(new Nutrition(800.0, 40.0, 80.0, 20.0));
        assertThat(monday.meals()).isEqualTo(1);
        assertThat(monday.mealsWithoutNutrition()).isZero();
    }

    @Test
    void aSharedMealCountsTheServingsDividedByItsDiners() {
        PlannedDayTotal monday = monday(entry(MONDAY, STEW, 3, ME, PARTNER));

        assertThat(monday.total()).isEqualTo(new Nutrition(600.0, 30.0, 60.0, 15.0));
    }

    @Test
    void aMealOnlySomeoneElseEatsIsNotCounted() {
        PlannedDayTotal monday = monday(entry(MONDAY, STEW, 4, ME, PARTNER), entry(MONDAY, STEW, 1, PARTNER));

        assertThat(monday.total().calories()).isEqualTo(800.0);
        assertThat(monday.meals()).isEqualTo(1);
    }

    @Test
    void anUnknownValueAddsNothingWhileTheMealsKnownValuesCount() {
        PlannedDayTotal monday = monday(entry(MONDAY, STEW, 1, ME), entry(MONDAY, SOUP, 1, ME));

        assertThat(monday.total()).isEqualTo(new Nutrition(400.0, 25.0, 52.0, 13.0));
        assertThat(monday.meals()).isEqualTo(2);
        assertThat(monday.mealsWithoutNutrition()).isEqualTo(1);
    }

    @Test
    void aValueNoMealThatDayKnowsIsUnknownWhileAKnownZeroStaysZero() {
        PlannedDayTotal monday = monday(entry(MONDAY, BROTH, 2, ME));

        assertThat(monday.total()).isEqualTo(new Nutrition(null, 0.0, 0.0, 0.0));
        assertThat(monday.mealsWithoutNutrition()).isEqualTo(1);
    }

    @Test
    void aMealLackingAnyOneValueIsCountedAsWithoutNutrition() {
        PlannedDayTotal monday = monday(
                entry(MONDAY, SOUP, 1, ME),
                entry(MONDAY, NO_PROTEIN, 1, ME),
                entry(MONDAY, NO_CARBS, 1, ME),
                entry(MONDAY, NO_FAT, 1, ME));

        assertThat(monday.total()).isEqualTo(new Nutrition(600.0, 30.0, 62.0, 18.0));
        assertThat(monday.meals()).isEqualTo(4);
        assertThat(monday.mealsWithoutNutrition()).isEqualTo(4);
    }

    @Test
    void eachMealIsRoundedToATenthBeforeTheDayAddsThemUp() {
        PlannedDayTotal monday = monday(entry(MONDAY, CRUMB, 1, ME), entry(MONDAY, CRUMB, 1, ME));

        assertThat(monday.total()).isEqualTo(new Nutrition(0.2, 0.2, 0.2, 0.2));
    }

    @Test
    void aMealWhoseRecipeIsGoneIsCountedAsWithoutNutrition() {
        PlannedDayTotal monday = monday(entry(MONDAY, recipe(), 1, ME));

        assertThat(monday.total()).isEqualTo(Nutrition.UNKNOWN);
        assertThat(monday.mealsWithoutNutrition()).isEqualTo(1);
    }

    @Test
    void aFoodEatenAloneCountsItsWholeAmount() {
        PlannedDayTotal monday = monday(entry(MONDAY, BANANA, 2, ME), entry(MONDAY, BAGEL_GRAMS, 85, ME));

        assertThat(monday.total()).isEqualTo(new Nutrition(439.5, 11.1, 96.5, 1.7));
        assertThat(monday.meals()).isEqualTo(2);
        assertThat(monday.mealsWithoutNutrition()).isZero();
    }

    @Test
    void aSharedFoodCountsItsAmountDividedByItsDiners() {
        PlannedDayTotal monday = monday(entry(MONDAY, BAGEL_GRAMS, 170, ME, PARTNER));

        assertThat(monday.total()).isEqualTo(new Nutrition(229.5, 8.5, 42.5, 0.9));
    }

    @Test
    void aFoodWithAUnitItsBasisDoesNotTakeCountsAsUnknown() {
        PlannedDayTotal monday = monday(entry(MONDAY, OIL_IN_GRAMS, 15, ME), entry(MONDAY, BANANA, 1, ME));

        assertThat(monday.total()).isEqualTo(new Nutrition(105.0, 1.3, 27.0, 0.4));
        assertThat(monday.meals()).isEqualTo(2);
        assertThat(monday.mealsWithoutNutrition()).isEqualTo(1);
    }

    @Test
    void aMealEatenAloneScalesEachValueAsItsLogWould() {
        assertThat(PlannedDayTotal.shareOf(1.25, 1)).isEqualTo(1.25);
        PlannedDayTotal monday = monday(entry(MONDAY, SOUP_WITH_CALORIES, 1.25, ME));

        assertThat(monday.total()).isEqualTo(new Nutrition(41.7, 0.1, 0.0, 1.3));
    }

    @Test
    void theShareOfASharedMealIsRoundedToATenthOfAServingAndNeverBelowIt() {
        assertThat(PlannedDayTotal.shareOf(4, 2)).isEqualTo(2.0);
        assertThat(PlannedDayTotal.shareOf(3, 2)).isEqualTo(1.5);
        assertThat(PlannedDayTotal.shareOf(2, 3)).isEqualTo(0.7);
        assertThat(PlannedDayTotal.shareOf(1.5, 2)).isEqualTo(0.8);
        assertThat(PlannedDayTotal.shareOf(10, 3)).isEqualTo(3.3);
        assertThat(PlannedDayTotal.shareOf(2.5, 2)).isEqualTo(1.3);
        assertThat(PlannedDayTotal.shareOf(0.5, 6)).isEqualTo(0.1);
        assertThat(PlannedDayTotal.shareOf(0.5, 100)).isEqualTo(0.1);
        assertThat(monday(entry(MONDAY, STEW, 1, ME, PARTNER, UUID.randomUUID()))
                        .total()
                        .calories())
                .isEqualTo(120.0);
    }

    @Test
    void aRangeHasEveryDayFromItsFirstToItsLastAcrossWeeks() {
        LocalDate saturday = MONDAY.plusDays(5);
        List<PlannedDayTotal> days = PlannedDayTotal.forRange(
                saturday,
                saturday.plusDays(3),
                ME,
                List.of(entry(MONDAY, STEW, 1, ME), entry(saturday.plusDays(3), STEW, 1, ME)),
                PER_UNIT);

        assertThat(days)
                .extracting(PlannedDayTotal::date)
                .containsExactly(saturday, saturday.plusDays(1), saturday.plusDays(2), saturday.plusDays(3));
        assertThat(days.getFirst()).isEqualTo(new PlannedDayTotal(saturday, Nutrition.UNKNOWN, 0, 0));
        assertThat(days.getLast().total().calories()).isEqualTo(400.0);
    }

    private static PlannedItem recipe() {
        return new PlannedItem.Recipe(UUID.randomUUID(), Set.of());
    }

    private static PlannedDayTotal monday(MealPlanRepository.PlannedMealInput... entries) {
        return PlannedDayTotal.forRange(MONDAY, MONDAY, ME, List.of(entries), PER_UNIT)
                .getFirst();
    }

    private static MealPlanRepository.PlannedMealInput entry(
            LocalDate date, PlannedItem item, double amount, UUID... diners) {
        return new MealPlanRepository.PlannedMealInput(
                UUID.randomUUID(), date, MealType.DINNER, item, amount, Set.of(diners));
    }
}
