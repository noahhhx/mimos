package io.github.noahhhx.mimos.api.account;

import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.noahhhx.mimos.api.support.ApiIntegrationTestSupport;
import io.github.noahhhx.mimos.api.support.TestPictures;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Old exports keep importing (ADR-0011). {@code export/v<N>.json} is a
 * frozen sample of every format version ever released; each one must
 * import into a fresh account on today's schema and rules. Never edit a
 * fixture: when the format changes, add the next one.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ExportFixturesTests extends ApiIntegrationTestSupport {

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper objectMapper;

    private RestClient api() {
        return RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    @Test
    void everyVersionHasAFrozenFixture() {
        for (int version = 1; version <= ExportUpgrader.CURRENT_VERSION; version++) {
            assertThat(new ClassPathResource(fixturePath(version)).exists())
                    .as("format version %d needs a frozen fixture at %s", version, fixturePath(version))
                    .isTrue();
        }
    }

    @Test
    void everyFrozenFixtureImportsCleanly() {
        RestClient api = api();
        for (int version = 1; version <= ExportUpgrader.CURRENT_VERSION; version++) {
            String token = accessToken(createUser());
            JsonNode report = importFixture(api, token, version);
            assertThat(report.get("sourceVersion").asInt()).isEqualTo(version);
            assertThat(report.get("warnings")).as("v%d warnings", version).isEmpty();
            JsonNode reexported = get(api, token, "/api/v1/account/export");
            assertThat(reexported.get("version").asInt()).isEqualTo(ExportUpgrader.CURRENT_VERSION);
        }
    }

    @Test
    void version1RestoresItsContent() {
        RestClient api = api();
        String token = accessToken(createUser());

        JsonNode report = importFixture(api, token, 1);

        assertThat(report.get("recipes").asInt()).isEqualTo(2);
        assertThat(report.get("plannedMeals").asInt()).isEqualTo(2);
        assertThat(report.get("shoppingLists").asInt()).isEqualTo(1);
        assertThat(report.get("mealLogs").asInt()).isEqualTo(3);

        JsonNode recipes = get(api, token, "/api/v1/recipes");
        assertThat(titles(recipes)).containsExactly("Fixture Toast", "Fixture Lentil Soup");
        String soupId = recipes.get(1).get("id").asText();
        JsonNode soup = get(api, token, "/api/v1/recipes/" + soupId);
        assertThat(soup.get("ingredients")).hasSize(3);
        assertThat(soup.get("ingredients").get(2).has("quantity")).isFalse(); // salt, unmeasured
        assertThat(soup.get("tags").toString()).isEqualTo("[\"soup\",\"vegan\"]");
        assertThat(soup.get("nutritionSource").asText()).isEqualTo("MANUAL");
        assertThat(soup.get("nutrition").get("calories").asDouble()).isEqualTo(320);

        JsonNode plan = get(api, token, "/api/v1/plans/2026-09-28");
        assertThat(plan.get("entries")).hasSize(2);
        assertThat(plan.get("entries").get(0).get("recipeId").asText()).isEqualTo(soupId);
        assertThat(plan.get("entries").get(1).get("recipeTitle").asText()).isEqualTo("Shakshuka");
        assertThat(plan.get("entries").get(1).get("servings").asDouble()).isEqualTo(1.5);

        JsonNode list = get(api, token, "/api/v1/plans/2026-09-28/shopping-list");
        assertThat(list.get("generatedAt").asText()).isEqualTo("2026-09-27T16:00:00Z");
        assertThat(list.get("items").get(0).get("checked").asBoolean()).isTrue();
        assertThat(list.get("items").get(1).has("quantity")).isFalse();

        JsonNode logs = get(api, token, "/api/v1/logs?from=2026-09-28&to=2026-09-29");
        assertThat(logs).hasSize(3);
        assertThat(logs.get(0).get("recipeId").asText()).isEqualTo(soupId);
        // Logged nutrition is history: kept as exported, not recomputed from today's recipe.
        assertThat(logs.get(0).get("nutrition").get("calories").asDouble()).isEqualTo(640);
        assertThat(logs.get(1).get("recipeId").asText())
                .isEqualTo(get(api, null, "/api/v1/public/recipes/shakshuka")
                        .get("id")
                        .asText());
        assertThat(logs.get(2).has("recipeId")).isFalse();

        JsonNode exported = get(api, token, "/api/v1/account/export");
        JsonNode exportedSoup = exported.get("recipes").get(1);
        assertThat(exportedSoup.get("createdAt").asText()).isEqualTo("2026-09-01T18:30:00Z");
        assertThat(exportedSoup.get("updatedAt").asText()).isEqualTo("2026-09-05T12:00:00Z");
        assertThat(exported.get("mealLogs").get(0).get("loggedAt").asText()).isEqualTo("2026-09-28T19:45:00Z");
    }

    @Test
    void version2RestoresCalculatedNutrition() {
        RestClient api = api();
        String token = accessToken(createUser());

        importFixture(api, token, 2);

        JsonNode recipes = get(api, token, "/api/v1/recipes");
        JsonNode soup =
                get(api, token, "/api/v1/recipes/" + recipes.get(1).get("id").asText());
        assertThat(soup.get("nutritionSource").asText()).isEqualTo("INGREDIENTS");
        assertThat(soup.get("ingredients").get(0).get("catalogSlug").asText()).isEqualTo("red-lentils");
        assertThat(soup.get("ingredients").get(1).get("note").asText()).isEqualTo("diced");
        // The export's own ingredient comes back under a new slug, and the line follows it.
        JsonNode stock = soup.get("ingredients").get(2);
        assertThat(stock.get("catalogSlug").asText())
                .startsWith("homemade-stock-")
                .isNotEqualTo("homemade-stock-a1b2c3");
        JsonNode own = get(api, token, "/api/v1/ingredients?q=homemade");
        assertThat(own).hasSize(1);
        assertThat(own.get(0).get("isShared").asBoolean()).isFalse();
        assertThat(own.get(0).get("slug").asText())
                .isEqualTo(stock.get("catalogSlug").asText());
        // 250 g red lentils, 2 carrots, and 1 l of the stock (8 kcal per 100 ml) over 4 servings.
        assertThat(soup.get("nutrition").get("calories").asDouble()).isEqualTo(256);
        JsonNode toast =
                get(api, token, "/api/v1/recipes/" + recipes.get(0).get("id").asText());
        assertThat(toast.get("nutritionSource").asText()).isEqualTo("MANUAL");
        assertThat(toast.get("nutrition").get("calories").asDouble()).isEqualTo(150);
    }

    @Test
    void version3RestoresRecipesUsedAsIngredients() {
        RestClient api = api();
        String token = accessToken(createUser());

        importFixture(api, token, 3);

        JsonNode recipes = get(api, token, "/api/v1/recipes");
        assertThat(titles(recipes)).startsWith("Fixture Focaccia Sandwich", "Fixture Focaccia");
        String focacciaId = recipes.get(1).get("id").asText();
        JsonNode sandwich =
                get(api, token, "/api/v1/recipes/" + recipes.get(0).get("id").asText());
        // The sandwich comes first in the document; the link follows the focaccia to its new id.
        JsonNode line = sandwich.get("ingredients").get(0);
        assertThat(line.get("recipeId").asText())
                .isEqualTo(focacciaId)
                .isNotEqualTo("6f1c2a7e-0b1d-4c55-9a52-0d6c1f0a1b03");
        assertThat(line.get("unit").asText()).isEqualTo("servings");
        // 2 servings of the 278 kcal focaccia and 2 tomatoes, over 2 servings.
        assertThat(sandwich.get("nutrition").get("calories").asDouble()).isEqualTo(300);
    }

    @Test
    void version4RestoresEveryPlannedMealAsTheImporters() {
        RestClient api = api();
        String token = accessToken(createUser());

        JsonNode report = importFixture(api, token, 4);

        assertThat(report.get("plannedMeals").asInt()).isEqualTo(2);
        JsonNode entries = get(api, token, "/api/v1/plans/2026-09-28").get("entries");
        assertThat(entries).hasSize(2);
        entries.forEach(entry -> {
            assertThat(entry.get("diners")).hasSize(1);
            assertThat(entry.get("diners").get(0).get("you").asBoolean()).isTrue();
        });
        // A shared dinner keeps the amount cooked; the log keeps the exporter's share of it.
        assertThat(entries.get(0).get("servings").asDouble()).isEqualTo(4);
        JsonNode logs = get(api, token, "/api/v1/logs?from=2026-09-28&to=2026-09-28");
        assertThat(logs.get(0).get("servings").asDouble()).isEqualTo(2);
    }

    @Test
    void version5RestoresTheFuelProfileAndHandEnteredTraining() {
        RestClient api = api();
        String token = accessToken(createUser());

        importFixture(api, token, 5);

        JsonNode profile = get(api, token, "/api/v1/me/fuel-profile");
        assertThat(profile.get("enabled").asBoolean()).isTrue();
        assertThat(profile.get("weightKg").asDouble()).isEqualTo(70);
        assertThat(profile.get("bodyFatPercent").asDouble()).isEqualTo(15);
        assertThat(profile.get("ftpWatts").asInt()).isEqualTo(280);
        assertThat(profile.get("goal").asText()).isEqualTo("FUEL");
        JsonNode sessions = get(api, token, "/api/v1/me/training?from=2026-09-28&to=2026-10-04");
        assertThat(sessions).hasSize(2);
        assertThat(sessions.get(0).get("source").asText()).isEqualTo("MANUAL");
        assertThat(sessions.get(0).get("kind").asText()).isEqualTo("COMPLETED");
        assertThat(sessions.get(1).get("durationMinutes").asInt()).isEqualTo(240);
        assertThat(sessions.get(1).get("workKj").asDouble()).isEqualTo(2742);
    }

    @Test
    void version6RestoresRecipePictures() {
        RestClient api = api();
        String token = accessToken(createUser());

        importFixture(api, token, 6);

        JsonNode recipes = get(api, token, "/api/v1/recipes");
        JsonNode focaccia = null;
        for (JsonNode recipe : recipes) {
            JsonNode detail =
                    get(api, token, "/api/v1/recipes/" + recipe.get("id").asText());
            if (recipe.get("title").asText().equals("Fixture Focaccia")) {
                focaccia = detail;
            } else {
                assertThat(detail.get("pictures"))
                        .as(recipe.get("title").asText())
                        .isEmpty();
            }
        }
        JsonNode pictures = requireNonNull(focaccia, "no focaccia").get("pictures");
        assertThat(pictures).hasSize(1);
        byte[] image = api.get()
                .uri(
                        "/api/v1/recipes/{recipe}/pictures/{picture}",
                        focaccia.get("id").asText(),
                        pictures.get(0).get("id").asText())
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve()
                .body(byte[].class);
        assertThat(image).isEqualTo(TestPictures.PNG);
    }

    @Test
    void version7RestoresPlannedFoods() {
        RestClient api = api();
        String token = accessToken(createUser());

        JsonNode report = importFixture(api, token, 7);

        assertThat(report.get("plannedMeals").asInt()).isEqualTo(4);
        JsonNode own = get(api, token, "/api/v1/ingredients?q=fixture oat bar");
        assertThat(own).hasSize(1);
        JsonNode entries = get(api, token, "/api/v1/plans/2026-09-28").get("entries");
        assertThat(entries).hasSize(4);
        JsonNode banana = entries.get(3);
        assertThat(banana.get("food").get("catalogSlug").asText()).isEqualTo("banana");
        assertThat(banana.get("food").has("unit")).isFalse();
        assertThat(banana.get("servings").asDouble()).isEqualTo(2);
        JsonNode bar = entries.get(2);
        assertThat(bar.get("food").get("name").asText()).isEqualTo("Fixture oat bar");
        assertThat(bar.get("food").get("catalogSlug").asText())
                .isEqualTo(own.get(0).get("slug").asText())
                .isNotEqualTo("fixture-oat-bar-d4e5f6");
        assertThat(bar.get("food").get("unit").asText()).isEqualTo("g");
        assertThat(bar.get("servings").asDouble()).isEqualTo(45);
        assertThat(bar.has("recipeId")).isFalse();
    }

    @Test
    void version8KeepsItemsAddedByHand() {
        RestClient api = api();
        String token = accessToken(createUser());

        importFixture(api, token, 8);

        JsonNode items =
                get(api, token, "/api/v1/plans/2026-09-28/shopping-list").get("items");
        assertThat(items).hasSize(3);
        assertThat(items.get(0).get("added").asBoolean()).isFalse();
        JsonNode binBags = items.get(2);
        assertThat(binBags.get("name").asText()).isEqualTo("bin bags");
        assertThat(binBags.get("unit").asText()).isEqualTo("pack");
        assertThat(binBags.get("added").asBoolean()).isTrue();

        JsonNode exported = get(api, token, "/api/v1/account/export")
                .get("shoppingLists")
                .get(0)
                .get("items");
        assertThat(exported.get(0).has("added")).isFalse();
        assertThat(exported.get(2).get("added").asBoolean()).isTrue();
    }

    @Test
    void version9RestoresRecipeRatings() {
        RestClient api = api();
        String token = accessToken(createUser());

        importFixture(api, token, 9);

        JsonNode recipes = get(api, token, "/api/v1/recipes");
        long rated = 0;
        for (JsonNode recipe : recipes) {
            if (recipe.has("rating")) {
                rated++;
                assertThat(recipe.get("rating").asInt()).isEqualTo(4);
            }
        }
        assertThat(rated).isEqualTo(1);
    }

    @Test
    void version10RestoresRecipeTabs() {
        RestClient api = api();
        String token = accessToken(createUser());

        JsonNode report = importFixture(api, token, 10);

        assertThat(report.get("recipeCollections").asInt()).isEqualTo(2);
        JsonNode tabs = get(api, token, "/api/v1/recipe-collections");
        assertThat(tabs).hasSize(2);
        JsonNode weeknights = tabs.get(0);
        assertThat(weeknights.get("name").asText()).isEqualTo("Fixture weeknights");
        assertThat(weeknights.get("isDefault").asBoolean()).isTrue();
        assertThat(weeknights.get("recipeIds")).hasSize(2);
        assertThat(weeknights.has("pictureId")).isTrue();
        List<String> members = titles(get(
                api, token, "/api/v1/recipe-collections/" + weeknights.get("id").asText() + "/recipes"));
        assertThat(members).contains("Shakshuka");
        assertThat(members).hasSize(weeknights.get("recipeCount").asInt());
        JsonNode empty = tabs.get(1);
        assertThat(empty.get("isDefault").asBoolean()).isFalse();
        assertThat(empty.get("recipeCount").asInt()).isZero();
    }

    @Test
    void version11RestoresPlanNotes() {
        RestClient api = api();
        String token = accessToken(createUser());

        importFixture(api, token, 11);

        // The holiday crosses a week boundary, so both weeks show it.
        JsonNode firstWeek = get(api, token, "/api/v1/plans/2026-09-28").get("notes");
        assertThat(texts(firstWeek)).containsExactly("Fixture dinner out", "Fixture holiday in Spain");
        JsonNode secondWeek = get(api, token, "/api/v1/plans/2026-10-05").get("notes");
        assertThat(texts(secondWeek)).containsExactly("Fixture holiday in Spain");
        JsonNode holiday = secondWeek.get(0);
        assertThat(holiday.get("startDate").asText()).isEqualTo("2026-10-02");
        assertThat(holiday.get("endDate").asText()).isEqualTo("2026-10-09");
        assertThat(holiday.get("createdAt").asText()).isEqualTo("2026-09-27T16:45:00Z");
    }

    @Test
    void version12RestoresItemAdjustments() {
        RestClient api = api();
        String token = accessToken(createUser());

        importFixture(api, token, 12);

        // The removed carrots stay off the list; the lentils keep their changed amount.
        JsonNode items =
                get(api, token, "/api/v1/plans/2026-09-28/shopping-list").get("items");
        assertThat(items).hasSize(3);
        assertThat(items.get(0).get("name").asText()).isEqualTo("red lentils");
        assertThat(items.get(0).get("quantity").asDouble()).isEqualTo(200);
        assertThat(items.get(0).get("edited").asBoolean()).isTrue();
        assertThat(items.get(1).get("edited").asBoolean()).isFalse();

        JsonNode exported = get(api, token, "/api/v1/account/export")
                .get("shoppingLists")
                .get(0)
                .get("items");
        assertThat(exported).hasSize(4);
        assertThat(exported.get(0).get("adjusted").asBoolean()).isTrue();
        assertThat(exported.get(0).get("plannedQuantity").asDouble()).isEqualTo(125);
        assertThat(exported.get(0).has("removed")).isFalse();
        assertThat(exported.get(1).get("name").asText()).isEqualTo("carrots");
        assertThat(exported.get(1).get("removed").asBoolean()).isTrue();
        assertThat(exported.get(2).has("adjusted")).isFalse();
    }

    @Test
    void version13RestoresRecipeOptionsAndTheMealsThatPickedThem() {
        RestClient api = api();
        String token = accessToken(createUser());

        JsonNode report = importFixture(api, token, 13);

        assertThat(report.get("warnings")).isEmpty();
        JsonNode recipes = get(api, token, "/api/v1/recipes");
        String soupId = idOf(recipes, "Fixture Lentil Soup");
        JsonNode soup = get(api, token, "/api/v1/recipes/" + soupId);
        JsonNode groups = soup.get("optionGroups");
        assertThat(groups).hasSize(2);
        assertThat(groups.get(0).get("kind").asText()).isEqualTo("PICK_ANY");
        assertThat(groups.get(0).get("name").asText()).isEqualTo("Toppings");
        JsonNode cheddar = groups.get(0).get("options").get(0);
        assertThat(cheddar.get("name").asText()).isEqualTo("Cheddar");
        assertThat(cheddar.get("id").asText()).isNotEqualTo("6f1c2a7e-0b1d-4c55-9a52-0d6c1f0a1b11");
        assertThat(cheddar.get("steps").get(0).get("afterStep").asInt()).isEqualTo(2);
        // 30 g of cheddar over 4 servings.
        assertThat(cheddar.get("nutrition").get("calories").asDouble()).isEqualTo(30);
        assertThat(groups.get(0).get("options").get(1).get("steps")).isEmpty();
        // An option linking a recipe of the document links its import.
        JsonNode toastLink =
                groups.get(1).get("options").get(0).get("ingredients").get(0);
        assertThat(toastLink.get("recipeId").asText()).isEqualTo(idOf(recipes, "Fixture Toast"));
        JsonNode toast = get(api, token, "/api/v1/recipes/" + idOf(recipes, "Fixture Toast"));
        assertThat(toast.get("optionGroups").get(0).get("kind").asText()).isEqualTo("VERSION");
        assertThat(toast.get("optionGroups").get(0).has("name")).isFalse();

        JsonNode meal =
                get(api, token, "/api/v1/plans/2026-09-28").get("entries").get(0);
        assertThat(meal.get("recipeId").asText()).isEqualTo(soupId);
        assertThat(meal.get("options").get(0).get("name").asText()).isEqualTo("Cheddar");
        assertThat(meal.get("options").get(0).get("id").asText())
                .isEqualTo(cheddar.get("id").asText());
        assertThat(meal.get("options").get(1).get("name").asText()).isEqualTo("Toast");

        JsonNode exportedMeal = get(api, token, "/api/v1/account/export")
                .get("mealPlans")
                .get(0)
                .get("entries")
                .get(0);
        assertThat(exportedMeal.get("optionIds")).hasSize(2);
    }

    private static String idOf(JsonNode recipes, String title) {
        for (JsonNode recipe : recipes) {
            if (recipe.get("title").asText().equals(title)) {
                return recipe.get("id").asText();
            }
        }
        throw new AssertionError("no recipe titled " + title);
    }

    private static List<String> texts(JsonNode notes) {
        List<String> texts = new ArrayList<>();
        notes.forEach(note -> texts.add(note.get("text").asText()));
        return texts;
    }

    private JsonNode importFixture(RestClient api, String token, int version) {
        JsonNode document;
        try (InputStream in = new ClassPathResource(fixturePath(version)).getInputStream()) {
            document = objectMapper.readTree(in);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
        return requireNonNull(
                api.post()
                        .uri("/api/v1/account/import")
                        .headers(headers -> headers.setBearerAuth(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(document)
                        .retrieve()
                        .body(JsonNode.class),
                "import returned no body");
    }

    private static String fixturePath(int version) {
        return "export/v" + version + ".json";
    }

    private static List<String> titles(JsonNode recipes) {
        List<String> titles = new ArrayList<>();
        recipes.forEach(recipe -> titles.add(recipe.get("title").asText()));
        return titles;
    }

    private static JsonNode get(RestClient api, @Nullable String token, String uri) {
        return requireNonNull(
                api.get()
                        .uri(uri)
                        .headers(headers -> {
                            if (token != null) {
                                headers.setBearerAuth(token);
                            }
                        })
                        .retrieve()
                        .body(JsonNode.class),
                "GET " + uri + " returned no body");
    }
}
