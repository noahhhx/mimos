package io.github.noahhhx.mimos.api.recipes;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.noahhhx.mimos.api.support.ApiIntegrationTestSupport;
import io.github.noahhhx.mimos.api.support.TestPictures;
import io.github.noahhhx.mimos.api.support.TestUser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Recipe sharing by link (ADR-0037): one share per recipe, read by anyone
 * with the token together with the sub-recipes it reaches, ended by
 * revoking, and imported as a copy into another household.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RecipeSharingEndpointTests extends ApiIntegrationTestSupport {

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper objectMapper;

    @Test
    void sharingTwiceReturnsTheSameLinkAndAnUnsharedRecipeHasNone() {
        TestUser cook = user();
        UUID recipe = cook.recipe("Shared once");
        assertThat(cook.status(HttpMethod.GET, shareUri(recipe), null)).isEqualTo(404);

        JsonNode first = cook.ok(HttpMethod.PUT, shareUri(recipe), null);
        JsonNode second = cook.ok(HttpMethod.PUT, shareUri(recipe), null);

        assertThat(first.get("token").asText()).hasSize(43).matches("[A-Za-z0-9_-]+");
        assertThat(second).isEqualTo(first);
        assertThat(cook.ok(HttpMethod.GET, shareUri(recipe), null)).isEqualTo(first);
        assertThat(cook.status(HttpMethod.DELETE, shareUri(recipe), null)).isEqualTo(204);
        assertThat(cook.status(HttpMethod.DELETE, shareUri(recipe), null)).isEqualTo(204);
        assertThat(cook.status(HttpMethod.GET, shareUri(recipe), null)).isEqualTo(404);
        String renewed =
                cook.ok(HttpMethod.PUT, shareUri(recipe), null).get("token").asText();
        assertThat(renewed).isNotEqualTo(first.get("token").asText());
    }

    @Test
    void anyoneWithTheLinkReadsTheRecipeWithoutItsRating() {
        TestUser cook = user();
        UUID recipe = cook.recipe("Open stew");
        cook.ok(HttpMethod.PUT, "/api/v1/recipes/" + recipe + "/rating", Map.of("stars", 4));
        String token = share(cook, recipe);

        Reply read = anonymous(sharedUri(token));

        assertThat(read.status()).isEqualTo(200);
        JsonNode shared = read.body();
        assertThat(shared.get("recipe").get("id").asText()).isEqualTo(recipe.toString());
        assertThat(shared.get("recipe").get("title").asText()).isEqualTo("Open stew");
        assertThat(shared.get("recipe").has("rating")).isFalse();
        assertThat(shared.get("recipe").has("createdBy")).isFalse();
        assertThat(shared.get("subRecipes")).isEmpty();
        assertThat(cook.ok(HttpMethod.GET, "/api/v1/recipes/" + recipe, null)
                        .get("rating")
                        .asInt())
                .isEqualTo(4);

        cook.ok(HttpMethod.PUT, "/api/v1/recipes/" + recipe, renamed(cook, recipe, "Open stew, edited"));
        assertThat(anonymous(sharedUri(token)).body().get("recipe").get("title").asText())
                .isEqualTo("Open stew, edited");
    }

    @Test
    void anUnknownTokenOrNoTokenIsNotFound() {
        assertThat(anonymous(sharedUri("not-a-token")).status()).isEqualTo(404);
        assertThat(anonymous("/api/v1/public/shared-recipes/").status()).isEqualTo(404);
        assertThat(anonymous(sharedUri("not-a-token") + "/recipes/" + UUID.randomUUID() + "/pictures/"
                                + UUID.randomUUID())
                        .status())
                .isEqualTo(404);
    }

    @Test
    void theLinkReachesTheHouseholdsSubRecipesAndNothingElse() {
        TestUser cook = user();
        UUID deep = cook.recipe("Deep stock");
        UUID sub = create(cook, "Sub sauce", line("stock", deep));
        cook.recipe("Unrelated");
        UUID root = create(cook, "Whole dish", line("sauce", sub), line("other", sub));
        String token = share(cook, root);

        JsonNode shared = anonymous(sharedUri(token)).body();

        assertThat(titles(shared.get("subRecipes"))).containsExactlyInAnyOrder("Sub sauce", "Deep stock");
    }

    @Test
    void subRecipesShowNeitherTheRatingNorTheCreator() {
        TestUser cook = user();
        UUID sub = cook.recipe("Rated sub");
        cook.ok(HttpMethod.PUT, "/api/v1/recipes/" + sub + "/rating", Map.of("stars", 3));
        UUID root = create(cook, "Plain root", line("sub", sub));
        String token = share(cook, root);

        JsonNode shared = anonymous(sharedUri(token)).body();

        JsonNode subRecipe = shared.get("subRecipes").get(0);
        assertThat(subRecipe.get("title").asText()).isEqualTo("Rated sub");
        assertThat(subRecipe.has("rating")).isFalse();
        assertThat(subRecipe.has("createdBy")).isFalse();
    }

    @Test
    void droppingASubRecipeFromTheRootEndsItsReadAndItsPicture() {
        TestUser cook = user();
        UUID sub = cook.recipe("Dropped sub");
        UUID picture = TestPictures.add(cook.api, cook.token, sub, TestPictures.PNG);
        UUID root = create(cook, "Shrinking root", line("sub", sub));
        String token = share(cook, root);
        assertThat(titles(anonymous(sharedUri(token)).body().get("subRecipes"))).containsExactly("Dropped sub");
        assertThat(anonymous(pictureUri(token, sub, picture)).status()).isEqualTo(200);

        ObjectNode edited = renamed(cook, root, "Shrinking root");
        edited.set("ingredients", objectMapper.createArrayNode().add(catalogLine("flour", "all-purpose-flour")));
        cook.ok(HttpMethod.PUT, "/api/v1/recipes/" + root, edited);

        assertThat(anonymous(sharedUri(token)).body().get("subRecipes")).isEmpty();
        assertThat(anonymous(pictureUri(token, sub, picture)).status()).isEqualTo(404);
    }

    @Test
    void aCycleThatSlippedPastSavingStillAnswers() {
        TestUser cook = user();
        UUID first = cook.recipe("Chicken");
        UUID second = create(cook, "Egg", line("chicken", first));
        link(first, 0, second);
        String token = share(cook, first);

        JsonNode shared = anonymous(sharedUri(token)).body();

        assertThat(titles(shared.get("subRecipes"))).containsExactly("Egg");
    }

    @Test
    void stoppingTheShareEndsTheLinkAtOnce() {
        TestUser cook = user();
        UUID recipe = cook.recipe("Short link");
        UUID picture = TestPictures.add(cook.api, cook.token, recipe, TestPictures.PNG);
        String token = share(cook, recipe);
        assertThat(anonymous(pictureUri(token, recipe, picture)).status()).isEqualTo(200);

        assertThat(cook.status(HttpMethod.DELETE, shareUri(recipe), null)).isEqualTo(204);

        assertThat(anonymous(sharedUri(token)).status()).isEqualTo(404);
        assertThat(anonymous(pictureUri(token, recipe, picture)).status()).isEqualTo(404);
    }

    @Test
    void deletingTheRecipeEndsItsLink() {
        TestUser cook = user();
        UUID recipe = cook.recipe("Gone soon");
        String token = share(cook, recipe);

        assertThat(cook.status(HttpMethod.DELETE, "/api/v1/recipes/" + recipe, null))
                .isEqualTo(204);

        assertThat(anonymous(sharedUri(token)).status()).isEqualTo(404);
    }

    @Test
    void libraryRecipesCannotBeSharedAndAnotherHouseholdsRecipeIsNotFound() {
        TestUser cook = user();
        TestUser stranger = user();
        UUID library = libraryRecipe(cook);
        UUID recipe = cook.recipe("Mine");
        String token = share(cook, recipe);

        for (HttpMethod method : List.of(HttpMethod.PUT, HttpMethod.GET, HttpMethod.DELETE)) {
            assertThat(cook.status(method, shareUri(library), null))
                    .as("library %s", method)
                    .isEqualTo(403);
            assertThat(stranger.status(method, shareUri(recipe), null))
                    .as("stranger %s", method)
                    .isEqualTo(404);
        }
        assertThat(anonymous(sharedUri(token)).status()).isEqualTo(200);
    }

    @Test
    void aMemberOfTheHouseholdCanShareAndStopSharing() {
        TestUser host = user();
        TestUser partner = user();
        partner.join(host);
        UUID recipe = host.recipe("Family dish");

        String token = share(partner, recipe);

        assertThat(host.ok(HttpMethod.GET, shareUri(recipe), null).get("token").asText())
                .isEqualTo(token);
        assertThat(host.status(HttpMethod.DELETE, shareUri(recipe), null)).isEqualTo(204);
        assertThat(anonymous(sharedUri(token)).status()).isEqualTo(404);
    }

    @Test
    void picturesAreServedOnlyForRecipesInTheShare() {
        TestUser cook = user();
        TestUser stranger = user();
        UUID sub = cook.recipe("Pictured sub");
        UUID root = create(cook, "Pictured root", line("sub", sub));
        UUID outside = cook.recipe("Outside the share");
        UUID foreign = stranger.recipe("Foreign");
        UUID rootPicture = TestPictures.add(cook.api, cook.token, root, TestPictures.PNG);
        UUID subPicture = TestPictures.add(cook.api, cook.token, sub, TestPictures.PNG);
        UUID outsidePicture = TestPictures.add(cook.api, cook.token, outside, TestPictures.PNG);
        UUID foreignPicture = TestPictures.add(stranger.api, stranger.token, foreign, TestPictures.PNG);
        String token = share(cook, root);

        Reply served = anonymous(pictureUri(token, root, rootPicture));
        assertThat(served.status()).isEqualTo(200);
        assertThat(served.contentType()).isEqualTo("image/png");
        assertThat(served.cacheControl()).contains("no-cache");
        assertThat(anonymous(pictureUri(token, sub, subPicture)).status()).isEqualTo(200);
        assertThat(anonymous(pictureUri(token, outside, outsidePicture)).status())
                .isEqualTo(404);
        assertThat(anonymous(pictureUri(token, foreign, foreignPicture)).status())
                .isEqualTo(404);
        assertThat(anonymous(pictureUri(token, root, subPicture)).status()).isEqualTo(404);
    }

    @Test
    void importingCopiesTheTreeIntoAnotherHouseholdWithoutTheRating() {
        TestUser cook = user();
        TestUser guest = user();
        String spice = cook.ok(
                        HttpMethod.POST,
                        "/api/v1/ingredients",
                        Map.of(
                                "name",
                                "Sharer Spice",
                                "basis",
                                "PER_100_G",
                                "nutrition",
                                Map.of("calories", 300, "proteinG", 10, "carbsG", 50, "fatG", 5)))
                .get("slug")
                .asText();
        UUID sub = create(cook, "Spice mix", catalogLine("spice", spice));
        UUID root = create(cook, "Spiced dish", line("mix", sub), catalogLine("flour", "all-purpose-flour"));
        UUID rootPicture = TestPictures.add(cook.api, cook.token, root, TestPictures.PNG);
        TestPictures.add(cook.api, cook.token, sub, TestPictures.PNG);
        cook.ok(HttpMethod.PUT, "/api/v1/recipes/" + root + "/rating", Map.of("stars", 5));
        String token = share(cook, root);

        JsonNode copy = guest.ok(HttpMethod.POST, "/api/v1/shared-recipes/" + token + "/import", null);

        UUID copyId = UUID.fromString(copy.get("id").asText());
        assertThat(copyId).isNotEqualTo(root);
        assertThat(copy.get("title").asText()).isEqualTo("Spiced dish");
        assertThat(copy.has("rating")).isFalse();
        assertThat(copy.get("pictures")).hasSize(1);
        assertThat(copy.get("pictures").get(0).get("id").asText()).isNotEqualTo(rootPicture.toString());
        JsonNode lines = copy.get("ingredients");
        assertThat(lines.get(1).get("catalogSlug").asText()).isEqualTo("all-purpose-flour");
        UUID copiedSub = UUID.fromString(lines.get(0).get("recipeId").asText());
        assertThat(copiedSub).isNotEqualTo(sub);

        JsonNode mine = guest.ok(HttpMethod.GET, "/api/v1/recipes", null);
        assertThat(titles(mine)).containsExactlyInAnyOrder("Spiced dish", "Spice mix");
        JsonNode subCopy = guest.ok(HttpMethod.GET, "/api/v1/recipes/" + copiedSub, null);
        assertThat(subCopy.has("rating")).isFalse();
        assertThat(subCopy.get("pictures")).hasSize(1);
        String copiedSpice =
                subCopy.get("ingredients").get(0).get("catalogSlug").asText();
        JsonNode catalog = guest.ok(HttpMethod.GET, "/api/v1/ingredients?q=sharer", null);
        assertThat(catalog).hasSize(1);
        assertThat(catalog.get(0).get("slug").asText()).isEqualTo(copiedSpice);
        assertThat(catalog.get(0).get("isShared").asBoolean()).isFalse();
        assertThat(cook.ok(HttpMethod.GET, "/api/v1/recipes/" + root, null)
                        .get("rating")
                        .asInt())
                .isEqualTo(5);

        guest.ok(HttpMethod.POST, "/api/v1/shared-recipes/" + token + "/import", null);
        assertThat(guest.ok(HttpMethod.GET, "/api/v1/recipes", null)).hasSize(4);
    }

    @Test
    void importingNeedsASignedInUserAndALiveToken() {
        TestUser cook = user();
        TestUser guest = user();
        UUID recipe = cook.recipe("Import me");
        String token = share(cook, recipe);

        assertThat(anonymousPost("/api/v1/shared-recipes/" + token + "/import").status())
                .isEqualTo(401);
        assertThat(cook.status(HttpMethod.DELETE, shareUri(recipe), null)).isEqualTo(204);
        assertThat(guest.status(HttpMethod.POST, "/api/v1/shared-recipes/" + token + "/import", null))
                .isEqualTo(404);
        assertThat(guest.ok(HttpMethod.GET, "/api/v1/recipes", null)).isEmpty();
    }

    @Test
    void importingYourOwnHouseholdsRecipeMakesADuplicate() {
        TestUser cook = user();
        UUID sub = cook.recipe("Own sub");
        UUID root = create(cook, "Own root", line("sub", sub));
        String token = share(cook, root);

        JsonNode copy = cook.ok(HttpMethod.POST, "/api/v1/shared-recipes/" + token + "/import", null);

        assertThat(copy.get("id").asText()).isNotEqualTo(root.toString());
        assertThat(titles(cook.ok(HttpMethod.GET, "/api/v1/recipes", null)))
                .containsExactlyInAnyOrder("Own root", "Own root", "Own sub", "Own sub");
    }

    @Test
    void aLinkIntoAnotherHouseholdIsNeitherReadNorCopied() {
        TestUser cook = user();
        TestUser guest = user();
        UUID foreign = user().recipe("Stranger's secret");
        UUID root = create(cook, "Links a stranger", line("foreign", cook.recipe("Placeholder")));
        link(root, 0, foreign);
        String token = share(cook, root);

        assertThat(anonymous(sharedUri(token)).body().get("subRecipes")).isEmpty();
        JsonNode copy = guest.ok(HttpMethod.POST, "/api/v1/shared-recipes/" + token + "/import", null);

        assertThat(copy.get("ingredients").get(0).has("recipeId")).isFalse();
        assertThat(copy.get("ingredients").get(0).get("name").asText()).isEqualTo("foreign");
        assertThat(titles(guest.ok(HttpMethod.GET, "/api/v1/recipes", null))).containsExactly("Links a stranger");
    }

    private TestUser user() {
        return new TestUser(port, objectMapper, jdbc);
    }

    private static String shareUri(UUID recipe) {
        return "/api/v1/recipes/" + recipe + "/share";
    }

    private static String sharedUri(String token) {
        return "/api/v1/public/shared-recipes/" + token;
    }

    private static String pictureUri(String token, UUID recipe, UUID picture) {
        return sharedUri(token) + "/recipes/" + recipe + "/pictures/" + picture;
    }

    private static String share(TestUser user, UUID recipe) {
        return user.ok(HttpMethod.PUT, shareUri(recipe), null).get("token").asText();
    }

    private UUID libraryRecipe(TestUser user) {
        return UUID.fromString(user.ok(HttpMethod.GET, "/api/v1/recipes/library", null)
                .get(0)
                .get("id")
                .asText());
    }

    /** Points a saved line at a recipe the API would refuse to link, as a household merge or a race can leave it. */
    private void link(UUID recipe, int position, UUID target) {
        jdbc.update(
                "update recipe_ingredient set catalog_slug = null, linked_recipe_id = ?, unit = 'servings',"
                        + " quantity = 1 where recipe_id = ? and position = ?",
                target,
                recipe,
                position);
    }

    private static List<String> titles(JsonNode recipes) {
        List<String> titles = new ArrayList<>();
        recipes.forEach(recipe -> titles.add(recipe.get("title").asText()));
        return titles;
    }

    private ObjectNode renamed(TestUser user, UUID recipe, String title) {
        ObjectNode input = (ObjectNode)
                user.ok(HttpMethod.GET, "/api/v1/recipes/" + recipe, null).deepCopy();
        input.put("title", title);
        return input;
    }

    private UUID create(TestUser user, String title, ObjectNode... lines) {
        ObjectNode input = objectMapper.createObjectNode();
        input.put("title", title);
        input.put("description", "A recipe for the sharing tests.");
        input.put("servings", 2);
        input.set("tags", objectMapper.createArrayNode().add("shared"));
        input.set("nutrition", objectMapper.createObjectNode().put("calories", 100));
        input.put("nutritionSource", "MANUAL");
        ArrayNode array = objectMapper.createArrayNode();
        for (ObjectNode line : lines) {
            array.add(line);
        }
        input.set("ingredients", array);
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

    private ObjectNode catalogLine(String name, String slug) {
        return objectMapper
                .createObjectNode()
                .put("quantity", 100)
                .put("unit", "g")
                .put("name", name)
                .put("catalogSlug", slug);
    }

    private Reply anonymous(String uri) {
        return send(HttpMethod.GET, uri);
    }

    private Reply anonymousPost(String uri) {
        return send(HttpMethod.POST, uri);
    }

    private Reply send(HttpMethod method, String uri) {
        return RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .build()
                .method(method)
                .uri(uri)
                .exchange((request, response) -> {
                    byte[] bytes = response.getBody().readAllBytes();
                    boolean json = response.getHeaders().getContentType() != null
                            && response.getHeaders()
                                    .getContentType()
                                    .getSubtype()
                                    .contains("json");
                    return new Reply(
                            response.getStatusCode().value(),
                            response.getHeaders().getContentType() == null
                                    ? null
                                    : response.getHeaders().getContentType().toString(),
                            response.getHeaders().getCacheControl(),
                            json && bytes.length > 0 ? objectMapper.readTree(bytes) : null);
                });
    }

    private record Reply(
            int status,
            @Nullable String contentType,
            @Nullable String cacheControl,
            @Nullable JsonNode rawBody) {

        JsonNode body() {
            return java.util.Objects.requireNonNull(rawBody);
        }
    }
}
