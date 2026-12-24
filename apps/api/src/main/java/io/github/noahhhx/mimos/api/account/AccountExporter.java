package io.github.noahhhx.mimos.api.account;

import io.github.noahhhx.mimos.api.identity.UserProfileRecord;
import io.github.noahhhx.mimos.api.recipes.RecipeApiMapper;
import io.github.noahhhx.mimos.fueling.FuelProfile;
import io.github.noahhhx.mimos.fueling.FuelService;
import io.github.noahhhx.mimos.fueling.Intensity;
import io.github.noahhhx.mimos.fueling.TrainingSession;
import io.github.noahhhx.mimos.planning.logging.MealLog;
import io.github.noahhhx.mimos.planning.logging.MealLogService;
import io.github.noahhhx.mimos.planning.plan.MealPlan;
import io.github.noahhhx.mimos.planning.plan.MealPlanService;
import io.github.noahhhx.mimos.planning.plan.PlanNote;
import io.github.noahhhx.mimos.planning.plan.PlanNoteService;
import io.github.noahhhx.mimos.planning.plan.PlannedItem;
import io.github.noahhhx.mimos.planning.plan.PlannedMeal;
import io.github.noahhhx.mimos.planning.plan.PlannedOption;
import io.github.noahhhx.mimos.planning.shopping.ShoppingList;
import io.github.noahhhx.mimos.planning.shopping.ShoppingListService;
import io.github.noahhhx.mimos.recipes.collection.RecipeCollection;
import io.github.noahhhx.mimos.recipes.collection.RecipeCollectionService;
import io.github.noahhhx.mimos.recipes.recipe.IngredientService;
import io.github.noahhhx.mimos.recipes.recipe.Nutrition;
import io.github.noahhhx.mimos.recipes.recipe.Recipe;
import io.github.noahhhx.mimos.recipes.recipe.RecipeOptionGroup;
import io.github.noahhhx.mimos.recipes.recipe.RecipePictureService;
import io.github.noahhhx.mimos.recipes.recipe.RecipeService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.openapitools.model.AccountExport;
import org.openapitools.model.ExportedFuelProfile;
import org.openapitools.model.ExportedIngredient;
import org.openapitools.model.ExportedMealLog;
import org.openapitools.model.ExportedMealPlan;
import org.openapitools.model.ExportedPlanEntry;
import org.openapitools.model.ExportedPlanNote;
import org.openapitools.model.ExportedRecipe;
import org.openapitools.model.ExportedRecipeCollection;
import org.openapitools.model.ExportedRecipePicture;
import org.openapitools.model.ExportedShoppingList;
import org.openapitools.model.ExportedShoppingListItem;
import org.openapitools.model.ExportedTrainingSession;
import org.openapitools.model.PlannedFoodInput;
import org.openapitools.model.RecipeOptionGroupInput;
import org.openapitools.model.RecipeOptionInput;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes one person's data as an account export in the current format
 * version (ADR-0011, ADR-0019), read through the core modules' public
 * services: their household's recipes, ingredients, and shopping lists,
 * the planned meals they eat, their own logs, and their fuel profile and
 * hand-entered training (ADR-0022). Personal recipes are exported in full;
 * library recipes only by slug.
 */
@Service
public class AccountExporter {

    private final RecipeService recipes;
    private final RecipePictureService pictures;
    private final RecipeCollectionService collections;
    private final IngredientService ingredients;
    private final MealPlanService mealPlans;
    private final PlanNoteService planNotes;
    private final ShoppingListService shoppingLists;
    private final MealLogService mealLogs;
    private final FuelService fuel;
    private final Clock clock;

    public AccountExporter(
            RecipeService recipes,
            RecipePictureService pictures,
            RecipeCollectionService collections,
            IngredientService ingredients,
            MealPlanService mealPlans,
            PlanNoteService planNotes,
            ShoppingListService shoppingLists,
            MealLogService mealLogs,
            FuelService fuel,
            Clock clock) {
        this.recipes = recipes;
        this.pictures = pictures;
        this.collections = collections;
        this.ingredients = ingredients;
        this.mealPlans = mealPlans;
        this.planNotes = planNotes;
        this.shoppingLists = shoppingLists;
        this.mealLogs = mealLogs;
        this.fuel = fuel;
        this.clock = clock;
    }

