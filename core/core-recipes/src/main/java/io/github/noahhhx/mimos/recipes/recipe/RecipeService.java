package io.github.noahhhx.mimos.recipes.recipe;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.IdGenerator;

/**
 * Recipe use cases: personal recipe CRUD with validation, library browse
 * and search, and public slug lookup. All mutations are validated here so
 * the rules live with the domain, not the HTTP layer. Validation failures
 * raise {@link IllegalArgumentException} (mapped to 400 by the API),
 * invisible recipes raise {@link NoSuchElementException} (404), and
 * attempts to mutate library recipes raise {@link ReadOnlyRecipeException}
 * (403).
 */
@Service
public class RecipeService {

    static final int MAX_TITLE_LENGTH = 200;
    static final int MAX_DESCRIPTION_LENGTH = 2000;
    static final int MAX_SERVINGS = 50;
    static final int MAX_INGREDIENTS = 100;
    static final int MAX_STEPS = 50;
    static final int MAX_OPTION_GROUPS = 10;
    static final int MAX_OPTIONS = 40;
    static final int MAX_OPTION_NAME_LENGTH = 100;
    static final int MAX_TAGS = 12;
    static final int MAX_TAG_LENGTH = 30;
    static final int MIN_RATING = 1;
    static final int MAX_RATING = 5;

    private final RecipeRepository repository;
    private final IngredientService ingredients;
    private final Clock clock;
    private final IdGenerator ids;

    public RecipeService(RecipeRepository repository, IngredientService ingredients, Clock clock, IdGenerator ids) {
        this.repository = repository;
        this.ingredients = ingredients;
        this.clock = clock;
        this.ids = ids;
    }

    /** Creates a personal recipe for the given owner, recording the profile that created it. */
    @Transactional
    public Recipe create(UUID ownerId, UUID createdByProfileId, RecipeDraft submitted) {
        Instant now = clock.instant();
        return save(ids.generateId(), ownerId, createdByProfileId, null, submitted, now, now, null);
    }

    /**
     * Restores a personal recipe from an account export (ADR-0011): validated
     * like any new recipe, with a new id and the exported timestamps.
     */
    @Transactional
    public Recipe restore(
            UUID ownerId, UUID createdByProfileId, RecipeDraft submitted, Instant createdAt, Instant updatedAt) {
        return save(ids.generateId(), ownerId, createdByProfileId, null, submitted, createdAt, updatedAt, null);
    }

    /** Replaces a personal recipe; library recipes are read-only. */
    @Transactional
    public Recipe replace(UUID ownerId, UUID recipeId, RecipeDraft submitted) {
        Recipe existing = requireOwned(ownerId, recipeId);
        return save(
                existing.id(),
                ownerId,
                existing.createdByProfileId(),
                existing.slug(),
                submitted,
                existing.createdAt(),
                clock.instant(),
                existing);
    }

    /**
     * Sets or clears the household's star rating of a personal recipe
     * (ADR-0035). Last write wins, and the recipe's {@code updatedAt} stays:
     * a rating is not a field the form saves.
     */
    @Transactional
    public Recipe rate(UUID ownerId, UUID recipeId, @Nullable Integer rating) {
        Recipe existing = requireOwned(ownerId, recipeId);
        if (rating != null && (rating < MIN_RATING || rating > MAX_RATING)) {
            throw new IllegalArgumentException("rating must be between " + MIN_RATING + " and " + MAX_RATING);
        }
        repository.setRating(existing.id(), rating);
        return repository.findById(existing.id()).orElseThrow();
    }

    /**
     * Calculates per-serving nutrition for the viewer's ingredient lines
     * that are not saved yet, and reports which lines counted (ADR-0015).
     */
    public NutritionEstimate estimateNutrition(UUID ownerId, List<Ingredient> lines, int servings) {
        requireServings(servings);
        if (lines.size() > MAX_INGREDIENTS) {
            throw new IllegalArgumentException("a recipe can have at most " + MAX_INGREDIENTS + " ingredients");
        }
        lines.forEach(RecipeService::validateIngredient);
        return NutritionCalculator.estimate(
                lines,
                servings,
                new NutritionCalculator.Links(
                        requireCatalogEntries(ownerId, lines), requireLinkedRecipes(ownerId, null, lines)));
    }

