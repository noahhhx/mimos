package io.github.noahhhx.mimos.api.planning;

import static io.github.noahhhx.mimos.api.support.TestOptions.cheese;
import static io.github.noahhhx.mimos.api.support.TestOptions.egg;
import static io.github.noahhhx.mimos.api.support.TestOptions.group;
import static io.github.noahhhx.mimos.api.support.TestOptions.line;
import static io.github.noahhhx.mimos.api.support.TestOptions.option;
import static io.github.noahhhx.mimos.api.support.TestOptions.pizza;
import static io.github.noahhhx.mimos.api.support.TestOptions.recipeLine;
import static io.github.noahhhx.mimos.api.support.TestOptions.richCrust;
import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.noahhhx.mimos.api.support.ApiIntegrationTestSupport;
import io.github.noahhhx.mimos.api.support.TestUser;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Options count where a recipe is used (ADR-0045): a planned meal keeps the
 * ones picked, and planned totals, the shopping list, and the log read the
 * recipe with them picked. The pizza is 2 servings of 500 kcal, 20 g protein,
 * 60 g carbs, and 18 g fat; cheese adds 150 kcal, 11.1 g, 1.1 g, 11.2 g and
 * egg 72 kcal, 6.3 g, 0.4 g, 4.8 g per serving.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RecipeOptionsPlanningEndpointTests extends ApiIntegrationTestSupport {

    private static final LocalDate MONDAY = LocalDate.of(2026, 5, 4);

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void aMealIsPlannedWithItsOptionsNamedInTheRecipesOrder() {
        TestUser cook = user();
        JsonNode recipe = toppedPizza(cook);

        JsonNode added = cook.ok(
                HttpMethod.POST,
                entries(),
                entry(recipe, 2, optionId(recipe, 0, 1), optionId(recipe, 0, 0), optionId(recipe, 1, 0)));

        assertThat(optionNames(added)).containsExactly("Cheese", "Egg", "Rich crust");
        assertThat(added.get("options").get(0).get("id").asText())
                .isEqualTo(optionId(recipe, 0, 0).toString());
        JsonNode plan = cook.ok(HttpMethod.GET, "/api/v1/plans/" + MONDAY, null);
        assertThat(optionNames(plan.get("entries").get(0))).containsExactly("Cheese", "Egg", "Rich crust");
        JsonNode plain = cook.ok(HttpMethod.POST, entries(), entry(recipe, 1));
        assertThat(plain.get("options")).isEmpty();
    }

    @Test
    void picksThatTheRecipeDoesNotAllowAreRefused() {
        TestUser cook = user();
        TestUser neighbour = user();
        JsonNode recipe = toppedPizza(cook);
        JsonNode versions = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Versions", "MANUAL", List.of(group("VERSION", null, cheese(null), egg(null)))));
        JsonNode theirs = neighbour.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Theirs", "MANUAL", List.of(group("PICK_ANY", "Toppings", cheese(null)))));

        // Unknown, another recipe's, two from a group that takes one, two versions.
        assertRefused(cook, entry(recipe, 2, UUID.randomUUID()), "has no option");
        assertRefused(cook, entry(recipe, 2, optionId(theirs, 0, 0)), "has no option");
        assertRefused(cook, entry(recipe, 2, optionId(versions, 0, 0)), "has no option");
        assertRefused(cook, entry(versions, 2, optionId(versions, 0, 0), optionId(versions, 0, 1)), "at most one");
        JsonNode oneOf = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Crusts", "MANUAL", List.of(group("PICK_ONE", "Crust", richCrust(null), cheese(null)))));
        assertRefused(cook, entry(oneOf, 2, optionId(oneOf, 0, 0), optionId(oneOf, 0, 1)), "at most one");
        assertThat(cook.ok(HttpMethod.GET, "/api/v1/plans/" + MONDAY, null).get("entries"))
                .isEmpty();
    }

    @Test
    void aFoodTakesNoOptions() {
        TestUser cook = user();
        Map<String, Object> food = new HashMap<>(Map.of(
                "date",
                MONDAY.toString(),
                "mealType",
                "SNACK",
                "food",
                Map.of("catalogSlug", "banana"),
                "servings",
                1));
        food.put("optionIds", List.of(UUID.randomUUID()));
        assertThat(cook.status(HttpMethod.POST, entries(), food)).isEqualTo(400);
        food.remove("optionIds");
        JsonNode planned = cook.ok(HttpMethod.POST, entries(), food);
        String id = planned.get("id").asText();

        assertThat(planned.get("options")).isEmpty();
        assertThat(cook.status(HttpMethod.PATCH, entries() + "/" + id, Map.of("optionIds", List.of())))
                .isEqualTo(400);
    }

    @Test
    void thePicksCanBeChangedAloneAndTheRestOfTheEntryStays() {
        TestUser cook = user();
        JsonNode recipe = toppedPizza(cook);
        JsonNode added = cook.ok(HttpMethod.POST, entries(), entry(recipe, 3, optionId(recipe, 0, 0)));
        String path = entries() + "/" + added.get("id").asText();

        JsonNode changed = cook.ok(
                HttpMethod.PATCH, path, Map.of("optionIds", List.of(optionId(recipe, 0, 1), optionId(recipe, 1, 0))));

        assertThat(optionNames(changed)).containsExactly("Egg", "Rich crust");
        assertThat(changed.get("servings").asDouble()).isEqualTo(3);
        assertThat(changed.get("diners")).hasSize(1);
        assertThat(optionNames(cook.ok(HttpMethod.GET, "/api/v1/plans/" + MONDAY, null)
                        .get("entries")
                        .get(0)))
                .containsExactly("Egg", "Rich crust");

        // Leaving them out keeps them; an empty list plans the recipe as written.
        assertThat(optionNames(cook.ok(HttpMethod.PATCH, path, Map.of("servings", 4))))
                .containsExactly("Egg", "Rich crust");
        assertThat(cook.ok(HttpMethod.PATCH, path, Map.of("optionIds", List.of()))
                        .get("options"))
                .isEmpty();
        assertThat(cook.status(HttpMethod.PATCH, path, Map.of("optionIds", List.of(UUID.randomUUID()))))
                .isEqualTo(400);
    }

    @Test
    void anOptionRemovedFromTheRecipeDropsOutOfTheMealsThatPickedIt() {
        TestUser cook = user();
        JsonNode recipe = toppedPizza(cook);
        UUID cheeseId = optionId(recipe, 0, 0);
        UUID eggId = optionId(recipe, 0, 1);
        cook.ok(HttpMethod.POST, entries(), entry(recipe, 2, cheeseId, eggId));

        cook.ok(
                HttpMethod.PUT,
                "/api/v1/recipes/" + recipe.get("id").asText(),
                pizza("Topped pizza", "MANUAL", List.of(group("PICK_ANY", "Toppings", egg(eggId), richCrust(null)))));

        JsonNode meal = cook.ok(HttpMethod.GET, "/api/v1/plans/" + MONDAY, null)
                .get("entries")
                .get(0);
        assertThat(optionNames(meal)).containsExactly("Egg");
        assertThat(meal.get("options").get(0).get("id").asText()).isEqualTo(eggId.toString());
    }

    @Test
    void severalPicksInAGroupThatNowTakesOneLeaveTheFirstEverywhere() {
        TestUser cook = user();
        JsonNode recipe = toppedPizza(cook);
        UUID cheeseId = optionId(recipe, 0, 0);
        UUID eggId = optionId(recipe, 0, 1);
        UUID crustId = optionId(recipe, 1, 0);
        cook.ok(HttpMethod.POST, entries(), entry(recipe, 2, eggId, cheeseId, crustId));

        // Toppings now take one; Rich crust moves in with them, so two of the three picks share a group.
        cook.ok(
                HttpMethod.PUT,
                "/api/v1/recipes/" + recipe.get("id").asText(),
                pizza(
                        "Topped pizza",
                        "MANUAL",
                        List.of(group("PICK_ONE", "Toppings", cheese(cheeseId), egg(eggId), richCrust(crustId)))));

        JsonNode meal = cook.ok(HttpMethod.GET, "/api/v1/plans/" + MONDAY, null)
                .get("entries")
                .get(0);
        assertThat(optionNames(meal)).containsExactly("Cheese");
        // 2 × (500 + 150), as for the one pick the plan names.
        JsonNode total = cook.ok(HttpMethod.GET, "/api/v1/plans/" + MONDAY + "/my-totals", null)
                .get("days")
                .get(0)
                .get("total");
        assertThat(total.get("calories").asDouble()).isEqualTo(1300);
        JsonNode logged = cook.ok(HttpMethod.POST, "/api/v1/logs", log(recipe, 2, cheeseId));
        assertThat(logged.get("description").asText()).isEqualTo("Topped pizza (Cheese)");
        assertThat(logged.get("nutrition").get("calories").asDouble()).isEqualTo(1300);

        JsonNode exported = cook.ok(HttpMethod.GET, "/api/v1/account/export", null);
        JsonNode exportedMeal = exported.get("mealPlans").get(0).get("entries").get(0);
        assertThat(exportedMeal.get("optionIds")).hasSize(1);
        assertThat(exportedMeal.get("optionIds").get(0).asText()).isEqualTo(cheeseId.toString());
        TestUser fresh = user();
        fresh.ok(HttpMethod.POST, "/api/v1/account/import", exported);
        JsonNode imported = fresh.ok(HttpMethod.GET, "/api/v1/plans/" + MONDAY, null);
        assertThat(optionNames(imported.get("entries").get(0))).containsExactly("Cheese");
    }

    @Test
    void concurrentChangesOfAMealsPicksTakeTurnsAndNeverLeaveTwoFromAGroupThatTakesOne() throws Exception {
        TestUser cook = user();
        JsonNode recipe = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Crusts", "MANUAL", List.of(group("PICK_ONE", "Crust", richCrust(null), cheese(null)))));
        UUID first = optionId(recipe, 0, 0);
        UUID second = optionId(recipe, 0, 1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 15; round++) {
                JsonNode added = cook.ok(HttpMethod.POST, entries(), entry(recipe, 2));
                String path = entries() + "/" + added.get("id").asText();
                CountDownLatch go = new CountDownLatch(1);
                List<Future<Integer>> sent = new ArrayList<>();
                for (UUID pick : round % 3 == 0 ? List.of(first, first) : List.of(first, second)) {
                    sent.add(pool.submit(() -> {
                        go.await();
                        return cook.status(HttpMethod.PATCH, path, Map.of("optionIds", List.of(pick)));
                    }));
                }
                go.countDown();
                for (Future<Integer> status : sent) {
                    assertThat(status.get()).isEqualTo(200);
                }
                Integer picks = jdbc.queryForObject(
                        "select count(*) from meal_plan_entry_option where entry_id = ?::uuid",
                        Integer.class,
                        added.get("id").asText());
                assertThat(picks).isEqualTo(Integer.valueOf(1));
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aMealsPicksAreKeptWhenTheRecipeIsSavedWithoutOptionGroups() {
        TestUser cook = user();
        JsonNode recipe = toppedPizza(cook);
        cook.ok(HttpMethod.POST, entries(), entry(recipe, 2, optionId(recipe, 0, 0)));

        cook.ok(
                HttpMethod.PUT,
                "/api/v1/recipes/" + recipe.get("id").asText(),
                pizza("Topped pizza, edited", "MANUAL", null));

        JsonNode meal = cook.ok(HttpMethod.GET, "/api/v1/plans/" + MONDAY, null)
                .get("entries")
                .get(0);
        assertThat(meal.get("recipeTitle").asText()).isEqualTo("Topped pizza, edited");
        assertThat(optionNames(meal)).containsExactly("Cheese");
    }

    @Test
    void plannedTotalsCountThePickedOptionsOfEachMeal() {
        TestUser cook = user();
        JsonNode recipe = toppedPizza(cook);
        cook.ok(HttpMethod.POST, entries(), entry(recipe, 2, optionId(recipe, 0, 0), optionId(recipe, 0, 1)));
        cook.ok(HttpMethod.POST, entries(), entry(recipe, 1));

        JsonNode monday = cook.ok(HttpMethod.GET, "/api/v1/plans/" + MONDAY + "/my-totals", null)
                .get("days")
                .get(0);

        // 2 × (500 + 150 + 72) and 1 × 500; protein 2 × 37.4 + 20, carbs 2 × 61.5 + 60, fat 2 × 34 + 18.
        assertThat(monday.get("meals").asInt()).isEqualTo(2);
        JsonNode total = monday.get("total");
        assertThat(total.get("calories").asDouble()).isEqualTo(1944);
        assertThat(total.get("proteinG").asDouble()).isEqualTo(94.8);
        assertThat(total.get("carbsG").asDouble()).isEqualTo(183);
        assertThat(total.get("fatG").asDouble()).isEqualTo(86);
    }

    @Test
    void theShoppingListHasThePickedOptionsLinesIncludingARecipeLinkedInAnOption() {
        TestUser cook = user();
        JsonNode sauce = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                withBaseLines(pizza("Tomato sauce", "INGREDIENTS", null), List.of(line(4, null, "Tomato", "tomato"))));
        JsonNode recipe = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza(
                        "Saucy pizza",
                        "MANUAL",
                        List.of(group(
                                "PICK_ANY",
                                "Extras",
                                cheese(null),
                                option(
                                        "Sauce",
                                        List.of(recipeLine(
                                                1,
                                                "tomato sauce",
                                                sauce.get("id").asText())))))));
        cook.ok(HttpMethod.POST, entries(), entry(recipe, 4, optionId(recipe, 0, 0), optionId(recipe, 0, 1)));
        Map<String, Object> tuesday = entry(recipe, 2);
        tuesday.put("date", MONDAY.plusDays(1).toString());
        cook.ok(HttpMethod.POST, entries(), tuesday);

        JsonNode list = cook.ok(HttpMethod.POST, "/api/v1/plans/" + MONDAY + "/shopping-list", null);

        // Flour 400 g + 200 g; mozzarella 200 g; the sauce's 4 tomatoes for the two servings of it planned.
        assertThat(quantity(list, "Flour")).isEqualTo(600);
        assertThat(quantity(list, "Mozzarella")).isEqualTo(200);
        assertThat(quantity(list, "Tomato")).isEqualTo(4);
        assertThat(names(list)).doesNotContain("Eggs", "Egg");
    }

    @Test
    void aLinkedRecipeInTheShoppingListCountsWithNothingPickedOfItsOwn() {
        TestUser cook = user();
        JsonNode sauce = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                withBaseLines(
                        pizza("Sauce with extras", "INGREDIENTS", List.of(group("PICK_ANY", "Heat", egg(null)))),
                        List.of(line(2, null, "Tomato", "tomato"))));
        JsonNode recipe = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                withBaseLines(
                        pizza("Pizza using sauce", "INGREDIENTS", null),
                        List.of(recipeLine(2, "sauce", sauce.get("id").asText()))));
        cook.ok(HttpMethod.POST, entries(), entry(recipe, 2));

        JsonNode list = cook.ok(HttpMethod.POST, "/api/v1/plans/" + MONDAY + "/shopping-list", null);

        assertThat(quantity(list, "Tomato")).isEqualTo(2);
        assertThat(names(list)).doesNotContain("Egg", "Eggs");
    }

    @Test
    void aLogCopiesTheNutritionOfThePickedOptionsAndNamesThemInTheDescription() {
        TestUser cook = user();
        JsonNode recipe = toppedPizza(cook);

        JsonNode logged = cook.ok(
                HttpMethod.POST,
                "/api/v1/logs",
                log(recipe, 1.5, optionId(recipe, 0, 1), optionId(recipe, 0, 0), optionId(recipe, 1, 0)));

        // 1.5 × (500 + 150 + 72 + 81 kcal; 20 + 11.1 + 6.3; 60 + 1.1 + 0.4; 18 + 11.2 + 4.8 + 9.2)
        assertThat(logged.get("description").asText()).isEqualTo("Topped pizza (Cheese, Egg, Rich crust)");
        assertThat(logged.get("nutrition").get("calories").asDouble()).isEqualTo(1204.5);
        assertThat(logged.get("nutrition").get("proteinG").asDouble()).isEqualTo(56.1);
        assertThat(logged.get("nutrition").get("carbsG").asDouble()).isEqualTo(92.3);
        assertThat(logged.get("nutrition").get("fatG").asDouble()).isEqualTo(64.8);
        // Later edits do not rewrite it.
        cook.ok(
                HttpMethod.PUT,
                "/api/v1/recipes/" + recipe.get("id").asText(),
                pizza("Topped pizza", "MANUAL", List.of()));
        assertThat(cook.ok(HttpMethod.GET, "/api/v1/logs?from=" + MONDAY + "&to=" + MONDAY, null)
                        .get(0)
                        .get("nutrition")
                        .get("calories")
                        .asDouble())
                .isEqualTo(1204.5);
    }

    @Test
    void aLogWithoutPicksIsNamedAndCountedAsBefore() {
        TestUser cook = user();
        JsonNode recipe = toppedPizza(cook);

        JsonNode logged = cook.ok(HttpMethod.POST, "/api/v1/logs", log(recipe, 2));

        assertThat(logged.get("description").asText()).isEqualTo("Topped pizza");
        assertThat(logged.get("nutrition").get("calories").asDouble()).isEqualTo(1000);
    }

    @Test
    void aGivenDescriptionIsKeptAndALongNameFallsBackToTheTitle() {
        TestUser cook = user();
        String longTitle = "P".repeat(195);
        JsonNode recipe = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza(longTitle, "MANUAL", List.of(group("PICK_ANY", "Toppings", cheese(null)))));
        Map<String, Object> described = log(recipe, 1, optionId(recipe, 0, 0));
        described.put("description", "Dinner at Sam's");

        assertThat(cook.ok(HttpMethod.POST, "/api/v1/logs", described)
                        .get("description")
                        .asText())
                .isEqualTo("Dinner at Sam's");
        assertThat(cook.ok(HttpMethod.POST, "/api/v1/logs", log(recipe, 1, optionId(recipe, 0, 0)))
                        .get("description")
                        .asText())
                .isEqualTo(longTitle);
    }

    @Test
    void picksCannotBeLoggedWithoutARecipeOrOutsideIt() {
        TestUser cook = user();
        JsonNode recipe = toppedPizza(cook);
        JsonNode other = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Other pizza", "MANUAL", List.of(group("PICK_ANY", "Toppings", egg(null)))));
        Map<String, Object> adHoc = new HashMap<>(Map.of(
                "date",
                MONDAY.toString(),
                "mealType",
                "DINNER",
                "description",
                "Something",
                "nutrition",
                Map.of("calories", 100)));
        adHoc.put("optionIds", List.of(optionId(recipe, 0, 0)));

        assertThat(cook.status(HttpMethod.POST, "/api/v1/logs", adHoc)).isEqualTo(400);
        assertThat(cook.status(HttpMethod.POST, "/api/v1/logs", log(recipe, 1, optionId(other, 0, 0))))
                .isEqualTo(400);
        assertThat(cook.status(HttpMethod.POST, "/api/v1/logs", log(recipe, 1, UUID.randomUUID())))
                .isEqualTo(400);
        assertThat(cook.ok(HttpMethod.GET, "/api/v1/logs?from=" + MONDAY + "&to=" + MONDAY, null))
                .isEmpty();
    }

    private JsonNode toppedPizza(TestUser cook) {
        return cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza(
                        "Topped pizza",
                        "MANUAL",
                        List.of(
                                group("PICK_ANY", "Toppings", cheese(null), egg(null)),
                                group("PICK_ONE", "Crust", richCrust(null)))));
    }

    private static Map<String, Object> withBaseLines(Map<String, Object> recipe, List<Map<String, Object>> lines) {
        recipe.put("ingredients", lines);
        return recipe;
    }

    private void assertRefused(TestUser cook, Map<String, Object> body, String message) {
        TestUser.Response response = cook.send(HttpMethod.POST, entries(), body);
        assertThat(response.status()).isEqualTo(400);
        assertThat(requireNonNull(response.body()).get("detail").asText()).contains(message);
    }

    private static String entries() {
        return "/api/v1/plans/" + MONDAY + "/entries";
    }

    private static Map<String, Object> entry(JsonNode recipe, double servings, UUID... optionIds) {
        Map<String, Object> entry = new HashMap<>(Map.of(
                "date",
                MONDAY.toString(),
                "mealType",
                "DINNER",
                "recipeId",
                recipe.get("id").asText(),
                "servings",
                servings));
        if (optionIds.length > 0) {
            entry.put("optionIds", List.of(optionIds));
        }
        return entry;
    }

    /** A log of a meal takes what a planned one does. */
    private static Map<String, Object> log(JsonNode recipe, double servings, UUID... optionIds) {
        return entry(recipe, servings, optionIds);
    }

    private static UUID optionId(JsonNode recipe, int group, int option) {
        return UUID.fromString(recipe.get("optionGroups")
                .get(group)
                .get("options")
                .get(option)
                .get("id")
                .asText());
    }

    private static List<String> optionNames(JsonNode entry) {
        List<String> names = new ArrayList<>();
        entry.get("options").forEach(option -> names.add(option.get("name").asText()));
        return names;
    }

    private static List<String> names(JsonNode list) {
        List<String> names = new ArrayList<>();
        list.get("items").forEach(item -> names.add(item.get("name").asText()));
        return names;
    }

    private static double quantity(JsonNode list, String name) {
        for (JsonNode item : list.get("items")) {
            if (item.get("name").asText().equalsIgnoreCase(name)) {
                return item.get("quantity").asDouble();
            }
        }
        throw new AssertionError("no " + name + " on " + names(list));
    }

    private TestUser user() {
        return new TestUser(port, objectMapper, jdbc);
    }
}