    /** The exporter's household data, the meals they eat, and their own logs and fuel data as one consistent snapshot. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccountExport export(UserProfileRecord exporter) {
        UUID householdId = exporter.householdId();
        List<Recipe> owned = recipes.findOwned(householdId, null);
        List<MealPlan> plans = mealPlans.plansWithEntries(householdId).stream()
                .map(plan -> eatenBy(exporter.id(), plan))
                .filter(plan -> !plan.entries().isEmpty())
                .toList();
        List<ShoppingList> lists = shoppingLists.findAll(householdId);
        List<MealLog> logs = mealLogs.findAll(exporter.id());
        List<RecipeCollection> tabs = collections.list(householdId, exporter.id());

        Set<UUID> ownedIds = owned.stream().map(Recipe::id).collect(Collectors.toSet());
        Map<UUID, String> librarySlugs = librarySlugs(Stream.concat(
                        plans.stream()
                                .flatMap(plan -> plan.entries().stream())
                                .map(PlannedMeal::item)
                                .filter(PlannedItem.Recipe.class::isInstance)
                                .map(PlannedItem.Recipe.class::cast)
                                .map(PlannedItem.Recipe::recipeId),
                        Stream.concat(
                                logs.stream().map(MealLog::recipeId),
                                tabs.stream().flatMap(tab -> tab.recipeIds().stream())))
                .filter(id -> id != null && !ownedIds.contains(id))
                .collect(Collectors.toSet()));

        return new AccountExport()
                .format(AccountExport.FormatEnum.MIMOS_EXPORT)
                .version(ExportUpgrader.CURRENT_VERSION)
                .exportedAt(toOffset(clock.instant()))
                .ingredients(ingredients.findOwned(householdId).stream()
                        .map(ingredient -> new ExportedIngredient()
                                .slug(ingredient.slug())
                                .name(ingredient.name())
                                .basis(org.openapitools.model.NutritionBasis.valueOf(
                                        ingredient.basis().name()))
                                .nutrition(toApiNutrition(ingredient.nutrition())))
                        .toList())
                .recipes(owned.stream()
                        .map(recipe -> toExported(householdId, recipe))
                        .toList())
                .recipeCollections(tabs.stream()
                        .map(tab -> toExported(householdId, tab, ownedIds, librarySlugs))
                        .toList())
                .mealPlans(plans.stream()
                        .map(plan -> toExported(plan, ownedIds, librarySlugs))
                        .toList())
                .planNotes(planNotes.all(householdId).stream()
                        .map(AccountExporter::toExported)
                        .toList())
                .shoppingLists(lists.stream().map(AccountExporter::toExported).toList())
                .mealLogs(logs.stream()
                        .map(log -> toExported(log, ownedIds, librarySlugs))
                        .toList())
                .fuelProfile(fuel.profile(exporter.id())
                        .map(AccountExporter::toExported)
                        .orElse(null))
                .trainingSessions(fuel.manualSessions(exporter.id()).stream()
                        .map(AccountExporter::toExported)
                        .toList());
    }

    /** The week with only the meals the profile eats, which import gives the importer as their own. */
    private static MealPlan eatenBy(UUID profileId, MealPlan plan) {
        return new MealPlan(
                plan.id(),
                plan.ownerId(),
                plan.startDate(),
                plan.entries().stream()
                        .filter(entry -> entry.dinerProfileIds().contains(profileId))
                        .toList());
    }

    /** Slugs of the library recipes among the given ids. */
    private Map<UUID, String> librarySlugs(Set<UUID> recipeIds) {
        Map<UUID, String> slugs = new HashMap<>();
        recipes.findByIds(recipeIds).values().forEach(recipe -> {
            String slug = recipe.slug();
            if (recipe.isLibrary() && slug != null) {
                slugs.put(recipe.id(), slug);
            }
        });
        return slugs;
    }

