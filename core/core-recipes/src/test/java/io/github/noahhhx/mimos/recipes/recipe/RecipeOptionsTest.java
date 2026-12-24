package io.github.noahhhx.mimos.recipes.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** What picking options makes of a recipe (ADR-0045): the one place that merges them. */
class RecipeOptionsTest {

    private static final UUID CHEESE = UUID.randomUUID();
    private static final UUID EGG = UUID.randomUUID();
    private static final UUID THIN = UUID.randomUUID();
    private static final UUID PAN = UUID.randomUUID();
    private static final UUID GRILL = UUID.randomUUID();

    private static final Recipe PIZZA = pizza();

    @Test
    void nothingPickedIsTheRecipeAsWritten() {
        Recipe picked = PIZZA.withOptions(Set.of());

        assertThat(picked.ingredients()).isEqualTo(PIZZA.ingredients());
        assertThat(picked.steps()).isEqualTo(PIZZA.steps());
        assertThat(picked.nutrition()).isEqualTo(PIZZA.nutrition());
    }

    @Test
    void pickedLinesFollowTheRecipesInTheRecipesOrderWhateverOrderTheyAreAskedFor() {
        Recipe picked = PIZZA.withOptions(Set.of(EGG, CHEESE));

        assertThat(picked.ingredients()).extracting(Ingredient::name).containsExactly("Dough", "Cheese", "Egg");
    }

    @Test
    void pickedStepsComeAfterTheStepTheyNameAndBeforeTheFirstForZero() {
        Recipe picked = PIZZA.withOptions(Set.of(CHEESE, EGG, THIN, PAN));

        assertThat(picked.steps())
                .extracting(RecipeStep::instruction)
                .containsExactly(
                        "Stretch the dough thin.",
                        "Top it.",
                        "Add cheese.",
                        "Crack the egg on top.",
                        "Bake.",
                        "Fry it in a pan.");
    }

    @Test
    void aStepPastTheEndOfAShortenedMethodComesLast() {
        Recipe stale = recipe(
                List.of(group(
                        OptionGroupKind.PICK_ANY, "Extras", option(EGG, "Egg", 9, "Egg last.", Nutrition.UNKNOWN))),
                PIZZA.nutrition());

        assertThat(stale.withOptions(Set.of(EGG)).steps())
                .extracting(RecipeStep::instruction)
                .containsExactly("Top it.", "Bake.", "Egg last.");
    }

    @Test
    void nutritionIsTheRecipesPlusEachPickedOptionsPerServing() {
        Recipe picked = PIZZA.withOptions(Set.of(CHEESE, EGG));

        // 500 + 150 + 72, 20 + 11.1 + 6.3, 60 + 1.1 + 0.4, 18 + 11.2 + 4.8
        assertThat(picked.nutrition()).isEqualTo(new Nutrition(722.0, 37.4, 61.5, 34.0));
    }

    @Test
    void aValueTheRecipeDoesNotKnowStaysUnknownAndOneAnOptionDoesNotKnowAddsNothing() {
        Recipe unsure = recipe(PIZZA.optionGroups(), new Nutrition(500.0, null, 60.0, 18.0));

        Recipe picked = unsure.withOptions(Set.of(CHEESE, PAN));

        // Pan knows only its calories (30), so it adds nothing to the other values.
        assertThat(picked.nutrition()).isEqualTo(new Nutrition(680.0, null, 61.1, 29.2));
    }

    @Test
    void theResultIsPlainAndKeepsLineNutritionAlignedWithItsLines() {
        Recipe picked = PIZZA.withOptions(Set.of(CHEESE));

        assertThat(picked.optionGroups()).isEmpty();
        assertThat(picked.ingredientNutrition()).hasSize(2).hasSameSizeAs(picked.ingredients());
        assertThat(picked.withOptions(Set.of(EGG)).ingredients()).isEqualTo(picked.ingredients());
    }

    @Test
    void aTypedRecipeHasNoLineNutritionToAlignWith() {
        Recipe typed = new Recipe(
                PIZZA.id(),
                PIZZA.ownerId(),
                null,
                null,
                "Pizza",
                "",
                2,
                null,
                null,
                PIZZA.nutrition(),
                NutritionSource.MANUAL,
                List.of(),
                PIZZA.ingredients(),
                PIZZA.steps(),
                PIZZA.optionGroups(),
                Instant.EPOCH,
                Instant.EPOCH,
                null,
                List.of());

        assertThat(typed.withOptions(Set.of(CHEESE)).ingredientNutrition()).isEmpty();
    }

