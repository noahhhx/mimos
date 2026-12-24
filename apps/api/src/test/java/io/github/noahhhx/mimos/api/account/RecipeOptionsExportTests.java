package io.github.noahhhx.mimos.api.account;

import static io.github.noahhhx.mimos.api.support.TestOptions.cheese;
import static io.github.noahhhx.mimos.api.support.TestOptions.egg;
import static io.github.noahhhx.mimos.api.support.TestOptions.group;
import static io.github.noahhhx.mimos.api.support.TestOptions.line;
import static io.github.noahhhx.mimos.api.support.TestOptions.option;
import static io.github.noahhhx.mimos.api.support.TestOptions.pizza;
import static io.github.noahhhx.mimos.api.support.TestOptions.recipeLine;
import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.noahhhx.mimos.api.support.ApiIntegrationTestSupport;
import io.github.noahhhx.mimos.api.support.TestUser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Recipe options in an account export (ADR-0011, ADR-0045): their ids are
 * keys within the document that planned meals name, and import gives the
 * options new ids and the meals their picks.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RecipeOptionsExportTests extends ApiIntegrationTestSupport {

    private static final String WEEK = "2026-06-01";

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void optionsAndTheMealsThatPickedThemSurviveAnExportAndImport() {
        TestUser cook = user();
        JsonNode sauce = cook.ok(HttpMethod.POST, "/api/v1/recipes", pizza("Sauce", "INGREDIENTS", null));
        JsonNode recipe = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza(
                        "Topped pizza",
                        "MANUAL",
                        List.of(
                                group("PICK_ANY", "Toppings", cheese(null), egg(null)),
                                group(
                                        "PICK_ONE",
                                        "Sauces",
                                        option(
                                                "Own sauce",
                                                List.of(recipeLine(
                                                        1,
                                                        "sauce",
                                                        sauce.get("id").asText())))))));
        UUID cheeseId = optionId(recipe, 0, 0);
        UUID sauceId = optionId(recipe, 1, 0);
        cook.ok(
                HttpMethod.POST,
                "/api/v1/plans/" + WEEK + "/entries",
                Map.of(
                        "date",
                        WEEK,
                        "mealType",
                        "DINNER",
                        "recipeId",
                        recipe.get("id").asText(),
                        "servings",
                        2,
                        "optionIds",
                        List.of(sauceId, cheeseId)));

        JsonNode exported = cook.ok(HttpMethod.GET, "/api/v1/account/export", null);

        assertThat(exported.get("version").asInt()).isEqualTo(13);
        JsonNode exportedPizza = recipeTitled(exported, "Topped pizza");
        assertThat(optionIds(exportedPizza))
                .containsExactly(cheeseId.toString(), optionId(recipe, 0, 1).toString(), sauceId.toString());
        assertThat(exportedPizza
                        .get("optionGroups")
                        .get(0)
                        .get("options")
                        .get(0)
                        .get("steps")
                        .get(0)
                        .get("afterStep")
                        .asInt())
                .isEqualTo(1);
        JsonNode entry = exported.get("mealPlans").get(0).get("entries").get(0);
        assertThat(texts(entry.get("optionIds"))).containsExactlyInAnyOrder(cheeseId.toString(), sauceId.toString());

        TestUser fresh = user();
        JsonNode report = fresh.ok(HttpMethod.POST, "/api/v1/account/import", exported);

        assertThat(report.get("recipes").asInt()).isEqualTo(2);
        assertThat(report.get("plannedMeals").asInt()).isEqualTo(1);
        assertThat(report.get("warnings")).isEmpty();
        JsonNode copied = byTitle(fresh.ok(HttpMethod.GET, "/api/v1/recipes", null), "Topped pizza");
        JsonNode detail =
                fresh.ok(HttpMethod.GET, "/api/v1/recipes/" + copied.get("id").asText(), null);
        assertThat(detail.get("optionGroups").get(0).get("name").asText()).isEqualTo("Toppings");
        assertThat(optionNames(detail)).containsExactly("Cheese", "Egg", "Own sauce");
        assertThat(optionIds(detail)).doesNotContainAnyElementsOf(optionIds(exportedPizza));
        assertThat(detail.get("optionGroups")
                        .get(0)
                        .get("options")
                        .get(0)
                        .get("nutrition")
                        .get("calories")
                        .asInt())
                .isEqualTo(150);
        // The sauce link points at the imported sauce.
        String linked = detail.get("optionGroups")
                .get(1)
                .get("options")
                .get(0)
                .get("ingredients")
                .get(0)
                .get("recipeId")
                .asText();
        assertThat(fresh.ok(HttpMethod.GET, "/api/v1/recipes/" + linked, null)
                        .get("title")
                        .asText())
                .isEqualTo("Sauce");
        JsonNode meal = fresh.ok(HttpMethod.GET, "/api/v1/plans/" + WEEK, null)
                .get("entries")
                .get(0);
        assertThat(meal.get("options").get(0).get("name").asText()).isEqualTo("Cheese");
        assertThat(meal.get("options").get(1).get("name").asText()).isEqualTo("Own sauce");
        assertThat(meal.get("options").get(1).get("id").asText())
                .isEqualTo(optionIds(detail).get(2));
        // And out again: the same options under their own ids.
        JsonNode again = fresh.ok(HttpMethod.GET, "/api/v1/account/export", null);
        assertThat(optionIds(recipeTitled(again, "Topped pizza"))).isEqualTo(optionIds(detail));
    }

    @Test
    void aVersionsRecipeExportsItsGroupWithoutAName() {
        TestUser cook = user();
        cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Versioned", "MANUAL", List.of(group("VERSION", null, cheese(null), egg(null)))));

        JsonNode exported = cook.ok(HttpMethod.GET, "/api/v1/account/export", null);

        JsonNode groups = recipeTitled(exported, "Versioned").get("optionGroups");
        assertThat(groups.get(0).get("kind").asText()).isEqualTo("VERSION");
        assertThat(groups.get(0).has("name")).isFalse();
        TestUser fresh = user();
        fresh.ok(HttpMethod.POST, "/api/v1/account/import", exported);
        assertThat(fresh.ok(HttpMethod.GET, "/api/v1/recipes", null)).hasSize(1);
    }

    @Test
    void aMealNamingAnOptionTheExportLacksIsRefusedWhereItIs() {
        ObjectNode document = exportWithAMeal();
        ArrayNode picks = (ArrayNode)
                document.get("mealPlans").get(0).get("entries").get(0).get("optionIds");
        picks.add(UUID.randomUUID().toString());

        TestUser.Response response = user().send(HttpMethod.POST, "/api/v1/account/import", document);

        assertThat(response.status()).isEqualTo(400);
        assertThat(requireNonNull(response.body()).get("detail").asText())
                .contains("mealPlans[0].entries[0].optionIds[1]")
                .contains("is not one of the export's options");
    }

    @Test
    void aMealNamingAnotherRecipesOptionIsRefused() {
        ObjectNode document = exportWithAMeal();
        ObjectNode other = (ObjectNode) recipeTitled(document, "Other pizza");
        String foreign =
                other.get("optionGroups").get(0).get("options").get(0).get("id").asText();
        ((ArrayNode) document.get("mealPlans").get(0).get("entries").get(0).get("optionIds")).add(foreign);

        TestUser.Response response = user().send(HttpMethod.POST, "/api/v1/account/import", document);

        assertThat(response.status()).isEqualTo(400);
        assertThat(requireNonNull(response.body()).get("detail").asText())
                .contains("mealPlans[0].entries[0]")
                .contains("has no option");
    }

    @Test
    void anOptionIdUsedTwiceInTheDocumentIsRefused() {
        ObjectNode document = exportWithAMeal();
        String first = recipeTitled(document, "Topped pizza")
                .get("optionGroups")
                .get(0)
                .get("options")
                .get(0)
                .get("id")
                .asText();
        ((ObjectNode) recipeTitled(document, "Other pizza")
                        .get("optionGroups")
                        .get(0)
                        .get("options")
                        .get(0))
                .put("id", first);

        TestUser.Response response = user().send(HttpMethod.POST, "/api/v1/account/import", document);

        assertThat(response.status()).isEqualTo(400);
        assertThat(requireNonNull(response.body()).get("detail").asText())
                .contains("optionGroups[0].options[0]: id " + first + " is used by another option");
    }

    @Test
    void aRecipeThatLinksItselfThroughAnOptionIsRefusedWhereItIs() {
        ObjectNode document = exportWithAMeal();
        String otherId = recipeTitled(document, "Other pizza").get("id").asText();
        String toppedId = recipeTitled(document, "Topped pizza").get("id").asText();
        ObjectNode link = objectMapper
                .createObjectNode()
                .put("quantity", 1)
                .put("unit", "servings")
                .put("name", "x");
        ((ArrayNode) recipeTitled(document, "Topped pizza")
                        .get("optionGroups")
                        .get(0)
                        .get("options")
                        .get(0)
                        .get("ingredients"))
                .add(link.deepCopy().put("recipeId", otherId));
        ((ObjectNode) recipeTitled(document, "Other pizza").get("ingredients").get(0))
                .put("recipeId", toppedId)
                .remove("catalogSlug");

        TestUser.Response response = user().send(HttpMethod.POST, "/api/v1/account/import", document);

        assertThat(response.status()).isEqualTo(400);
        assertThat(requireNonNull(response.body()).get("detail").asText()).contains("uses itself as an ingredient");
    }

    @Test
    void anOptionLinkingARecipeTheDocumentLacksIsRefusedWhereItIs() {
        ObjectNode document = exportWithAMeal();
        String nowhere = UUID.randomUUID().toString();
        ObjectNode link = objectMapper
                .createObjectNode()
                .put("quantity", 1)
                .put("unit", "servings")
                .put("name", "x")
                .put("recipeId", nowhere);
        ((ArrayNode) recipeTitled(document, "Other pizza")
                        .get("optionGroups")
                        .get(0)
                        .get("options")
                        .get(0)
                        .get("ingredients"))
                .add(link);

        TestUser.Response response = user().send(HttpMethod.POST, "/api/v1/account/import", document);

        assertThat(response.status()).isEqualTo(400);
        assertThat(requireNonNull(response.body()).get("detail").asText())
                .contains("optionGroups[0].options[0].ingredients[1]: recipeId " + nowhere
                        + " is not one of the export's recipes");
    }

    @Test
    void anOptionLineWhoseIngredientThisServerLacksLosesTheLinkWithAWarning() {
        ObjectNode document = exportWithAMeal();
        ObjectNode cheeseLine = (ObjectNode) recipeTitled(document, "Topped pizza")
                .get("optionGroups")
                .get(0)
                .get("options")
                .get(0)
                .get("ingredients")
                .get(0);
        cheeseLine.put("catalogSlug", "ingredient-of-a-newer-server");

        TestUser fresh = user();
        JsonNode report = fresh.ok(HttpMethod.POST, "/api/v1/account/import", document);

        assertThat(texts(report.get("warnings"))).anyMatch(text -> text.contains("ingredient-of-a-newer-server"));
        JsonNode copied = byTitle(fresh.ok(HttpMethod.GET, "/api/v1/recipes", null), "Topped pizza");
        JsonNode option = fresh.ok(
                        HttpMethod.GET, "/api/v1/recipes/" + copied.get("id").asText(), null)
                .get("optionGroups")
                .get(0)
                .get("options")
                .get(0);
        assertThat(option.get("ingredients").get(0).has("catalogSlug")).isFalse();
        assertThat(option.get("nutrition").size()).isZero();
    }

    /** An export of two pizzas with options and one meal that picked the first one's cheese. */
    private ObjectNode exportWithAMeal() {
        TestUser cook = user();
        JsonNode recipe = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Topped pizza", "MANUAL", List.of(group("PICK_ANY", "Toppings", cheese(null), egg(null)))));
        cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza(
                        "Other pizza",
                        "INGREDIENTS",
                        List.of(group(
                                "PICK_ANY", "Extras", option("Salty", List.of(line(1, "tsp", "Salt", "salt")))))));
        cook.ok(
                HttpMethod.POST,
                "/api/v1/plans/" + WEEK + "/entries",
                Map.of(
                        "date",
                        WEEK,
                        "mealType",
                        "DINNER",
                        "recipeId",
                        recipe.get("id").asText(),
                        "servings",
                        2,
                        "optionIds",
                        List.of(optionId(recipe, 0, 0))));
        return (ObjectNode) cook.ok(HttpMethod.GET, "/api/v1/account/export", null);
    }

    private static JsonNode recipeTitled(JsonNode export, String title) {
        return byTitle(export.get("recipes"), title);
    }

    private static JsonNode byTitle(JsonNode recipes, String title) {
        for (JsonNode recipe : recipes) {
            if (recipe.get("title").asText().equals(title)) {
                return recipe;
            }
        }
        throw new AssertionError("no recipe titled " + title);
    }

    private static UUID optionId(JsonNode recipe, int group, int option) {
        return UUID.fromString(recipe.get("optionGroups")
                .get(group)
                .get("options")
                .get(option)
                .get("id")
                .asText());
    }

    private static List<String> optionIds(JsonNode recipe) {
        List<String> ids = new ArrayList<>();
        recipe.get("optionGroups")
                .forEach(group -> group.get("options")
                        .forEach(option -> ids.add(option.get("id").asText())));
        return ids;
    }

    private static List<String> optionNames(JsonNode recipe) {
        List<String> names = new ArrayList<>();
        recipe.get("optionGroups")
                .forEach(group -> group.get("options")
                        .forEach(option -> names.add(option.get("name").asText())));
        return names;
    }

    private static List<String> texts(JsonNode array) {
        List<String> texts = new ArrayList<>();
        array.forEach(item -> texts.add(item.asText()));
        return texts;
    }

    private TestUser user() {
        return new TestUser(port, objectMapper, jdbc);
    }
}