    /** A recipe with its pictures' bytes, read in the export's snapshot so they match its rows. */
    private ExportedRecipe toExported(UUID householdId, Recipe recipe) {
        return new ExportedRecipe()
                .id(recipe.id())
                .title(recipe.title())
                .description(recipe.description())
                .servings(recipe.servings())
                .prepMinutes(recipe.prepMinutes())
                .cookMinutes(recipe.cookMinutes())
                .tags(recipe.tags())
                .nutrition(toApiNutrition(recipe.nutrition()))
                .nutritionSource(RecipeApiMapper.toApiSource(recipe.nutritionSource()))
                .ingredients(RecipeApiMapper.toApiIngredients(recipe.ingredients()))
                .steps(recipe.steps().stream()
                        .map(step -> new org.openapitools.model.RecipeStep().instruction(step.instruction()))
                        .toList())
                .optionGroups(recipe.optionGroups().stream()
                        .map(AccountExporter::toExported)
                        .toList())
                .pictures(pictures.list(recipe.id()).stream()
                        .map(picture -> new ExportedRecipePicture()
                                .data(pictures.content(householdId, recipe.id(), picture.id())
                                        .bytes()))
                        .toList())
                .rating(recipe.rating())
                .createdAt(toOffset(recipe.createdAt()))
                .updatedAt(toOffset(recipe.updatedAt()));
    }

    /** A group as the document keeps it: each option's id is its key for the planned meals that picked it. */
    private static RecipeOptionGroupInput toExported(RecipeOptionGroup group) {
        return new RecipeOptionGroupInput()
                .kind(org.openapitools.model.RecipeOptionGroupKind.valueOf(
                        group.kind().name()))
                .name(group.name())
                .options(group.options().stream()
                        .map(option -> new RecipeOptionInput()
                                .id(option.id())
                                .name(option.name())
                                .ingredients(RecipeApiMapper.toApiIngredients(option.ingredients()))
                                .steps(option.steps().stream()
                                        .map(step -> new org.openapitools.model.RecipeOptionStep()
                                                .afterStep(step.afterStep())
                                                .instruction(step.instruction()))
                                        .toList()))
                        .toList());
    }

    private ExportedRecipeCollection toExported(
            UUID householdId, RecipeCollection tab, Set<UUID> ownedIds, Map<UUID, String> librarySlugs) {
        UUID pictureId = tab.pictureId();
        return new ExportedRecipeCollection()
                .name(tab.name())
                .tags(tab.tags())
                .filterTags(tab.filterTags())
                .recipeIds(tab.recipeIds().stream().filter(ownedIds::contains).toList())
                .librarySlugs(tab.recipeIds().stream()
                        .map(librarySlugs::get)
                        .filter(Objects::nonNull)
                        .sorted()
                        .toList())
                .picture(
                        pictureId == null
                                ? null
                                : collections
                                        .picture(householdId, tab.id(), pictureId)
                                        .bytes())
                .isDefault(tab.isDefault() ? true : null)
                .createdAt(toOffset(tab.createdAt()));
    }

    /**
     * A plan's entries. An entry whose recipe is neither owned nor in the
     * library cannot be referenced and is left out; a planned food is an
     * ingredient by slug, own or shared (ADR-0026).
     */
    private static ExportedMealPlan toExported(MealPlan plan, Set<UUID> ownedIds, Map<UUID, String> librarySlugs) {
        return new ExportedMealPlan()
                .startDate(plan.startDate())
                .entries(plan.entries().stream()
                        .filter(entry -> !(entry.item() instanceof PlannedItem.Recipe recipe)
                                || ownedIds.contains(recipe.recipeId())
                                || librarySlugs.containsKey(recipe.recipeId()))
                        .map(entry -> {
                            ExportedPlanEntry exported = new ExportedPlanEntry()
                                    .date(entry.date())
                                    .mealType(org.openapitools.model.MealType.valueOf(
                                            entry.mealType().name()))
                                    .servings(BigDecimal.valueOf(entry.amount()));
                            switch (entry.item()) {
                                case PlannedItem.Recipe recipe ->
                                    exported.recipeId(ownedIds.contains(recipe.recipeId()) ? recipe.recipeId() : null)
                                            .librarySlug(librarySlugs.get(recipe.recipeId()))
                                            .optionIds(entry.options().stream()
                                                    .map(PlannedOption::id)
                                                    .toList());
                                case PlannedItem.Food food ->
                                    exported.food(new PlannedFoodInput()
                                            .catalogSlug(food.catalogSlug())
                                            .unit(food.unit()));
                            }
                            return exported;
                        })
                        .toList());
    }

