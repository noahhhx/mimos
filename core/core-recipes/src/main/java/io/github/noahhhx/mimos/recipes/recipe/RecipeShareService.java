package io.github.noahhhx.mimos.recipes.recipe;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recipe sharing (ADR-0037): the owner's share link, what a link shows, and
 * the copy a signed-in visitor imports. A token names one live recipe, so a
 * recipe's edits show at once and deleting the share or the recipe ends the
 * link. An unknown token is a {@link NoSuchElementException} (404), and so
 * is every recipe a token does not reach.
 */
@Service
@Transactional
public class RecipeShareService {

    private static final int TOKEN_BYTES = 32;

    private final RecipeService recipes;
    private final RecipeRepository recipeRepository;
    private final RecipeShareRepository repository;
    private final RecipePictureService pictures;
    private final IngredientService ingredients;
    private final Clock clock;
    private final SecureRandom random;

    public RecipeShareService(
            RecipeService recipes,
            RecipeRepository recipeRepository,
            RecipeShareRepository repository,
            RecipePictureService pictures,
            IngredientService ingredients,
            Clock clock,
            SecureRandom random) {
        this.recipes = recipes;
        this.recipeRepository = recipeRepository;
        this.repository = repository;
        this.pictures = pictures;
        this.ingredients = ingredients;
        this.clock = clock;
        this.random = random;
    }

    /** Shares a personal recipe, or returns its existing share, so repeating it is harmless. */
    public RecipeShare share(UUID ownerId, UUID recipeId) {
        Recipe recipe = recipes.requireOwned(ownerId, recipeId);
        repository.insertIfAbsent(recipe.id(), newToken(), clock.instant());
        return repository.findByRecipe(recipe.id()).orElseThrow();
    }

    /** The share of a personal recipe; a recipe that is not shared is a 404. */
    @Transactional(readOnly = true)
    public RecipeShare find(UUID ownerId, UUID recipeId) {
        Recipe recipe = recipes.requireOwned(ownerId, recipeId);
        return repository
                .findByRecipe(recipe.id())
                .orElseThrow(() -> new NoSuchElementException("recipe is not shared: " + recipeId));
    }

    /** Ends the share of a personal recipe; one that is not shared stays not shared. */
    public void unshare(UUID ownerId, UUID recipeId) {
        repository.delete(recipes.requireOwned(ownerId, recipeId).id());
    }

    /** What the token shows: the recipe and the recipes of its household that it reaches. */
    @Transactional(readOnly = true)
    public SharedRecipe view(String token) {
        Recipe root = sharedRecipe(token);
        Map<UUID, Recipe> reached = reached(root);
        return new SharedRecipe(
                root.unrated(),
                reached.values().stream()
                        .filter(recipe -> !recipe.id().equals(root.id()))
                        .map(Recipe::unrated)
                        .toList());
    }

    /** The image of a picture of the shared recipe or one of its sub-recipes. */
    @Transactional(readOnly = true)
    public PictureContent picture(String token, UUID recipeId, UUID pictureId) {
        if (!reached(sharedRecipe(token)).containsKey(recipeId)) {
            throw new NoSuchElementException("recipe not found: " + recipeId);
        }
        return pictures.contentOf(recipeId, pictureId);
    }

    /**
     * Copies the shared recipe into a household: it and every sub-recipe its
     * household owns, with new ids, the sub-recipe links pointing at the
     * copies, and the household ingredients they name, pictures included.
     * Each call makes a new copy, with new options (ADR-0045) whose lines are
     * linked the same way. A link to a recipe that was not copied is cleared. Returns the copy of the shared recipe.
     */
    public Recipe importInto(UUID householdId, UUID profileId, String token) {
        Recipe root = sharedRecipe(token);
        List<Recipe> subRecipes = subRecipesFirst(root, reached(root));
        LinkRemap links = new LinkRemap();
        UUID sharer = householdOf(root);
        if (!householdId.equals(sharer)) {
            copyIngredients(householdId, sharer, subRecipes, root, links);
        }
        for (Recipe original : subRecipes) {
            copy(householdId, profileId, original, links);
        }
        return copy(householdId, profileId, root, links);
    }

    private Recipe copy(UUID householdId, UUID profileId, Recipe original, LinkRemap links) {
        Recipe copy = recipes.create(
                householdId,
                profileId,
                RecipeDraft.copyOf(
                        original,
                        links.relink(copiedLinksOnly(original.ingredients(), links)),
                        lines -> links.relink(copiedLinksOnly(lines, links))));
        links.recipe(original.id(), copy.id());
        for (byte[] picture : pictures.bytesOf(original.id())) {
            pictures.add(householdId, copy.id(), picture);
        }
        return copy;
    }

    /**
     * The lines with a link to a recipe that was not copied cleared. A
     * household's recipe can only link its own (ADR-0018), and a link that
     * slipped in through a concurrent edit may even close a cycle, so only
     * the copied recipes are linked.
     */
    private static List<Ingredient> copiedLinksOnly(List<Ingredient> lines, LinkRemap links) {
        return lines.stream()
                .map(line -> line.recipeId() == null || links.recipe(line.recipeId()) != null
                        ? line
                        : new Ingredient(
                                line.quantity(), line.unit(), line.name(), line.note(), line.catalogSlug(), null))
                .toList();
    }

    private Recipe sharedRecipe(String token) {
        UUID recipeId = repository.findRecipe(token).orElseThrow(() -> new NoSuchElementException("no such share"));
        return recipeRepository.findById(recipeId).orElseThrow(() -> new NoSuchElementException("no such share"));
    }

    private Map<UUID, Recipe> reached(Recipe root) {
        return recipeRepository.findByIds(recipeRepository.findReachable(root.id(), householdOf(root)));
    }

    private static UUID householdOf(Recipe recipe) {
        return Objects.requireNonNull(recipe.ownerId(), "a shared recipe is a personal recipe");
    }

    /** The household's own recipes the root reaches, each after the ones it links; the root itself is left out. */
    private static List<Recipe> subRecipesFirst(Recipe root, Map<UUID, Recipe> reached) {
        List<Recipe> order = new ArrayList<>();
        Set<UUID> visited = new HashSet<>(Set.of(root.id()));
        placeLinked(root, reached, visited, order);
        return order;
    }

    private static void placeLinked(Recipe recipe, Map<UUID, Recipe> reached, Set<UUID> visited, List<Recipe> order) {
        for (Ingredient line : recipe.allIngredients()) {
            Recipe linked = line.recipeId() == null ? null : reached.get(line.recipeId());
            if (linked != null && visited.add(linked.id())) {
                placeLinked(linked, reached, visited, order);
                order.add(linked);
            }
        }
    }

    /** Gives the household copies of the sharer's own ingredients that the recipes name. */
    private void copyIngredients(UUID householdId, UUID sharer, List<Recipe> subRecipes, Recipe root, LinkRemap links) {
        Set<String> slugs = new HashSet<>();
        Stream.concat(subRecipes.stream(), Stream.of(root))
                .flatMap(recipe -> recipe.allIngredients().stream())
                .map(Ingredient::catalogSlug)
                .filter(Objects::nonNull)
                .forEach(slugs::add);
        Map<String, CatalogIngredient> own = new LinkedHashMap<>(ingredients.findVisibleBySlugs(sharer, slugs));
        own.values().removeIf(CatalogIngredient::isShared);
        own.forEach((slug, entry) -> links.ingredient(
                slug,
                ingredients
                        .create(householdId, new IngredientDraft(entry.name(), entry.basis(), entry.nutrition()))
                        .slug()));
    }

    private String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