    private Recipe save(
            UUID id,
            UUID ownerId,
            @Nullable UUID createdByProfileId,
            @Nullable String slug,
            RecipeDraft submitted,
            Instant createdAt,
            Instant updatedAt,
            @Nullable Recipe existing) {
        boolean isNew = existing == null;
        RecipeDraft draft = withDistinctTags(submitted);
        validate(draft);
        List<RecipeOptionGroup> optionGroups = validatedOptions(draft, existing);
        List<Ingredient> allLines = Stream.concat(
                        draft.ingredients().stream(),
                        optionGroups.stream()
                                .flatMap(group -> group.options().stream())
                                .flatMap(option -> option.ingredients().stream()))
                .toList();
        requireCatalogEntries(ownerId, allLines);
        requireLinkedRecipes(ownerId, isNew ? null : id, allLines);
        Recipe recipe = new Recipe(
                id,
                ownerId,
                createdByProfileId,
                slug,
                draft.title(),
                draft.description(),
                draft.servings(),
                draft.prepMinutes(),
                draft.cookMinutes(),
                draft.nutritionSource() == NutritionSource.MANUAL ? draft.nutrition() : Nutrition.UNKNOWN,
                draft.nutritionSource(),
                draft.tags(),
                draft.ingredients(),
                draft.steps(),
                optionGroups,
                createdAt,
                updatedAt,
                null,
                List.of());
        if (isNew) {
            repository.insert(recipe);
        } else {
            repository.replace(recipe);
        }
        // Read back so calculated nutrition comes from the one place that calculates it.
        return repository.findById(id).orElseThrow();
    }

    /** The catalog entries the lines link to; a slug the owner cannot see is a 400. */
    private Map<String, CatalogIngredient> requireCatalogEntries(UUID ownerId, List<Ingredient> lines) {
        Set<String> slugs = lines.stream()
                .map(Ingredient::catalogSlug)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, CatalogIngredient> found = ingredients.findVisibleBySlugs(ownerId, slugs);
        for (String slug : slugs) {
            if (!found.containsKey(slug)) {
                throw new IllegalArgumentException("ingredient catalog has no entry \"" + slug + "\"");
            }
        }
        return found;
    }