    @Test
    void severalPicksInAGroupThatTakesOneLeaveTheFirstWhateverTheOrderGiven() {
        assertThat(PIZZA.picked(Set.of(GRILL, PAN, EGG)).stream().map(RecipeOption::id))
                .containsExactly(EGG, PAN);
        assertThat(PIZZA.withOptions(Set.of(GRILL, PAN))).isEqualTo(PIZZA.withOptions(Set.of(PAN)));
    }

    @Test
    void idsTheRecipeDoesNotHaveAreIgnoredWhenMerging() {
        assertThat(PIZZA.withOptions(Set.of(UUID.randomUUID()))).isEqualTo(PIZZA.withOptions(Set.of()));
    }

    @Test
    void aSelectionOfTheRecipesOwnOptionsIsAccepted() {
        PIZZA.requireSelection(Set.of());
        PIZZA.requireSelection(Set.of(CHEESE, EGG, THIN, PAN));
    }

    @Test
    void anIdTheRecipeDoesNotHaveIsRefused() {
        assertThatThrownBy(() -> PIZZA.requireSelection(Set.of(CHEESE, UUID.randomUUID())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void twoOptionsFromAGroupThatTakesOneAreRefused() {
        assertThatThrownBy(() -> PIZZA.requireSelection(Set.of(PAN, GRILL)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void twoVersionsAreRefusedAndOneIsNot() {
        Recipe versions = recipe(
                List.of(group(
                        OptionGroupKind.VERSION,
                        null,
                        option(PAN, "Pan", 2, "Fry it in a pan.", Nutrition.UNKNOWN),
                        option(GRILL, "Grill", 2, "Grill it.", Nutrition.UNKNOWN))),
                PIZZA.nutrition());

        versions.requireSelection(Set.of(PAN));
        assertThatThrownBy(() -> versions.requireSelection(Set.of(PAN, GRILL)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aGroupThatTakesAnyTakesAnyNumber() {
        PIZZA.requireSelection(Set.of(CHEESE, EGG));
    }

    /** What picking an option adds is given per serving of the 2-serving pizza. */
    private static Recipe pizza() {
        return recipe(
                List.of(
                        group(
                                OptionGroupKind.PICK_ANY,
                                "Toppings",
                                option(CHEESE, "Cheese", 1, "Add cheese.", new Nutrition(150.0, 11.1, 1.1, 11.2)),
                                option(EGG, "Egg", 1, "Crack the egg on top.", new Nutrition(72.0, 6.3, 0.4, 4.8))),
                        group(
                                OptionGroupKind.PICK_ONE,
                                "Crust",
                                option(THIN, "Thin", 0, "Stretch the dough thin.", new Nutrition(0.0, 0.0, 0.0, 0.0))),
                        group(
                                OptionGroupKind.PICK_ONE,
                                "Cooked",
                                option(PAN, "Pan", 2, "Fry it in a pan.", new Nutrition(30.0, null, null, null)),
                                option(GRILL, "Grill", 2, "Grill it.", new Nutrition(10.0, null, null, null)))),
                new Nutrition(500.0, 20.0, 60.0, 18.0));
    }

    private static Recipe recipe(List<RecipeOptionGroup> groups, Nutrition base) {
        return new Recipe(
                UUID.randomUUID(),
                UUID.randomUUID(),
                null,
                null,
                "Pizza",
                "",
                2,
                null,
                null,
                base,
                NutritionSource.INGREDIENTS,
                List.of(),
                List.of(new Ingredient(200.0, "g", "Dough", null, null, null)),
                List.of(new RecipeStep("Top it."), new RecipeStep("Bake.")),
                groups,
                Instant.EPOCH,
                Instant.EPOCH,
                null,
                List.of(new Nutrition(100.0, 3.0, 20.0, 1.0)));
    }

    private static RecipeOptionGroup group(OptionGroupKind kind, @Nullable String name, RecipeOption... options) {
        return new RecipeOptionGroup(kind, name, List.of(options));
    }

    /** An option with one line and one step, which adds {@code adds} per serving. */
    private static RecipeOption option(UUID id, String name, int afterStep, String instruction, Nutrition adds) {
        return new RecipeOption(
                id,
                name,
                List.of(new Ingredient(1.0, null, name, null, null, null)),
                List.of(new RecipeOptionStep(afterStep, instruction)),
                adds,
                List.of(adds));
    }
}