    private static ExportedPlanNote toExported(PlanNote note) {
        return new ExportedPlanNote()
                .startDate(note.startDate())
                .endDate(note.endDate())
                .text(note.text())
                .createdAt(toOffset(note.createdAt()));
    }

    private static ExportedShoppingList toExported(ShoppingList list) {
        return new ExportedShoppingList()
                .startDate(list.startDate())
                .generatedAt(toOffset(list.generatedAt()))
                .items(list.items().stream()
                        .map(item -> new ExportedShoppingListItem()
                                .name(item.name())
                                .unit(item.unit())
                                .quantity(toBigDecimal(item.quantity()))
                                .category(item.category())
                                .checked(item.checked())
                                .added(item.added() ? true : null)
                                .adjusted(item.adjustment() != null ? true : null)
                                .plannedQuantity(
                                        item.adjustment() == null
                                                ? null
                                                : toBigDecimal(item.adjustment().plannedQuantity()))
                                .removed(item.removed() ? true : null))
                        .toList());
    }

    private static ExportedMealLog toExported(MealLog log, Set<UUID> ownedIds, Map<UUID, String> librarySlugs) {
        UUID recipeId = log.recipeId();
        return new ExportedMealLog()
                .date(log.date())
                .mealType(org.openapitools.model.MealType.valueOf(log.mealType().name()))
                .recipeId(recipeId != null && ownedIds.contains(recipeId) ? recipeId : null)
                .librarySlug(recipeId != null ? librarySlugs.get(recipeId) : null)
                .description(log.description())
                .servings(BigDecimal.valueOf(log.servings()))
                .nutrition(toApiNutrition(log.nutrition()))
                .loggedAt(toOffset(log.loggedAt()));
    }

    private static ExportedFuelProfile toExported(FuelProfile profile) {
        return new ExportedFuelProfile()
                .enabled(profile.enabled())
                .weightKg(BigDecimal.valueOf(profile.weightKg()))
                .sex(org.openapitools.model.FuelSex.valueOf(profile.sex().name()))
                .bodyFatPercent(toBigDecimal(profile.bodyFatPercent()))
                .ftpWatts(profile.ftpWatts())
                .goal(org.openapitools.model.FuelGoal.valueOf(profile.goal().name()))
                .proteinGPerKg(BigDecimal.valueOf(profile.proteinGPerKg()));
    }

    private static ExportedTrainingSession toExported(TrainingSession session) {
        Intensity intensity = session.intensity();
        return new ExportedTrainingSession()
                .date(session.date())
                .kind(org.openapitools.model.TrainingKind.valueOf(session.kind().name()))
                .sport(org.openapitools.model.TrainingSport.valueOf(
                        session.sport().name()))
                .durationMinutes(session.durationMinutes())
                .workKj(toBigDecimal(session.workKj()))
                .intensity(
                        intensity == null ? null : org.openapitools.model.TrainingIntensity.valueOf(intensity.name()));
    }

    private static org.openapitools.model.Nutrition toApiNutrition(Nutrition nutrition) {
        return new org.openapitools.model.Nutrition()
                .calories(toBigDecimal(nutrition.calories()))
                .proteinG(toBigDecimal(nutrition.proteinG()))
                .carbsG(toBigDecimal(nutrition.carbsG()))
                .fatG(toBigDecimal(nutrition.fatG()));
    }

    private static @Nullable BigDecimal toBigDecimal(@Nullable Double value) {
        return value == null ? null : BigDecimal.valueOf(value);
    }

    private static OffsetDateTime toOffset(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