    /**
     * The per-serving nutrition of the recipes the lines link to (ADR-0018).
     * Each must be one of the owner's own, and none may be the saved recipe
     * {@code savedId} or use it through other recipes, which would make a
     * cycle. Anything else is a 400 that does not say whether the recipe
     * exists.
     */
    private Map<UUID, NutritionCalculator.LinkedRecipe> requireLinkedRecipes(
            UUID ownerId, @Nullable UUID savedId, List<Ingredient> lines) {
        Set<UUID> linked = lines.stream()
                .map(Ingredient::recipeId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (linked.isEmpty()) {
            return Map.of();
        }
        if (savedId != null && linked.contains(savedId)) {
            throw new IllegalArgumentException("a recipe can't use itself as an ingredient");
        }
        Map<UUID, Recipe> found = repository.findByIds(linked);
        for (UUID id : linked) {
            Recipe recipe = found.get(id);
            if (recipe == null || !ownerId.equals(recipe.ownerId())) {
                throw new IllegalArgumentException("you have no recipe with id " + id);
            }
        }
        if (savedId != null) {
            repository.findFirstUsing(linked, savedId).ifPresent(user -> {
                throw new IllegalArgumentException(
                        "\"" + Objects.requireNonNull(found.get(user)).title()
                                + "\" uses this recipe, so this recipe can't use it");
            });
        }
        return found.values().stream()
                .collect(Collectors.toMap(
                        Recipe::id,
                        recipe -> new NutritionCalculator.LinkedRecipe(recipe.servings(), recipe.nutrition())));
    }

    /** Deletes a personal recipe; library recipes are read-only. */
    @Transactional
    public void delete(UUID ownerId, UUID recipeId) {
        Recipe existing = requireOwned(ownerId, recipeId);
        repository.deleteById(existing.id());
    }

    /** A recipe the viewer may see: their own or a library recipe. */
    public Optional<Recipe> findVisible(UUID recipeId, UUID ownerId) {
        return repository.findById(recipeId).filter(recipe -> recipe.isLibrary() || ownerId.equals(recipe.ownerId()));
    }

    /** The viewer's personal recipes, optionally filtered by a search term. */
    public List<Recipe> findOwned(UUID ownerId, @Nullable String query) {
        return repository.findOwnedBy(ownerId, normalizeQuery(query));
    }

    /** Whether the owner has any personal recipes. */
    public boolean hasOwned(UUID ownerId) {
        return repository.existsOwnedBy(ownerId);
    }

    /** The ids of the owner's personal recipes. */
    public Set<UUID> ownedIds(UUID ownerId) {
        return Set.copyOf(repository.findOwnedIds(ownerId));
    }

    /**
     * Gives all of one owner's personal recipes to another (ADR-0019), each
     * keeping its id, its creator, and its links to the recipes and
     * ingredients it uses.
     */
    @Transactional
    public void moveAll(UUID fromOwnerId, UUID toOwnerId) {
        repository.moveOwned(fromOwnerId, toOwnerId);
    }

    /** Curated library recipes, optionally filtered by a search term. */
    public List<Recipe> findLibrary(@Nullable String query) {
        return repository.findLibrary(normalizeQuery(query));
    }

    /** A library recipe by its public slug. */
    public Optional<Recipe> findBySlug(String slug) {
        return repository.findBySlug(slug).filter(Recipe::isLibrary);
    }

    /**
     * The recipes among {@code recipeIds}, optionally filtered by a search
     * term: personal ones newest first, then library ones by title. The
     * caller decides which ids the viewer may see.
     */
    public List<Recipe> findAmong(java.util.Collection<UUID> recipeIds, @Nullable String query) {
        return repository.findAmong(recipeIds, normalizeQuery(query));
    }

    /** Loads several recipes at once (used by core-planning); missing ids are omitted. */
    public java.util.Map<UUID, Recipe> findByIds(java.util.Collection<UUID> recipeIds) {
        return repository.findByIds(recipeIds);
    }

    /** A personal recipe of the owner: 404 when it is missing or another owner's, 403 for a library recipe. */
    Recipe requireOwned(UUID ownerId, UUID recipeId) {
        Recipe recipe = repository
                .findById(recipeId)
                .orElseThrow(() -> new NoSuchElementException("recipe not found: " + recipeId));
        if (recipe.isLibrary()) {
            throw new ReadOnlyRecipeException("library recipes are read-only");
        }
        if (!ownerId.equals(recipe.ownerId())) {
            // Not the owner: indistinguishable from nonexistent.
            throw new NoSuchElementException("recipe not found: " + recipeId);
        }
        return recipe;
    }

    private static @Nullable String normalizeQuery(@Nullable String query) {
        return query == null || query.isBlank() ? null : query.strip();
    }

    /**
     * Checks the options a save gives the recipe and gives each its id: the one
     * it was sent with, which must be one of the recipe's own options (never
     * another recipe's), or a new one. When none were sent (older clients) the
     * recipe keeps its options, with steps that point past a shortened method
     * moved to its end.
     */
    private List<RecipeOptionGroup> validatedOptions(RecipeDraft draft, @Nullable Recipe existing) {
        List<RecipeOptionGroupDraft> groups = draft.optionGroups();
        if (groups == null) {
            groups = existing == null
                    ? List.of()
                    : existing.optionGroups().stream()
                            .map(group -> RecipeOptionGroupDraft.keeping(
                                    group, draft.steps().size()))
                            .toList();
        }
        if (groups.size() > MAX_OPTION_GROUPS) {
            throw new IllegalArgumentException("a recipe can have at most " + MAX_OPTION_GROUPS + " option groups");
        }
        if (groups.stream().mapToInt(group -> group.options().size()).sum() > MAX_OPTIONS) {
            throw new IllegalArgumentException("a recipe can have at most " + MAX_OPTIONS + " options");
        }
        if (groups.size() > 1 && groups.stream().anyMatch(group -> group.kind() == OptionGroupKind.VERSION)) {
            throw new IllegalArgumentException("a version group must be the only group");
        }
        Set<UUID> own = existing == null
                ? Set.of()
                : existing.optionGroups().stream()
                        .flatMap(group -> group.options().stream())
                        .map(RecipeOption::id)
                        .collect(Collectors.toSet());
        Set<UUID> sent = new HashSet<>();
        return groups.stream()
                .map(group -> validatedGroup(group, draft.steps().size(), own, sent))
                .toList();
    }

    private RecipeOptionGroup validatedGroup(
            RecipeOptionGroupDraft group, int stepCount, Set<UUID> own, Set<UUID> sent) {
        // A version group has no name; one that is sent is dropped.
        String name = group.kind() == OptionGroupKind.VERSION ? null : group.name();
        if (group.kind() != OptionGroupKind.VERSION) {
            requireText("group name", name, MAX_OPTION_NAME_LENGTH);
        }
        if (group.options().isEmpty()) {
            throw new IllegalArgumentException("an option group needs at least one option");
        }
        Set<String> names = new HashSet<>();
        List<RecipeOption> options = new ArrayList<>();
        for (RecipeOptionDraft option : group.options()) {
            requireText("option name", option.name(), MAX_OPTION_NAME_LENGTH);
            if (!names.add(option.name().strip().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("option names in a group must differ: " + option.name());
            }
            if (option.ingredients().isEmpty() && option.steps().isEmpty()) {
                throw new IllegalArgumentException("option \"" + option.name() + "\" needs an ingredient or a step");
            }
            if (option.ingredients().size() > MAX_INGREDIENTS) {
                throw new IllegalArgumentException("an option can have at most " + MAX_INGREDIENTS + " ingredients");
            }
            option.ingredients().forEach(RecipeService::validateIngredient);
            if (option.steps().size() > MAX_STEPS) {
                throw new IllegalArgumentException("an option can have at most " + MAX_STEPS + " steps");
            }
            for (RecipeOptionStep step : option.steps()) {
                requireText("step instruction", step.instruction(), 4000);
                if (step.afterStep() < 0 || step.afterStep() > stepCount) {
                    throw new IllegalArgumentException("afterStep must be between 0 and " + stepCount);
                }
            }
            UUID id = option.id();
            if (id == null) {
                id = ids.generateId();
            } else if (!own.contains(id)) {
                throw new IllegalArgumentException("the recipe has no option " + id);
            } else if (!sent.add(id)) {
                throw new IllegalArgumentException("option " + id + " is sent twice");
            }
            options.add(new RecipeOption(
                    id, option.name(), option.ingredients(), option.steps(), Nutrition.UNKNOWN, List.of()));
        }
        return new RecipeOptionGroup(group.kind(), name, options);
    }

    /** A tag is a set member: repeating one is harmless, not an error (and not a duplicate row). */
    private static RecipeDraft withDistinctTags(RecipeDraft draft) {
        return new RecipeDraft(
                draft.title(),
                draft.description(),
                draft.servings(),
                draft.prepMinutes(),
                draft.cookMinutes(),
                draft.tags().stream().distinct().toList(),
                draft.nutrition(),
                draft.nutritionSource(),
                draft.ingredients(),
                draft.steps(),
                draft.optionGroups());
    }

    private static void validate(RecipeDraft draft) {
        requireText("title", draft.title(), MAX_TITLE_LENGTH);
        requireText("description", draft.description(), MAX_DESCRIPTION_LENGTH);
        requireServings(draft.servings());
        requireBounded("prepMinutes", draft.prepMinutes(), 0, 24 * 60);
        requireBounded("cookMinutes", draft.cookMinutes(), 0, 24 * 60);
        if (draft.ingredients().isEmpty() || draft.ingredients().size() > MAX_INGREDIENTS) {
            throw new IllegalArgumentException("a recipe needs between 1 and " + MAX_INGREDIENTS + " ingredients");
        }
        draft.ingredients().forEach(RecipeService::validateIngredient);
        if (draft.steps().isEmpty() || draft.steps().size() > MAX_STEPS) {
            throw new IllegalArgumentException("a recipe needs between 1 and " + MAX_STEPS + " steps");
        }
        for (RecipeStep step : draft.steps()) {
            requireText("step instruction", step.instruction(), 4000);
        }
        if (draft.tags().size() > MAX_TAGS) {
            throw new IllegalArgumentException("a recipe can have at most " + MAX_TAGS + " tags");
        }
        for (String tag : draft.tags()) {
            requireText("tag", tag, MAX_TAG_LENGTH);
        }
        validateNutrition(draft.nutrition());
    }

    private static void validateIngredient(Ingredient ingredient) {
        requireText("ingredient name", ingredient.name(), MAX_TITLE_LENGTH);
        Double quantity = ingredient.quantity();
        if (quantity != null && (quantity.isNaN() || quantity <= 0)) {
            throw new IllegalArgumentException("ingredient quantity must be positive: " + ingredient.name());
        }
        if (ingredient.unit() != null && ingredient.unit().length() > 30) {
            throw new IllegalArgumentException("ingredient unit must be at most 30 characters");
        }
        if (ingredient.note() != null && ingredient.note().length() > MAX_TITLE_LENGTH) {
            throw new IllegalArgumentException("ingredient note must be at most " + MAX_TITLE_LENGTH + " characters");
        }
    }

    private static void validateNutrition(Nutrition nutrition) {
        requireNonNegative("calories", nutrition.calories());
        requireNonNegative("proteinG", nutrition.proteinG());
        requireNonNegative("carbsG", nutrition.carbsG());
        requireNonNegative("fatG", nutrition.fatG());
    }

    private static void requireServings(int servings) {
        if (servings < 1 || servings > MAX_SERVINGS) {
            throw new IllegalArgumentException("servings must be between 1 and " + MAX_SERVINGS);
        }
    }

    private static void requireText(String field, @Nullable String value, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
        if (value.length() > maxLength) {
            throw new IllegalArgumentException(field + " must be at most " + maxLength + " characters");
        }
    }

    private static void requireBounded(String field, @Nullable Integer value, int min, int max) {
        if (value != null && (value < min || value > max)) {
            throw new IllegalArgumentException(field + " must be between " + min + " and " + max);
        }
    }

    private static void requireNonNegative(String field, @Nullable Double value) {
        if (value != null && (Double.isNaN(value) || value < 0)) {
            throw new IllegalArgumentException(field + " must not be negative");
        }
    }
}
