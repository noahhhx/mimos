package io.github.noahhhx.mimos.api.recipes;

import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.noahhhx.mimos.api.support.ApiIntegrationTestSupport;
import io.github.noahhhx.mimos.api.support.TestPictures;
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
import tools.jackson.databind.node.ObjectNode;

/**
 * Duplicating a recipe: a numbered, ordinary personal copy of a recipe the
 * household can see, with the pictures and links, and without the rating.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RecipeDuplicateEndpointTests extends ApiIntegrationTestSupport {

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper objectMapper;

    @Test
    void copiesTheRecipeWithItsPicturesAndLinksButNotItsRating() {
        TestUser cook = user();
        UUID sub = cook.recipe("Spice mix");
        UUID original = create(cook, "Bread", line("mix", sub));
        TestPictures.add(cook.api, cook.token, original, TestPictures.PNG);
        byte[] jpeg = TestPictures.jpeg();
        TestPictures.add(cook.api, cook.token, original, jpeg);
        cook.ok(HttpMethod.PUT, "/api/v1/recipes/" + original + "/rating", Map.of("stars", 5));
        cook.ok(HttpMethod.PUT, "/api/v1/recipes/" + original + "/share", null);

        JsonNode source = cook.ok(HttpMethod.GET, "/api/v1/recipes/" + original, null);
        JsonNode copy = duplicate(cook, original);

        assertThat(copy.get("id").asText()).isNotEqualTo(original.toString());
        assertThat(copy.get("title").asText()).isEqualTo("Bread (1)");
        assertThat(copy.has("rating")).isFalse();
        assertThat(copy.has("slug")).isFalse();
        assertThat(copy.get("createdBy").get("id").asText()).isEqualTo(cook.profileId.toString());
        for (String field :
                List.of("description", "servings", "tags", "nutrition", "nutritionSource", "ingredients", "steps")) {
            assertThat(copy.get(field)).as(field).isEqualTo(source.get(field));
        }
        assertThat(copy.get("ingredients").get(0).get("recipeId").asText()).isEqualTo(sub.toString());
        assertThat(copy.get("pictures")).hasSize(2);
        assertThat(copy.get("pictures").get(0).get("id"))
                .isNotEqualTo(source.get("pictures").get(0).get("id"));
        assertThat(copy.get("pictures").get(1).get("id"))
                .isNotEqualTo(source.get("pictures").get(1).get("id"));
        assertThat(imageBytes(cook, copy, 0)).isEqualTo(TestPictures.PNG);
        assertThat(imageBytes(cook, copy, 1)).isEqualTo(jpeg);
        assertThat(cook.status(
                        HttpMethod.GET, "/api/v1/recipes/" + copy.get("id").asText() + "/share", null))
                .isEqualTo(404);
        assertThat(cook.ok(HttpMethod.GET, "/api/v1/recipes/" + original, null)
                        .get("rating")
                        .asInt())
                .isEqualTo(5);
    }

    @Test
    void numbersEachCopyAndACopyOfACopyTakesTheNextNumber() {
        TestUser cook = user();
        UUID original = cook.recipe("Bread");

        JsonNode first = duplicate(cook, original);
        JsonNode second = duplicate(cook, original);
        JsonNode ofCopy = duplicate(cook, UUID.fromString(first.get("id").asText()));

        assertThat(first.get("title").asText()).isEqualTo("Bread (1)");
        assertThat(second.get("title").asText()).isEqualTo("Bread (2)");
        assertThat(ofCopy.get("title").asText()).isEqualTo("Bread (3)");
        assertThat(titles(cook.ok(HttpMethod.GET, "/api/v1/recipes", null)))
                .containsExactlyInAnyOrder("Bread", "Bread (1)", "Bread (2)", "Bread (3)");
    }

    @Test
    void theCopyIsAnOrdinaryRecipeThatEditsLeaveTheOriginalAlone() {
        TestUser cook = user();
        UUID original = cook.recipe("Pancakes");
        JsonNode copy = duplicate(cook, original);
        UUID copyId = UUID.fromString(copy.get("id").asText());

        ObjectNode edited = (ObjectNode) copy.deepCopy();
        edited.put("title", "Blueberry pancakes");
        edited.put("servings", 6);
        assertThat(cook.ok(HttpMethod.PUT, "/api/v1/recipes/" + copyId, edited)
                        .get("title")
                        .asText())
                .isEqualTo("Blueberry pancakes");

        JsonNode untouched = cook.ok(HttpMethod.GET, "/api/v1/recipes/" + original, null);
        assertThat(untouched.get("title").asText()).isEqualTo("Pancakes");
        assertThat(untouched.get("servings").asInt()).isEqualTo(2);
        assertThat(cook.status(HttpMethod.DELETE, "/api/v1/recipes/" + copyId, null))
                .isEqualTo(204);
        assertThat(cook.status(HttpMethod.GET, "/api/v1/recipes/" + original, null))
                .isEqualTo(200);
    }

    @Test
    void aLibraryRecipeBecomesAPersonalCopy() {
        TestUser cook = user();
        JsonNode library =
                cook.ok(HttpMethod.GET, "/api/v1/recipes/library", null).get(0);

        JsonNode copy = duplicate(cook, UUID.fromString(library.get("id").asText()));

        assertThat(copy.get("title").asText()).isEqualTo(library.get("title").asText() + " (1)");
        assertThat(copy.has("slug")).isFalse();
        assertThat(titles(cook.ok(HttpMethod.GET, "/api/v1/recipes", null)))
                .containsExactly(copy.get("title").asText());
        ObjectNode edited = (ObjectNode) copy.deepCopy();
        edited.put("title", "My version");
        assertThat(cook.status(
                        HttpMethod.PUT, "/api/v1/recipes/" + copy.get("id").asText(), edited))
                .isEqualTo(200);
    }

    @Test
    void anotherHouseholdsOrAnUnknownRecipeIsNotFound() {
        TestUser cook = user();
        TestUser stranger = user();
        UUID recipe = cook.recipe("Private");

        assertThat(stranger.status(HttpMethod.POST, duplicateUri(recipe), null)).isEqualTo(404);
        assertThat(cook.status(HttpMethod.POST, duplicateUri(UUID.randomUUID()), null))
                .isEqualTo(404);
        assertThat(stranger.ok(HttpMethod.GET, "/api/v1/recipes", null)).isEmpty();
    }

    @Test
    void needsASignedInUser() {
        int status = user().api
                .post()
                .uri(duplicateUri(UUID.randomUUID()))
                .exchange((request, response) -> response.getStatusCode().value());

        assertThat(status).isEqualTo(401);
    }

    private TestUser user() {
        return new TestUser(port, objectMapper, jdbc);
    }

    private static String duplicateUri(UUID recipe) {
        return "/api/v1/recipes/" + recipe + "/duplicate";
    }

    private JsonNode duplicate(TestUser user, UUID recipe) {
        return user.ok(HttpMethod.POST, duplicateUri(recipe), null);
    }

    private static byte[] imageBytes(TestUser user, JsonNode recipe, int position) {
        String uri = "/api/v1/recipes/" + recipe.get("id").asText() + "/pictures/"
                + recipe.get("pictures").get(position).get("id").asText();
        return requireNonNull(user.api
                .get()
                .uri(uri)
                .headers(headers -> headers.setBearerAuth(user.token))
                .retrieve()
                .body(byte[].class));
    }

    private static List<String> titles(JsonNode recipes) {
        List<String> titles = new ArrayList<>();
        recipes.forEach(recipe -> titles.add(recipe.get("title").asText()));
        return titles;
    }

    private UUID create(TestUser user, String title, ObjectNode line) {
        ObjectNode input = objectMapper.createObjectNode();
        input.put("title", title);
        input.put("description", "A recipe to duplicate.");
        input.put("servings", 2);
        input.put("prepMinutes", 5);
        input.set("tags", objectMapper.createArrayNode().add("bread"));
        input.set("nutrition", objectMapper.createObjectNode().put("calories", 100));
        input.put("nutritionSource", "MANUAL");
        input.set("ingredients", objectMapper.createArrayNode().add(line));
        input.set(
                "steps",
                objectMapper
                        .createArrayNode()
                        .add(objectMapper.createObjectNode().put("instruction", "Make it.")));
        return UUID.fromString(
                user.ok(HttpMethod.POST, "/api/v1/recipes", input).get("id").asText());
    }

    private ObjectNode line(String name, UUID recipe) {
        return objectMapper
                .createObjectNode()
                .put("quantity", 1)
                .put("unit", "servings")
                .put("name", name)
                .put("recipeId", recipe.toString());
    }
}
