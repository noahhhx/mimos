package io.github.noahhhx.mimos.api.account;

import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.noahhhx.mimos.api.support.ApiIntegrationTestSupport;
import io.github.noahhhx.mimos.api.support.TestPictures;
import io.github.noahhhx.mimos.api.support.TestRecipes;
import io.github.noahhhx.mimos.api.support.TestUser;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Account export and import end to end (ADR-0011): a user's data survives
 * a round trip into a fresh account, import is refused for an account that
 * has data, and a bad document writes nothing.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountEndpointTests extends ApiIntegrationTestSupport {

    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 28);

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbc;

    private RestClient api() {
        return RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    @Test
    void roundTripRestoresEverythingInAFreshAccount() {
        RestClient api = api();
        String source = accessToken(createUser());
        String soupId = TestRecipes.create(api, source, "Export Soup").get("id").asText();
        String toastId =
                TestRecipes.create(api, source, "Export Toast").get("id").asText();
        String shakshukaId =
                get(api, null, "/api/v1/public/recipes/shakshuka").get("id").asText();
        byte[] jpeg = TestPictures.jpeg();
        TestPictures.add(api, source, UUID.fromString(soupId), TestPictures.PNG);
        TestPictures.add(api, source, UUID.fromString(soupId), jpeg);

        send(
                api,
                source,
                "PUT",
                "/api/v1/recipes/" + soupId + "/rating",
                objectMapper.createObjectNode().put("stars", 4));

        JsonNode tab = send(
                api,
                source,
                "POST",
                "/api/v1/recipe-collections",
                objectMapper.valueToTree(Map.of(
                        "name", "Export tab",
                        "tags", List.of("Test"),
                        "filterTags", List.of("Soup", "Test"),
                        "recipeIds", List.of(soupId, shakshukaId))));
        String tabId = tab.get("id").asText();
        TestPictures.put(api, source, "/api/v1/recipe-collections/" + tabId + "/picture", jpeg);
        api.put()
                .uri("/api/v1/recipe-collections/{tab}/default", tabId)
                .headers(headers -> headers.setBearerAuth(source))
                .retrieve()
                .toBodilessEntity();
        send(
                api,
                source,
                "POST",
                "/api/v1/recipe-collections",
                objectMapper.valueToTree(
                        Map.of("name", "Empty export tab", "tags", List.of(), "recipeIds", List.of())));

        plan(api, source, MONDAY, "DINNER", soupId, 2);
        plan(api, source, MONDAY.plusDays(1), "BREAKFAST", shakshukaId, 1);
        plan(api, source, MONDAY.plusDays(2), "LUNCH", toastId, 1.5);
        send(
                api,
                source,
                "POST",
                "/api/v1/plan-notes",
                objectMapper
                        .createObjectNode()
                        .put("text", "Holiday in Spain")
                        .put("startDate", MONDAY.plusDays(5).toString())
                        .put("endDate", MONDAY.plusDays(12).toString()));
        send(
                api,
                source,
                "POST",
                "/api/v1/plan-notes",
                objectMapper.createObjectNode().put("text", "Restaurant").put("startDate", MONDAY.toString()));
        JsonNode list = send(api, source, "POST", "/api/v1/plans/" + MONDAY + "/shopping-list", null);
        String firstItem = list.get("items").get(0).get("id").asText();
        send(
                api,
                source,
                "PATCH",
                "/api/v1/plans/" + MONDAY + "/shopping-list/items/" + firstItem,
                objectMapper.createObjectNode().put("checked", true));
        log(api, source, objectMapper.createObjectNode().put("recipeId", soupId).put("servings", 2), "DINNER", 0);
        log(api, source, objectMapper.createObjectNode().put("recipeId", shakshukaId), "BREAKFAST", 1);
        ObjectNode adHoc = objectMapper.createObjectNode().put("description", "Handful of almonds");
        adHoc.set("nutrition", objectMapper.createObjectNode().put("calories", 180));
        log(api, source, adHoc, "SNACK", 1);

        JsonNode exported = exportFrom(api, source);
        assertThat(exported.get("format").asText()).isEqualTo("mimos.export");
        assertThat(exported.get("version").asInt()).isEqualTo(ExportUpgrader.CURRENT_VERSION);
        assertThat(exported.get("recipes")).hasSize(2);
        JsonNode entries = exported.get("mealPlans").get(0).get("entries");
        assertThat(entries).hasSize(3);
        // Library recipes travel by slug, never by this server's id.
        assertThat(entries.get(1).get("librarySlug").asText()).isEqualTo("shakshuka");
        assertThat(entries.get(1).has("recipeId")).isFalse();
        assertThat(exported.get("shoppingLists")
                        .get(0)
                        .get("items")
                        .get(0)
                        .get("checked")
                        .asBoolean())
                .isTrue();
        assertThat(exported.get("mealLogs")).hasSize(3);
        JsonNode exportedNotes = exported.get("planNotes");
        assertThat(exportedNotes).hasSize(2);
        assertThat(exportedNotes.get(0).get("text").asText()).isEqualTo("Restaurant");
        assertThat(exportedNotes.get(1).get("endDate").asText())
                .isEqualTo(MONDAY.plusDays(12).toString());
        assertThat(pictureData(recipeTitled(exported, "Export Soup")))
                .containsExactly(base64(TestPictures.PNG), base64(jpeg));
        assertThat(pictureData(recipeTitled(exported, "Export Toast"))).isEmpty();
        assertThat(recipeTitled(exported, "Export Soup").get("rating").asInt()).isEqualTo(4);
        assertThat(recipeTitled(exported, "Export Toast").has("rating")).isFalse();
        JsonNode tabs = exported.get("recipeCollections");
        assertThat(tabs).hasSize(2);
        assertThat(tabs.get(0).get("name").asText()).isEqualTo("Export tab");
        assertThat(tabs.get(0).get("tags").get(0).asText()).isEqualTo("test");
        assertThat(tabs.get(0).get("filterTags")).extracting(JsonNode::asText).containsExactly("soup", "test");
        assertThat(tabs.get(0).get("recipeIds").get(0).asText()).isEqualTo(soupId);
        assertThat(tabs.get(0).get("librarySlugs").get(0).asText()).isEqualTo("shakshuka");
        assertThat(tabs.get(0).get("picture").asText()).isEqualTo(base64(jpeg));
        assertThat(tabs.get(0).get("isDefault").asBoolean()).isTrue();
        assertThat(tabs.get(1).has("picture")).isFalse();
        assertThat(tabs.get(1).has("isDefault")).isFalse();

        String target = accessToken(createUser());
        JsonNode report = importInto(api, target, exported, 200);
        assertThat(report.get("sourceVersion").asInt()).isEqualTo(ExportUpgrader.CURRENT_VERSION);
        assertThat(report.get("recipes").asInt()).isEqualTo(2);
        assertThat(report.get("recipeCollections").asInt()).isEqualTo(2);
        assertThat(report.get("plannedMeals").asInt()).isEqualTo(3);
        assertThat(report.get("shoppingLists").asInt()).isEqualTo(1);
        assertThat(report.get("mealLogs").asInt()).isEqualTo(3);
        assertThat(report.get("fuelProfile").asBoolean()).isFalse();
        assertThat(report.get("trainingSessions").asInt()).isZero();
        assertThat(report.get("warnings")).isEmpty();

        JsonNode reexported = exportFrom(api, target);
        assertThat(comparable(reexported)).isEqualTo(comparable(exported));
        assertThat(get(api, target, "/api/v1/plans/" + MONDAY.plusDays(7)).get("notes"))
                .hasSize(1);
        List<String> importedIds = new ArrayList<>();
        reexported
                .get("recipes")
                .forEach(recipe -> importedIds.add(recipe.get("id").asText()));
        assertThat(importedIds).doesNotContain(soupId, toastId);
        String importedSoup = recipeTitled(reexported, "Export Soup").get("id").asText();
        JsonNode pictures = get(api, target, "/api/v1/recipes/" + importedSoup).get("pictures");
        assertThat(pictures).hasSize(2);
        assertThat(get(api, target, "/api/v1/recipes/" + importedSoup)
                        .get("rating")
                        .asInt())
                .isEqualTo(4);
        assertThat(api.get()
                        .uri(
                                "/api/v1/recipes/{recipe}/pictures/{picture}",
                                importedSoup,
                                pictures.get(1).get("id").asText())
                        .headers(headers -> headers.setBearerAuth(target))
                        .retrieve()
                        .body(byte[].class))
                .isEqualTo(jpeg);
    }

    @Test
    void plannedFoodsTravelByTheirIngredientAndAnUnknownOneIsSkipped() {
        TestUser source = new TestUser(port, objectMapper, jdbc);
        String week = "/api/v1/plans/" + MONDAY;
        String bar = source.ok(
                        HttpMethod.POST,
                        "/api/v1/ingredients",
                        Map.of(
                                "name",
                                "Export bar",
                                "basis",
                                "PER_100_G",
                                "nutrition",
                                Map.of("calories", 400, "proteinG", 8, "carbsG", 60, "fatG", 14)))
                .get("slug")
                .asText();
        source.ok(HttpMethod.POST, week + "/entries", food(MONDAY, "SNACK", "banana", null, 2));
        source.ok(HttpMethod.POST, week + "/entries", food(MONDAY, "BREAKFAST", bar, "g", 45));

        JsonNode exported = source.ok(HttpMethod.GET, "/api/v1/account/export", null);

        JsonNode entries = exported.get("mealPlans").get(0).get("entries");
        assertThat(entries).hasSize(2);
        assertThat(entries.get(0).get("food").get("catalogSlug").asText()).isEqualTo(bar);
        assertThat(entries.get(0).get("food").get("unit").asText()).isEqualTo("g");
        assertThat(entries.get(0).get("servings").asDouble()).isEqualTo(45);
        assertThat(entries.get(1).get("food").get("catalogSlug").asText()).isEqualTo("banana");
        assertThat(entries.get(1).get("food").has("unit")).isFalse();
        assertThat(entries.get(1).has("recipeId")).isFalse();

        TestUser fresh = new TestUser(port, objectMapper, jdbc);
        JsonNode report = fresh.ok(HttpMethod.POST, "/api/v1/account/import", exported);
        assertThat(report.get("plannedMeals").asInt()).isEqualTo(2);
        assertThat(report.get("warnings")).isEmpty();
        String importedBar = fresh.ok(HttpMethod.GET, "/api/v1/ingredients?q=export bar", null)
                .get(0)
                .get("slug")
                .asText();
        JsonNode restored = fresh.ok(HttpMethod.GET, week, null).get("entries");
        assertThat(restored)
                .extracting(entry -> entry.get("food").get("catalogSlug").asText())
                .containsExactly(importedBar, "banana");
        assertThat(restored.get(0).get("food").get("name").asText()).isEqualTo("Export bar");
        assertThat(restored.get(0).get("servings").asDouble()).isEqualTo(45);

        ObjectNode unknown = (ObjectNode) exported.deepCopy();
        ((ObjectNode) unknown.get("mealPlans").get(0).get("entries").get(1).get("food"))
                .put("catalogSlug", "retired-fruit");
        TestUser another = new TestUser(port, objectMapper, jdbc);
        JsonNode skipped = another.ok(HttpMethod.POST, "/api/v1/account/import", unknown);
        assertThat(skipped.get("plannedMeals").asInt()).isEqualTo(1);
        assertThat(skipped.get("warnings").get(0).asText())
                .isEqualTo(
                        "Ingredient \"retired-fruit\" is not in this server's catalog:" + " 1 planned food skipped.");
    }

    @Test
    void aPlannedMealNeedsExactlyOneOfARecipeALibraryRecipeAndAFood() {
        TestUser person = new TestUser(port, objectMapper, jdbc);
        ObjectNode both = fixture();
        ((ObjectNode) both.get("mealPlans").get(0).get("entries").get(0))
                .putObject("food")
                .put("catalogSlug", "banana");

        JsonNode problem =
                person.send(HttpMethod.POST, "/api/v1/account/import", both).body();

        assertThat(requireNonNull(problem).get("detail").asText())
                .isEqualTo("mealPlans[0].entries[0]: a planned meal needs exactly one of recipeId, librarySlug,"
                        + " and food");
    }

    @Test
    void aPictureThatIsNotAnImageIsNamedAndNothingIsWritten() {
        RestClient api = api();
        String token = accessToken(createUser());
        ObjectNode document = fixture("export/v6.json");
        ArrayNode pictures = ((ObjectNode) document.get("recipes").get(0)).putArray("pictures");
        pictures.addObject().put("data", base64(TestPictures.PNG));
        pictures.addObject().put("data", base64("GIF89a\u0001\0\u0001\0".getBytes(StandardCharsets.ISO_8859_1)));

        JsonNode problem = importInto(api, token, document, 400);

        assertThat(problem.get("detail").asText())
                .isEqualTo("recipes[0].pictures[1]: a picture must be a JPEG, PNG, or WebP image");
        assertThat(get(api, token, "/api/v1/recipes")).isEmpty();
        importInto(api, token, fixture("export/v6.json"), 200);
    }

    private static JsonNode recipeTitled(JsonNode export, String title) {
        for (JsonNode recipe : export.get("recipes")) {
            if (recipe.get("title").asText().equals(title)) {
                return recipe;
            }
        }
        throw new AssertionError("the export has no recipe titled " + title);
    }

    private static Map<String, Object> food(
            LocalDate date, String mealType, String slug, @Nullable String unit, double amount) {
        Map<String, Object> food = new HashMap<>();
        food.put("catalogSlug", slug);
        if (unit != null) {
            food.put("unit", unit);
        }
        return Map.of("date", date.toString(), "mealType", mealType, "food", food, "servings", amount);
    }

    private static List<String> pictureData(JsonNode recipe) {
        List<String> data = new ArrayList<>();
        recipe.get("pictures").forEach(picture -> data.add(picture.get("data").asText()));
        return data;
    }

    private static String base64(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }

    @Test
    void aSharedHouseholdExportsOnlyTheExportersMealsAndLogs() {
        TestUser host = new TestUser(port, objectMapper, jdbc);
        TestUser guest = new TestUser(port, objectMapper, jdbc);
        guest.join(host);
        UUID stew = host.recipe("Household Stew");
        String week = "/api/v1/plans/" + MONDAY;
        String nextWeek = "/api/v1/plans/" + MONDAY.plusWeeks(1);
        host.ok(HttpMethod.POST, week + "/entries", meal(MONDAY, "DINNER", stew, 4));
        host.ok(HttpMethod.POST, week + "/entries", meal(MONDAY, "LUNCH", stew, 1));
        guest.ok(HttpMethod.POST, week + "/entries", meal(MONDAY.plusDays(1), "BREAKFAST", stew, 1));
        host.ok(HttpMethod.POST, nextWeek + "/entries", meal(MONDAY.plusWeeks(1), "LUNCH", stew, 1));
        host.ok(HttpMethod.POST, week + "/shopping-list", null);
        host.ok(HttpMethod.POST, "/api/v1/logs", meal(MONDAY, "DINNER", stew, 2));
        host.ok(HttpMethod.POST, "/api/v1/logs", meal(MONDAY, "LUNCH", stew, 1));
        guest.ok(HttpMethod.POST, "/api/v1/logs", meal(MONDAY, "DINNER", stew, 2));

        JsonNode exported = guest.ok(HttpMethod.GET, "/api/v1/account/export", null);

        assertThat(titles(exported.get("recipes"))).containsExactly("Household Stew");
        assertThat(exported.get("shoppingLists")).hasSize(1);
        assertThat(exported.get("mealPlans"))
                .as("the week the guest eats nothing in is left out")
                .hasSize(1);
        JsonNode entries = exported.get("mealPlans").get(0).get("entries");
        assertThat(meals(entries)).containsExactlyInAnyOrder("2026-09-28 DINNER 4.0", "2026-09-29 BREAKFAST 1.0");
        assertThat(meals(exported.get("mealLogs"))).containsExactly("2026-09-28 DINNER 2.0");

        TestUser fresh = new TestUser(port, objectMapper, jdbc);
        JsonNode report = fresh.ok(HttpMethod.POST, "/api/v1/account/import", exported);
        assertThat(report.get("plannedMeals").asInt()).isEqualTo(2);
        assertThat(report.get("mealLogs").asInt()).isEqualTo(1);
        fresh.ok(HttpMethod.GET, week, null)
                .get("entries")
                .forEach(entry -> assertThat(dinerIds(entry)).containsExactly(fresh.profileId.toString()));
        assertThat(comparable(fresh.ok(HttpMethod.GET, "/api/v1/account/export", null)))
                .isEqualTo(comparable(exported));
    }

    @Test
    void theFuelProfileAndHandEnteredTrainingTravelButSyncedTrainingDoesNot() {
        TestUser source = new TestUser(port, objectMapper, jdbc);
        source.ok(
                HttpMethod.PUT,
                "/api/v1/me/fuel-profile",
                Map.of("enabled", true, "weightKg", 70, "sex", "MALE", "ftpWatts", 280, "goal", "FUEL"));
        source.ok(
                HttpMethod.POST,
                "/api/v1/me/training",
                Map.of(
                        "date",
                        MONDAY.toString(),
                        "kind",
                        "COMPLETED",
                        "sport",
                        "RIDE",
                        "durationMinutes",
                        90,
                        "intensity",
                        "ENDURANCE"));
        source.ok(
                HttpMethod.POST,
                "/api/v1/me/training",
                Map.of(
                        "date",
                        MONDAY.plusDays(5).toString(),
                        "sport",
                        "RUN",
                        "durationMinutes",
                        45,
                        "intensity",
                        "HARD",
                        "workKj",
                        600));
        jdbc.update("""
                insert into training_session (id, profile_id, session_date, source, kind, sport, duration_minutes,
                                              external_id)
                values (?, ?, ?, 'INTERVALS_ICU', 'PLANNED', 'RIDE', 60, 'event-1')
                """, UUID.randomUUID(), source.profileId, Date.valueOf(MONDAY));

        JsonNode exported = source.ok(HttpMethod.GET, "/api/v1/account/export", null);

        assertThat(exported.get("fuelProfile").get("weightKg").asDouble()).isEqualTo(70);
        assertThat(exported.get("trainingSessions")).hasSize(2);
        assertThat(exported.get("trainingSessions").get(0).has("source"))
                .as("only hand-entered sessions are exported, so none names a source")
                .isFalse();

        TestUser target = new TestUser(port, objectMapper, jdbc);
        JsonNode report = target.ok(HttpMethod.POST, "/api/v1/account/import", exported);

        assertThat(report.get("fuelProfile").asBoolean()).isTrue();
        assertThat(report.get("trainingSessions").asInt()).isEqualTo(2);
        assertThat(target.ok(HttpMethod.GET, "/api/v1/me/fuel-profile", null))
                .isEqualTo(source.ok(HttpMethod.GET, "/api/v1/me/fuel-profile", null));
        String week = "/api/v1/me/training?from=" + MONDAY + "&to=" + MONDAY.plusDays(6);
        assertThat(target.ok(HttpMethod.GET, week, null)).hasSize(2);
        assertThat(comparable(target.ok(HttpMethod.GET, "/api/v1/account/export", null)))
                .isEqualTo(comparable(exported));
    }

    @Test
    void aFuelProfileOrATrainingSessionAloneMakesAnAccountNotEmpty() {
        TestUser withProfile = new TestUser(port, objectMapper, jdbc);
        withProfile.ok(
                HttpMethod.PUT,
                "/api/v1/me/fuel-profile",
                Map.of("enabled", false, "weightKg", 60, "sex", "FEMALE", "goal", "FUEL"));
        TestUser withSession = new TestUser(port, objectMapper, jdbc);
        withSession.ok(
                HttpMethod.POST,
                "/api/v1/me/training",
                Map.of("date", MONDAY.toString(), "sport", "RUN", "durationMinutes", 30, "intensity", "EASY"));

        for (TestUser user : List.of(withProfile, withSession)) {
            assertThat(user.status(HttpMethod.POST, "/api/v1/account/import", fixture()))
                    .isEqualTo(409);
            assertThat(user.ok(HttpMethod.GET, "/api/v1/recipes", null)).isEmpty();
        }
    }

    @Test
    void aRecipeTabAloneMakesAnAccountNotEmpty() {
        TestUser withTab = new TestUser(port, objectMapper, jdbc);
        withTab.ok(
                HttpMethod.POST,
                "/api/v1/recipe-collections",
                Map.of("name", "Only a tab", "tags", List.of(), "recipeIds", List.of()));

        assertThat(withTab.status(HttpMethod.POST, "/api/v1/account/import", fixture()))
                .isEqualTo(409);
        assertThat(withTab.ok(HttpMethod.GET, "/api/v1/recipes", null)).isEmpty();
    }

    @Test
    void aPlanNoteAloneMakesAnAccountNotEmpty() {
        TestUser withNote = new TestUser(port, objectMapper, jdbc);
        withNote.ok(HttpMethod.POST, "/api/v1/plan-notes", Map.of("text", "Only a note", "startDate", "2026-10-05"));

        assertThat(withNote.status(HttpMethod.POST, "/api/v1/account/import", fixture()))
                .isEqualTo(409);
        assertThat(withNote.ok(HttpMethod.GET, "/api/v1/plans/2026-10-05", null).get("notes"))
                .hasSize(1);
    }

    @Test
    void aLibraryRecipeMissingHereIsLeftOutOfItsTabs() {
        TestUser target = new TestUser(port, objectMapper, jdbc);
        ObjectNode document = fixture("export/v10.json");
        ((ArrayNode) document.get("recipeCollections").get(0).get("librarySlugs")).add("retired-recipe");

        JsonNode report = target.ok(HttpMethod.POST, "/api/v1/account/import", document);

        assertThat(report.get("recipeCollections").asInt()).isEqualTo(2);
        assertThat(report.get("warnings").get(0).asText())
                .isEqualTo("Library recipe \"retired-recipe\" is not in this server's library:"
                        + " 1 tab kept without it.");
        assertThat(target.ok(HttpMethod.GET, "/api/v1/recipe-collections", null)
                        .get(0)
                        .get("recipeIds"))
                .hasSize(2);
    }

    @Test
    void refusesToImportIntoAnAccountWithData() {
        RestClient api = api();
        String token = accessToken(createUser());
        TestRecipes.create(api, token, "Already here");
        JsonNode exported = exportFrom(api, token);

        JsonNode problem = importInto(api, token, exported, 409);

        assertThat(problem.get("title").asText()).isEqualTo("Account not empty");
        assertThat(get(api, token, "/api/v1/recipes")).hasSize(1);
    }

    @Test
    void anEmptyPlanOrListDoesNotCountAsData() {
        RestClient api = api();
        String token = accessToken(createUser());
        // Viewing a week creates its (empty) plan; generating from it creates an empty list.
        get(api, token, "/api/v1/plans/" + MONDAY);
        send(api, token, "POST", "/api/v1/plans/" + MONDAY + "/shopping-list", null);

        JsonNode report = importInto(api, token, fixture(), 200);

        assertThat(report.get("shoppingLists").asInt()).isEqualTo(1);
        assertThat(get(api, token, "/api/v1/plans/" + MONDAY + "/shopping-list").get("items"))
                .hasSize(2);
    }

    @Test
    void anInvalidItemIsNamedAndNothingIsWritten() {
        RestClient api = api();
        String token = accessToken(createUser());
        ObjectNode document = fixture();
        ((ObjectNode) document.get("recipes").get(1)).put("servings", 0);

        JsonNode problem = importInto(api, token, document, 400);

        assertThat(problem.get("detail").asText()).startsWith("recipes[1]: servings must be between");
        assertThat(get(api, token, "/api/v1/recipes")).isEmpty();
        // The rolled-back attempt left the account empty, so a good import still works.
        importInto(api, token, fixture(), 200);
    }

    @Test
    void anInvalidFuelProfileOrSessionIsNamedAndNothingIsWritten() {
        TestUser user = new TestUser(port, objectMapper, jdbc);
        Map<String, Consumer<ObjectNode>> breaks = new LinkedHashMap<>();
        breaks.put(
                "fuelProfile: weightKg must be between 30 and 250",
                document -> ((ObjectNode) document.get("fuelProfile")).put("weightKg", 10));
        breaks.put(
                "trainingSessions[1]: durationMinutes must be between 1 and 1440",
                document -> session(document, 1).put("durationMinutes", 0));
        breaks.put(
                "The export is malformed at trainingSessions[1].workKj: a value has the wrong type or is not allowed.",
                document -> session(document, 1).put("workKj", new BigDecimal("1e400")));
        breaks.put(
                "trainingSessions[1]: workKj must be between 0 and 51840",
                document -> session(document, 1).put("workKj", new BigDecimal("51840.1")));
        breaks.put(
                "trainingSessions[0]: date must be between 1900-01-01 and 9999-12-31",
                document -> session(document, 0).put("date", "-5000-01-01"));
        String week = "/api/v1/me/training?from=" + MONDAY + "&to=" + MONDAY.plusDays(6);

        breaks.forEach((detail, broken) -> {
            ObjectNode document = fixture("export/v5.json");
            broken.accept(document);

            TestUser.Response refused = user.send(HttpMethod.POST, "/api/v1/account/import", document);

            assertThat(refused.status()).as(detail).isEqualTo(400);
            assertThat(requireNonNull(refused.body()).get("detail").asText()).isEqualTo(detail);
            assertThat(user.ok(HttpMethod.GET, "/api/v1/recipes", null)).isEmpty();
            assertThat(user.ok(HttpMethod.GET, "/api/v1/me/fuel-profile", null).has("weightKg"))
                    .as("no profile saved after: %s", detail)
                    .isFalse();
            assertThat(user.ok(HttpMethod.GET, week, null)).as(detail).isEmpty();
        });
        user.ok(HttpMethod.POST, "/api/v1/account/import", fixture("export/v5.json"));
    }

    private static ObjectNode session(JsonNode document, int index) {
        return (ObjectNode) document.get("trainingSessions").get(index);
    }

    @Test
    void namesNestedFailuresAndMalformedValues() {
        RestClient api = api();
        String token = accessToken(createUser());

        ObjectNode unknownRecipe = fixture();
        ((ObjectNode) unknownRecipe.get("mealPlans").get(0).get("entries").get(0))
                .put("recipeId", "00000000-0000-0000-0000-000000000000");
        assertThat(importInto(api, token, unknownRecipe, 400).get("detail").asText())
                .isEqualTo("mealPlans[0].entries[0]: recipeId 00000000-0000-0000-0000-000000000000"
                        + " is not one of the export's recipes");

        ObjectNode wrongType = fixture();
        ((ObjectNode) wrongType.get("recipes").get(0)).put("servings", "lots");
        assertThat(importInto(api, token, wrongType, 400).get("detail").asText())
                .startsWith("The export is malformed at recipes[0].servings");

        ObjectNode missing = fixture();
        ((ObjectNode) missing.get("mealLogs").get(2)).remove("loggedAt");
        assertThat(importInto(api, token, missing, 400).get("detail").asText())
                .isEqualTo("mealLogs[2]: loggedAt is missing");
    }

    @Test
    void refusesNewerVersionsAndOtherDocuments() {
        RestClient api = api();
        String token = accessToken(createUser());

        ObjectNode newer = fixture().put("version", ExportUpgrader.CURRENT_VERSION + 1);
        assertThat(importInto(api, token, newer, 400).get("detail").asText()).contains("newer Mimos");

        ObjectNode other = objectMapper.createObjectNode().put("hello", "world");
        assertThat(importInto(api, token, other, 400).get("detail").asText()).contains("Not a Mimos export");
    }

    @Test
    void aLibraryRecipeMissingHereSkipsItsPlannedMealsAndUnlinksItsLogs() {
        RestClient api = api();
        String token = accessToken(createUser());
        ObjectNode document = fixture();
        ((ObjectNode) document.get("mealPlans").get(0).get("entries").get(1)).put("librarySlug", "retired-recipe");
        ((ObjectNode) document.get("mealLogs").get(1)).put("librarySlug", "retired-recipe");

        JsonNode report = importInto(api, token, document, 200);

        assertThat(report.get("plannedMeals").asInt()).isEqualTo(1);
        assertThat(report.get("mealLogs").asInt()).isEqualTo(3);
        assertThat(report.get("warnings").get(0).asText())
                .isEqualTo("Library recipe \"retired-recipe\" is not in this server's library:"
                        + " 1 planned meal skipped, 1 logged meal kept without the recipe link.");
        JsonNode logs = get(api, token, "/api/v1/logs?from=" + MONDAY.plusDays(1) + "&to=" + MONDAY.plusDays(1));
        JsonNode breakfast = logs.get(0);
        assertThat(breakfast.get("description").asText()).isEqualTo("Shakshuka");
        assertThat(breakfast.has("recipeId")).isFalse();
        assertThat(breakfast.get("nutrition").get("calories").asDouble()).isEqualTo(310);
    }

    /** The document minus what legitimately differs between accounts: export time and recipe ids. */
    private JsonNode comparable(JsonNode exported) {
        ObjectNode copy = (ObjectNode) exported.deepCopy();
        copy.remove("exportedAt");
        Map<String, String> ids = new HashMap<>();
        ArrayNode recipes = (ArrayNode) copy.get("recipes");
        for (int i = 0; i < recipes.size(); i++) {
            ObjectNode recipe = (ObjectNode) recipes.get(i);
            ids.put(recipe.get("id").asText(), "recipe-" + i);
            recipe.put("id", "recipe-" + i);
        }
        copy.get("mealPlans").forEach(plan -> plan.get("entries").forEach(entry -> relink(entry, ids)));
        copy.get("mealLogs").forEach(log -> relink(log, ids));
        copy.get("recipeCollections").forEach(tab -> {
            List<String> picks = new ArrayList<>();
            tab.get("recipeIds").forEach(id -> picks.add(ids.get(id.asText())));
            picks.sort(String::compareTo);
            ArrayNode relinked = ((ObjectNode) tab).putArray("recipeIds");
            picks.forEach(relinked::add);
        });
        return copy;
    }

    private static void relink(JsonNode node, Map<String, String> ids) {
        if (node.has("recipeId")) {
            ((ObjectNode) node).put("recipeId", ids.get(node.get("recipeId").asText()));
        }
    }

    private ObjectNode fixture() {
        return fixture("export/v1.json");
    }

    private ObjectNode fixture(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return (ObjectNode) objectMapper.readTree(in);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private JsonNode exportFrom(RestClient api, String token) {
        return api.get()
                .uri("/api/v1/account/export")
                .headers(headers -> headers.setBearerAuth(token))
                .exchange((request, response) -> {
                    assertThat(response.getStatusCode().value()).isEqualTo(200);
                    assertThat(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                            .matches("attachment; filename=\"mimos-export-\\d{4}-\\d{2}-\\d{2}\\.json\"");
                    return requireNonNull(response.bodyTo(JsonNode.class), "export returned no body");
                });
    }

    private static JsonNode importInto(RestClient api, String token, JsonNode document, int expectedStatus) {
        return api.post()
                .uri("/api/v1/account/import")
                .headers(headers -> headers.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(document)
                .exchange((request, response) -> {
                    JsonNode body = requireNonNull(response.bodyTo(JsonNode.class), "import returned no body");
                    assertThat(response.getStatusCode().value())
                            .as("import response %s", body)
                            .isEqualTo(expectedStatus);
                    return body;
                });
    }

    /** A plan entry or a meal log of a recipe, which take the same fields. */
    private static Map<String, Object> meal(LocalDate date, String mealType, UUID recipeId, double servings) {
        return Map.of("date", date.toString(), "mealType", mealType, "recipeId", recipeId, "servings", servings);
    }

    /** Each planned or logged meal as "date mealType servings". */
    private static List<String> meals(JsonNode meals) {
        List<String> described = new ArrayList<>();
        meals.forEach(meal -> described.add(meal.get("date").asText() + " "
                + meal.get("mealType").asText() + " "
                + meal.get("servings").asDouble()));
        return described;
    }

    private static List<String> titles(JsonNode recipes) {
        List<String> titles = new ArrayList<>();
        recipes.forEach(recipe -> titles.add(recipe.get("title").asText()));
        return titles;
    }

    private static List<String> dinerIds(JsonNode entry) {
        List<String> ids = new ArrayList<>();
        entry.get("diners").forEach(diner -> ids.add(diner.get("id").asText()));
        return ids;
    }

    private void plan(RestClient api, String token, LocalDate date, String mealType, String recipeId, double servings) {
        send(
                api,
                token,
                "POST",
                "/api/v1/plans/" + MONDAY + "/entries",
                objectMapper
                        .createObjectNode()
                        .put("date", date.toString())
                        .put("mealType", mealType)
                        .put("recipeId", recipeId)
                        .put("servings", servings));
    }

    private void log(RestClient api, String token, ObjectNode input, String mealType, int dayOfWeek) {
        send(
                api,
                token,
                "POST",
                "/api/v1/logs",
                input.put("date", MONDAY.plusDays(dayOfWeek).toString()).put("mealType", mealType));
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

    private static JsonNode send(RestClient api, String token, String method, String uri, @Nullable JsonNode body) {
        RestClient.RequestBodySpec request =
                api.method(HttpMethod.valueOf(method)).uri(uri).headers(headers -> headers.setBearerAuth(token));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        return requireNonNull(request.retrieve().body(JsonNode.class), method + " " + uri + " returned no body");
    }
}
