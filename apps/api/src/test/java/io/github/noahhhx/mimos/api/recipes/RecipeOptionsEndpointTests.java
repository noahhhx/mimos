package io.github.noahhhx.mimos.api.recipes;

import static io.github.noahhhx.mimos.api.support.TestOptions.cheese;
import static io.github.noahhhx.mimos.api.support.TestOptions.egg;
import static io.github.noahhhx.mimos.api.support.TestOptions.group;
import static io.github.noahhhx.mimos.api.support.TestOptions.line;
import static io.github.noahhhx.mimos.api.support.TestOptions.option;
import static io.github.noahhhx.mimos.api.support.TestOptions.pizza;
import static io.github.noahhhx.mimos.api.support.TestOptions.recipeLine;
import static io.github.noahhhx.mimos.api.support.TestOptions.richCrust;
import static io.github.noahhhx.mimos.api.support.TestOptions.step;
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
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Recipes with options (ADR-0045): groups of options kept with a recipe,
 * their ids stable across saves, their nutrition calculated even for a typed
 * recipe, and every rule on what can be saved.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RecipeOptionsEndpointTests extends ApiIntegrationTestSupport {

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void aRecipeKeepsItsOptionsInOrderWithNutritionCalculatedFromTheirLines() {
        TestUser cook = user();

        JsonNode created = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza(
                        "Typed pizza",
                        "MANUAL",
                        List.of(
                                group("PICK_ANY", "Toppings", cheese(null), egg(null)),
                                group("PICK_ONE", "Crust", richCrust(null)))));

        // The recipe's own nutrition is as typed; its options' is calculated from their lines.
        assertThat(created.get("nutrition").get("calories").asInt()).isEqualTo(500);
        JsonNode groups = created.get("optionGroups");
        assertThat(groups).hasSize(2);
        assertThat(groups.get(0).get("kind").asText()).isEqualTo("PICK_ANY");
        assertThat(groups.get(0).get("name").asText()).isEqualTo("Toppings");
        JsonNode mozzarella = groups.get(0).get("options").get(0);
        assertThat(mozzarella.get("name").asText()).isEqualTo("Cheese");
        assertThat(mozzarella.get("id").asText()).isNotEmpty();
        assertThat(mozzarella.get("ingredients").get(0).get("catalogSlug").asText())
                .isEqualTo("mozzarella");
        assertThat(mozzarella.get("steps").get(0).get("afterStep").asInt()).isEqualTo(1);
        assertThat(mozzarella.get("steps").get(0).get("instruction").asText()).isEqualTo("Scatter the cheese.");
        assertThat(mozzarella.get("ingredientNutrition").get(0).get("calories").asInt())
                .isEqualTo(300);
        assertNutrition(mozzarella.get("nutrition"), 150, 11.1, 1.1, 11.2);
        assertNutrition(groups.get(0).get("options").get(1).get("nutrition"), 72, 6.3, 0.4, 4.8);
        assertThat(groups.get(1).get("options").get(0).get("name").asText()).isEqualTo("Rich crust");
        assertNutrition(groups.get(1).get("options").get(0).get("nutrition"), 81, 0, 0, 9.2);
        // What the recipe lists is the recipe as written.
        assertThat(created.get("ingredients")).hasSize(1);
        assertThat(created.get("steps")).hasSize(2);

        JsonNode read =
                cook.ok(HttpMethod.GET, "/api/v1/recipes/" + created.get("id").asText(), null);
        assertThat(read.get("optionGroups")).isEqualTo(groups);
    }

    @Test
    void aRecipeSaysWhetherItHasOptionsWhereverItIsListed() {
        TestUser cook = user();
        JsonNode with = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Pizza with", "INGREDIENTS", List.of(group("PICK_ANY", "Toppings", cheese(null)))));
        JsonNode without = cook.ok(HttpMethod.POST, "/api/v1/recipes", pizza("Pizza without", "INGREDIENTS", null));

        JsonNode listed = cook.ok(HttpMethod.GET, "/api/v1/recipes", null);

        assertThat(byTitle(listed, "Pizza with").get("hasOptions").asBoolean()).isTrue();
        assertThat(byTitle(listed, "Pizza without").get("hasOptions").asBoolean())
                .isFalse();
        assertThat(without.get("optionGroups")).isEmpty();
        assertThat(with.get("id").asText()).isNotEqualTo(without.get("id").asText());
    }

    @Test
    void replacingKeepsTheIdsOfTheOptionsSentBackAndMovesThemBetweenGroups() {
        TestUser cook = user();
        JsonNode created = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza(
                        "Moving pizza",
                        "INGREDIENTS",
                        List.of(
                                group("PICK_ANY", "Toppings", cheese(null), egg(null)),
                                group("PICK_ONE", "Crust", richCrust(null)))));
        UUID cheeseId = optionId(created, 0, 0);
        UUID eggId = optionId(created, 0, 1);
        UUID crustId = optionId(created, 1, 0);

        JsonNode replaced = cook.ok(
                HttpMethod.PUT,
                "/api/v1/recipes/" + created.get("id").asText(),
                pizza(
                        "Moving pizza",
                        "INGREDIENTS",
                        List.of(
                                group("PICK_ONE", "Crust", richCrust(crustId), egg(eggId)),
                                group("PICK_ANY", "Extras", cheese(cheeseId)))));

        assertThat(optionId(replaced, 0, 0)).isEqualTo(crustId);
        assertThat(optionId(replaced, 0, 1)).isEqualTo(eggId);
        assertThat(optionId(replaced, 1, 0)).isEqualTo(cheeseId);
        assertThat(replaced.get("optionGroups").get(1).get("name").asText()).isEqualTo("Extras");
        assertThat(cook.ok(
                                HttpMethod.GET,
                                "/api/v1/recipes/" + created.get("id").asText(),
                                null)
                        .get("optionGroups"))
                .isEqualTo(replaced.get("optionGroups"));
    }

    @Test
    void anOptionLeftOutIsDeletedAndOneWithoutAnIdIsNew() {
        TestUser cook = user();
        JsonNode created = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Pruned pizza", "INGREDIENTS", List.of(group("PICK_ANY", "Toppings", cheese(null), egg(null)))));
        UUID cheeseId = optionId(created, 0, 0);
        UUID eggId = optionId(created, 0, 1);

        JsonNode replaced = cook.ok(
                HttpMethod.PUT,
                "/api/v1/recipes/" + created.get("id").asText(),
                pizza(
                        "Pruned pizza",
                        "INGREDIENTS",
                        List.of(group("PICK_ANY", "Toppings", cheese(cheeseId), egg(null)))));

        assertThat(optionId(replaced, 0, 0)).isEqualTo(cheeseId);
        assertThat(optionId(replaced, 0, 1)).isNotEqualTo(eggId);
        assertThat(optionRows(eggId)).isZero();
        assertThat(lineRowsOfOption(eggId)).isZero();
    }

    @Test
    void replacingWithoutOptionGroupsKeepsTheOptionsAndAnEmptyListRemovesThem() {
        TestUser cook = user();
        JsonNode created = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Older client pizza", "INGREDIENTS", List.of(group("PICK_ANY", "Toppings", cheese(null)))));
        String recipe = created.get("id").asText();
        Map<String, Object> older = pizza("Older client pizza, edited", "INGREDIENTS", null);

        JsonNode kept = cook.ok(HttpMethod.PUT, "/api/v1/recipes/" + recipe, older);

        assertThat(kept.get("title").asText()).isEqualTo("Older client pizza, edited");
        assertThat(kept.get("optionGroups")).isEqualTo(created.get("optionGroups"));

        JsonNode removed = cook.ok(
                HttpMethod.PUT, "/api/v1/recipes/" + recipe, pizza("Older client pizza", "INGREDIENTS", List.of()));

        assertThat(removed.get("optionGroups")).isEmpty();
        assertThat(optionRows(optionId(created, 0, 0))).isZero();
    }

    @Test
    void keptOptionStepsPastAShortenedMethodMoveToItsEnd() {
        TestUser cook = user();
        Map<String, Object> input = pizza(
                "Shortened pizza",
                "INGREDIENTS",
                List.of(group(
                        "PICK_ANY",
                        "Toppings",
                        option(
                                null,
                                "Late",
                                List.of(),
                                List.of(step(2, "At the very end."), step(0, "At the start."))))));
        JsonNode created = cook.ok(HttpMethod.POST, "/api/v1/recipes", input);
        Map<String, Object> shorter = pizza("Shortened pizza", "INGREDIENTS", null);
        shorter.put("steps", List.of(Map.of("instruction", "Only step.")));

        JsonNode replaced =
                cook.ok(HttpMethod.PUT, "/api/v1/recipes/" + created.get("id").asText(), shorter);

        JsonNode steps =
                replaced.get("optionGroups").get(0).get("options").get(0).get("steps");
        assertThat(steps.get(0).get("afterStep").asInt()).isEqualTo(1);
        assertThat(steps.get(1).get("afterStep").asInt()).isZero();
    }

    @Test
    void aVersionGroupHasNoNameAndIsTheOnlyGroup() {
        TestUser cook = user();

        JsonNode created = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Versioned pizza", "INGREDIENTS", List.of(group("VERSION", "Dropped", cheese(null), egg(null)))));

        JsonNode versions = created.get("optionGroups");
        assertThat(versions).hasSize(1);
        assertThat(versions.get(0).get("kind").asText()).isEqualTo("VERSION");
        assertThat(versions.get(0).has("name")).isFalse();
        assertThat(cook.status(
                        HttpMethod.POST,
                        "/api/v1/recipes",
                        pizza(
                                "Versions and more",
                                "INGREDIENTS",
                                List.of(
                                        group("VERSION", null, cheese(null)),
                                        group("PICK_ANY", "Toppings", egg(null))))))
                .isEqualTo(400);
    }

    @Test
    void optionRulesAreEnforcedWithAPlainMessage() {
        TestUser cook = user();

        assertRefused(cook, List.of(group("PICK_ANY", null, cheese(null))), "group name is required");
        assertRefused(cook, List.of(group("PICK_ANY", "  ", cheese(null))), "group name is required");
        assertRefused(cook, List.of(group("PICK_ANY", "x".repeat(101), cheese(null))), "at most 100 characters");
        assertRefused(cook, List.of(group("PICK_ANY", "Toppings")), "needs at least one option");
        assertRefused(
                cook,
                List.of(group("PICK_ANY", "Toppings", option(null, "", List.of(line(1, null, "X", null)), List.of()))),
                "option name is required");
        assertRefused(
                cook,
                List.of(group("PICK_ANY", "Toppings", option("y".repeat(101), List.of(line(1, null, "X", null))))),
                "at most 100 characters");
        assertRefused(
                cook,
                List.of(group(
                        "PICK_ANY", "Toppings", cheese(null), option("CHEESE", List.of(line(1, null, "X", null))))),
                "must differ");
        assertRefused(
                cook,
                List.of(group("PICK_ANY", "Toppings", option(null, "Empty", List.of(), List.of()))),
                "needs an ingredient or a step");
        assertRefused(
                cook,
                List.of(group("PICK_ANY", "Toppings", option(null, "Far", List.of(), List.of(step(3, "Too far."))))),
                "afterStep must be between 0 and 2");
        assertRefused(
                cook,
                List.of(group(
                        "PICK_ANY", "Toppings", option(null, "Before", List.of(), List.of(step(-1, "Too early."))))),
                "afterStep must be between 0 and 2");
        assertRefused(
                cook,
                List.of(group("PICK_ANY", "Toppings", option(null, "Blank", List.of(), List.of(step(1, " "))))),
                "step instruction is required");
        assertRefused(
                cook,
                List.of(group("PICK_ANY", "Toppings", option("Bad line", List.of(line(-1, null, "Negative", null))))),
                "quantity must be positive");
        assertRefused(
                cook,
                List.of(group(
                        "PICK_ANY", "Toppings", option("Bad link", List.of(line(1, "g", "Mystery", "no-such-entry"))))),
                "no entry \"no-such-entry\"");
    }

    @Test
    void aRecipeHasAtMostTenGroupsAndFortyOptions() {
        TestUser cook = user();
        List<Map<String, Object>> eleven = new ArrayList<>();
        for (int g = 0; g < 11; g++) {
            eleven.add(group("PICK_ANY", "Group " + g, cheese(null)));
        }
        assertRefused(cook, eleven, "at most 10 option groups");
        List<Map<String, Object>> options = new ArrayList<>();
        for (int o = 0; o < 41; o++) {
            options.add(option("Option " + o, List.of(line(1, null, "X", null))));
        }
        List<Map<String, Object>> fortyOne = List.of(
                group("PICK_ANY", "A", options.subList(0, 10).toArray(Map[]::new)),
                group("PICK_ANY", "B", options.subList(10, 20).toArray(Map[]::new)),
                group("PICK_ANY", "C", options.subList(20, 30).toArray(Map[]::new)),
                group("PICK_ANY", "D", options.subList(30, 41).toArray(Map[]::new)));
        assertRefused(cook, fortyOne, "at most 40 options");

        List<Map<String, Object>> ten = new ArrayList<>();
        for (int g = 0; g < 10; g++) {
            ten.add(group(
                    "PICK_ANY", "Group " + g, options.subList(g * 4, g * 4 + 4).toArray(Map[]::new)));
        }
        assertThat(cook.status(HttpMethod.POST, "/api/v1/recipes", pizza("Full pizza", "INGREDIENTS", ten)))
                .isEqualTo(201);
    }

    @Test
    void anOptionIdThatIsNotOneOfTheRecipesOwnIsRefusedAndTakesNothingFromAnotherRecipe() {
        TestUser cook = user();
        TestUser neighbour = user();
        JsonNode mine = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("My pizza", "INGREDIENTS", List.of(group("PICK_ANY", "Toppings", cheese(null)))));
        JsonNode theirs = neighbour.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Their pizza", "INGREDIENTS", List.of(group("PICK_ANY", "Toppings", egg(null)))));
        UUID theirOption = optionId(theirs, 0, 0);
        // Another recipe of the same household is as foreign as another household's.
        JsonNode sibling = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Sibling pizza", "INGREDIENTS", List.of(group("PICK_ANY", "Toppings", egg(null)))));
        UUID siblingOption = optionId(sibling, 0, 0);

        for (UUID foreign : List.of(theirOption, siblingOption, UUID.randomUUID())) {
            TestUser.Response response = cook.send(
                    HttpMethod.PUT,
                    "/api/v1/recipes/" + mine.get("id").asText(),
                    pizza("My pizza", "INGREDIENTS", List.of(group("PICK_ANY", "Toppings", cheese(foreign)))));
            assertThat(response.status()).isEqualTo(400);
            assertThat(requireNonNull(response.body()).get("detail").asText()).contains("has no option");
        }
        assertThat(neighbour
                        .ok(
                                HttpMethod.GET,
                                "/api/v1/recipes/" + theirs.get("id").asText(),
                                null)
                        .get("optionGroups"))
                .isEqualTo(theirs.get("optionGroups"));
        assertThat(cook.ok(HttpMethod.GET, "/api/v1/recipes/" + mine.get("id").asText(), null)
                        .get("optionGroups"))
                .isEqualTo(mine.get("optionGroups"));
        // A new recipe has no options to keep either, and an id cannot be sent twice.
        assertThat(cook.status(
                        HttpMethod.POST,
                        "/api/v1/recipes",
                        pizza(
                                "Fresh pizza",
                                "INGREDIENTS",
                                List.of(group("PICK_ANY", "Toppings", cheese(UUID.randomUUID()))))))
                .isEqualTo(400);
        UUID mineOption = optionId(mine, 0, 0);
        assertThat(cook.status(
                        HttpMethod.PUT,
                        "/api/v1/recipes/" + mine.get("id").asText(),
                        pizza(
                                "My pizza",
                                "INGREDIENTS",
                                List.of(group("PICK_ANY", "Toppings", cheese(mineOption), egg(mineOption))))))
                .isEqualTo(400);
    }

    @Test
    void anOptionMayLinkARecipeAndCountsItsNutritionAsWritten() {
        TestUser cook = user();
        JsonNode pesto = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Pesto", "INGREDIENTS", List.of(group("PICK_ANY", "Own extra", egg(null)))));
        String pestoId = pesto.get("id").asText();

        JsonNode created = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza(
                        "Pesto pizza",
                        "MANUAL",
                        List.of(group(
                                "PICK_ANY", "Sauce", option("Pesto", List.of(recipeLine(2, "pesto", pestoId)))))));

        // Two servings of a recipe of 2 servings (364 kcal each: 200 g flour), over this one's 2 servings;
        // the linked recipe's own egg option is not part of it.
        assertNutrition(created.get("optionGroups").get(0).get("options").get(0).get("nutrition"), 364, 10.3, 76.3, 1);
    }

    @Test
    void aRecipeCannotUseARecipeThatUsesItEvenThroughAnOption() {
        TestUser cook = user();
        JsonNode inner = cook.ok(HttpMethod.POST, "/api/v1/recipes", pizza("Inner", "INGREDIENTS", null));
        String innerId = inner.get("id").asText();
        JsonNode outer = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza(
                        "Outer",
                        "INGREDIENTS",
                        List.of(group(
                                "PICK_ANY", "Sides", option("Inner", List.of(recipeLine(1, "inner", innerId)))))));
        String outerId = outer.get("id").asText();

        Map<String, Object> loop = pizza("Inner", "INGREDIENTS", null);
        loop.put("ingredients", List.of(recipeLine(1, "outer", outerId)));
        TestUser.Response response = cook.send(HttpMethod.PUT, "/api/v1/recipes/" + innerId, loop);

        assertThat(response.status()).isEqualTo(400);
        assertThat(requireNonNull(response.body()).get("detail").asText()).contains("\"Outer\" uses this recipe");

        // Nor itself, nor through one of its own options.
        Map<String, Object> self = pizza(
                "Outer",
                "INGREDIENTS",
                List.of(group("PICK_ANY", "Sides", option("Itself", List.of(recipeLine(1, "outer", outerId))))));
        assertThat(cook.status(HttpMethod.PUT, "/api/v1/recipes/" + outerId, self))
                .isEqualTo(400);
        // The links of another household's recipes are not followed.
        TestUser stranger = user();
        assertThat(stranger.status(
                        HttpMethod.POST,
                        "/api/v1/recipes",
                        pizza(
                                "Stranger",
                                "INGREDIENTS",
                                List.of(group(
                                        "PICK_ANY",
                                        "Sides",
                                        option("Inner", List.of(recipeLine(1, "inner", innerId))))))))
                .isEqualTo(400);
    }

    @Test
    void searchFindsARecipeByTheIngredientOfOneOfItsOptions() {
        TestUser cook = user();
        cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza(
                        "Plain pizza",
                        "INGREDIENTS",
                        List.of(group(
                                "PICK_ANY",
                                "Toppings",
                                option("Truffle", List.of(line(5, "g", "Black truffle shavings", null)))))));
        cook.ok(HttpMethod.POST, "/api/v1/recipes", pizza("Other pizza", "INGREDIENTS", null));

        JsonNode found = cook.ok(HttpMethod.GET, "/api/v1/recipes?q=truffle", null);

        assertThat(found).hasSize(1);
        assertThat(found.get(0).get("title").asText()).isEqualTo("Plain pizza");
    }

    @Test
    void aSharedRecipeIsCopiedWithItsOptionsUnderNewIds() {
        TestUser cook = user();
        TestUser guest = user();
        JsonNode created = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza("Shared pizza", "INGREDIENTS", List.of(group("PICK_ANY", "Toppings", cheese(null), egg(null)))));
        String recipe = created.get("id").asText();
        String token = cook.ok(HttpMethod.PUT, "/api/v1/recipes/" + recipe + "/share", null)
                .get("token")
                .asText();

        JsonNode viewed = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .build()
                .get()
                .uri("/api/v1/public/shared-recipes/" + token)
                .retrieve()
                .body(JsonNode.class);
        JsonNode copy = guest.ok(HttpMethod.POST, "/api/v1/shared-recipes/" + token + "/import", null);

        assertThat(requireNonNull(viewed).get("recipe").get("optionGroups")).isEqualTo(created.get("optionGroups"));
        JsonNode copied = copy.get("optionGroups");
        assertThat(copied).hasSize(1);
        assertThat(copied.get(0).get("name").asText()).isEqualTo("Toppings");
        assertThat(copied.get(0).get("options")).hasSize(2);
        assertThat(optionId(copy, 0, 0)).isNotEqualTo(optionId(created, 0, 0));
        assertThat(optionId(copy, 0, 1)).isNotEqualTo(optionId(created, 0, 1));
        assertThat(copied.get(0)
                        .get("options")
                        .get(0)
                        .get("steps")
                        .get(0)
                        .get("instruction")
                        .asText())
                .isEqualTo("Scatter the cheese.");
        assertNutrition(copied.get(0).get("options").get(0).get("nutrition"), 150, 11.1, 1.1, 11.2);
    }

    @Test
    void aDuplicateHasTheRecipesOptionsUnderNewIdsWithTheirLinks() {
        TestUser cook = user();
        JsonNode sauce = cook.ok(HttpMethod.POST, "/api/v1/recipes", pizza("Sauce", "INGREDIENTS", null));
        String sauceId = sauce.get("id").asText();
        JsonNode created = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza(
                        "Pizza",
                        "INGREDIENTS",
                        List.of(group(
                                "PICK_ANY",
                                "Toppings",
                                cheese(null),
                                option("Own sauce", List.of(recipeLine(1, "sauce", sauceId)))))));

        JsonNode copy =
                cook.ok(HttpMethod.POST, "/api/v1/recipes/" + created.get("id").asText() + "/duplicate", null);

        assertThat(copy.get("title").asText()).isEqualTo("Pizza (1)");
        assertThat(copy.get("optionGroups")).hasSize(1);
        JsonNode group = copy.get("optionGroups").get(0);
        assertThat(group.get("name").asText()).isEqualTo("Toppings");
        assertThat(group.get("options")).hasSize(2);
        for (int option = 0; option < 2; option++) {
            JsonNode original =
                    created.get("optionGroups").get(0).get("options").get(option);
            JsonNode copied = group.get("options").get(option);
            assertThat(copied.get("id")).isNotEqualTo(original.get("id"));
            for (String field : List.of("name", "ingredients", "steps", "nutrition")) {
                assertThat(copied.get(field)).as(field).isEqualTo(original.get(field));
            }
        }
        assertThat(group.get("options")
                        .get(1)
                        .get("ingredients")
                        .get(0)
                        .get("recipeId")
                        .asText())
                .isEqualTo(sauceId);
    }

    @Test
    void aSharedRecipeKeepsItsOptionsLinksToTheRecipesItsSharerOwnsAndCopiesThose() {
        TestUser cook = user();
        TestUser guest = user();
        JsonNode sauce = cook.ok(HttpMethod.POST, "/api/v1/recipes", pizza("Sauce", "INGREDIENTS", null));
        JsonNode created = cook.ok(
                HttpMethod.POST,
                "/api/v1/recipes",
                pizza(
                        "Saucy pizza",
                        "INGREDIENTS",
                        List.of(group(
                                "PICK_ANY",
                                "Sauces",
                                option(
                                        "Own sauce",
                                        List.of(recipeLine(
                                                1, "sauce", sauce.get("id").asText()))),
                                option("Smoked", List.of(line(1, null, "Smoked salt", null)))))));
        String token = cook.ok(
                        HttpMethod.PUT, "/api/v1/recipes/" + created.get("id").asText() + "/share", null)
                .get("token")
                .asText();

        JsonNode copy = guest.ok(HttpMethod.POST, "/api/v1/shared-recipes/" + token + "/import", null);

        JsonNode link = copy.get("optionGroups")
                .get(0)
                .get("options")
                .get(0)
                .get("ingredients")
                .get(0);
        assertThat(link.get("recipeId").asText()).isNotEqualTo(sauce.get("id").asText());
        JsonNode copiedSauce = guest.ok(
                HttpMethod.GET, "/api/v1/recipes/" + link.get("recipeId").asText(), null);
        assertThat(copiedSauce.get("title").asText()).isEqualTo("Sauce");
    }

    private void assertRefused(TestUser cook, List<Map<String, Object>> groups, String message) {
        TestUser.Response response =
                cook.send(HttpMethod.POST, "/api/v1/recipes", pizza("Refused pizza", "INGREDIENTS", groups));
        assertThat(response.status()).as(message).isEqualTo(400);
        assertThat(requireNonNull(response.body()).get("detail").asText()).contains(message);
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

    private int optionRows(UUID optionId) {
        return requireNonNull(
                jdbc.queryForObject("select count(*) from recipe_option where id = ?", Integer.class, optionId));
    }

    private int lineRowsOfOption(UUID optionId) {
        return requireNonNull(jdbc.queryForObject(
                "select (select count(*) from recipe_ingredient where option_id = ?)"
                        + " + (select count(*) from recipe_step where option_id = ?)",
                Integer.class,
                optionId,
                optionId));
    }

    private static void assertNutrition(
            JsonNode nutrition, double calories, double proteinG, double carbsG, double fatG) {
        assertThat(nutrition.get("calories").asDouble()).isEqualTo(calories);
        assertThat(nutrition.get("proteinG").asDouble()).isEqualTo(proteinG);
        assertThat(nutrition.get("carbsG").asDouble()).isEqualTo(carbsG);
        assertThat(nutrition.get("fatG").asDouble()).isEqualTo(fatG);
    }

    private TestUser user() {
        return new TestUser(port, objectMapper, jdbc);
    }
}
