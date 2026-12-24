package io.github.noahhhx.mimos.api.account;

import io.github.noahhhx.mimos.api.household.HouseholdService;
import io.github.noahhhx.mimos.api.identity.IdentityService;
import io.github.noahhhx.mimos.api.identity.UserProfileRecord;
import io.github.noahhhx.mimos.fueling.FuelProfile;
import io.github.noahhhx.mimos.fueling.FuelService;
import io.github.noahhhx.mimos.fueling.Goal;
import io.github.noahhhx.mimos.fueling.Intensity;
import io.github.noahhhx.mimos.fueling.Kind;
import io.github.noahhhx.mimos.fueling.Sex;
import io.github.noahhhx.mimos.fueling.Sport;
import io.github.noahhhx.mimos.fueling.TrainingSessionDraft;
import io.github.noahhhx.mimos.planning.logging.MealLogDraft;
import io.github.noahhhx.mimos.planning.logging.MealLogService;
import io.github.noahhhx.mimos.planning.plan.MealPlanService;
import io.github.noahhhx.mimos.planning.plan.MealType;
import io.github.noahhhx.mimos.planning.plan.PlanNoteService;
import io.github.noahhhx.mimos.planning.plan.PlannedItem;
import io.github.noahhhx.mimos.planning.shopping.ShoppingList;
import io.github.noahhhx.mimos.planning.shopping.ShoppingListItemDraft;
import io.github.noahhhx.mimos.planning.shopping.ShoppingListService;
import io.github.noahhhx.mimos.recipes.collection.RecipeCollection;
import io.github.noahhhx.mimos.recipes.collection.RecipeCollectionDraft;
import io.github.noahhhx.mimos.recipes.collection.RecipeCollectionService;
import io.github.noahhhx.mimos.recipes.recipe.Ingredient;
import io.github.noahhhx.mimos.recipes.recipe.IngredientDraft;
import io.github.noahhhx.mimos.recipes.recipe.IngredientService;
import io.github.noahhhx.mimos.recipes.recipe.LinkRemap;
import io.github.noahhhx.mimos.recipes.recipe.Nutrition;
import io.github.noahhhx.mimos.recipes.recipe.NutritionBasis;
import io.github.noahhhx.mimos.recipes.recipe.NutritionSource;
import io.github.noahhhx.mimos.recipes.recipe.OptionGroupKind;
import io.github.noahhhx.mimos.recipes.recipe.Recipe;
import io.github.noahhhx.mimos.recipes.recipe.RecipeDraft;
import io.github.noahhhx.mimos.recipes.recipe.RecipeOption;
import io.github.noahhhx.mimos.recipes.recipe.RecipeOptionDraft;
import io.github.noahhhx.mimos.recipes.recipe.RecipeOptionGroup;
import io.github.noahhhx.mimos.recipes.recipe.RecipeOptionGroupDraft;
import io.github.noahhhx.mimos.recipes.recipe.RecipeOptionStep;
import io.github.noahhhx.mimos.recipes.recipe.RecipePictureService;
import io.github.noahhhx.mimos.recipes.recipe.RecipeService;
import io.github.noahhhx.mimos.recipes.recipe.RecipeStep;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;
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
import org.openapitools.model.ExportedShoppingList;
import org.openapitools.model.ExportedShoppingListItem;
import org.openapitools.model.ExportedTrainingSession;
import org.openapitools.model.ImportReport;
import org.openapitools.model.IngredientQuantity;
import org.openapitools.model.PlannedFoodInput;
import org.openapitools.model.RecipeOptionGroupInput;
import org.openapitools.model.RecipeOptionInput;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Restores an account export into an empty account (ADR-0011): upgrades
 * the document to the current format version, then writes every item
 * through the core modules' public services, so imported data obeys the
 * same rules as data entered through the API. All or nothing: any invalid
 * item is a 400 naming it, and nothing is written.
 */
@Service
public class AccountImporter {

    /** A failure message that already starts with a path, like {@code entries[0]: ...}. */
    private static final Pattern NESTED_PATH = Pattern.compile("[A-Za-z]+\\[\\d+]");

    private final ObjectMapper objectMapper;
    private final IdentityService identity;
    private final HouseholdService households;
    private final RecipeService recipes;
    private final RecipePictureService pictures;
    private final RecipeCollectionService collections;
    private final IngredientService ingredients;
    private final MealPlanService mealPlans;
    private final PlanNoteService planNotes;
    private final ShoppingListService shoppingLists;
    private final MealLogService mealLogs;
    private final FuelService fuel;
    private final ExportUpgrader upgrader = ExportUpgrader.standard();

    public AccountImporter(
            ObjectMapper objectMapper,
            IdentityService identity,
            HouseholdService households,
            RecipeService recipes,
            RecipePictureService pictures,
            RecipeCollectionService collections,
            IngredientService ingredients,
            MealPlanService mealPlans,
            PlanNoteService planNotes,
            ShoppingListService shoppingLists,
            MealLogService mealLogs,
            FuelService fuel) {
        this.objectMapper = objectMapper;
        this.identity = identity;
        this.households = households;
        this.recipes = recipes;
        this.pictures = pictures;
        this.collections = collections;
        this.ingredients = ingredients;
        this.mealPlans = mealPlans;
        this.planNotes = planNotes;
        this.shoppingLists = shoppingLists;
        this.mealLogs = mealLogs;
        this.fuel = fuel;
    }

    /**
     * Imports the document into the importer's account, which must be an
     * empty household of one. Every planned meal becomes the importer's
     * alone, as an export holds only the meals its exporter ate.
     */
    @Transactional
    public ImportReport importInto(UserProfileRecord importer, JsonNode body) {
        ExportUpgrader.Upgraded upgraded = upgrader.upgrade(body);
        AccountExport document = bind(upgraded.document());

        UUID householdId = importer.householdId();
        identity.lockHousehold(householdId);
        if (households.isShared(householdId)) {
            throw new AccountNotEmptyException("Import needs an account of your own, and you share a household."
                    + " Leave it first, or import into a new account.");
        }
        if (recipes.hasOwned(householdId)
                || ingredients.hasOwned(householdId)
                || collections.hasOwned(householdId)
                || mealPlans.hasEntries(householdId)
                || planNotes.hasAny(householdId)
                || shoppingLists.hasItems(householdId)
                || mealLogs.hasLogs(importer.id())
                || fuel.hasData(importer.id())) {
            throw new AccountNotEmptyException("Import needs an empty account. This one has recipes,"
                    + " tabs, ingredients, planned meals, plan notes, shopping lists, logged meals, fuel settings, or training."
                    + " Import into a new account.");
        }

        Run run = new Run(importer);
        run.importIngredients(present(document.getIngredients(), "ingredients"));
        run.importRecipes(present(document.getRecipes(), "recipes"));
        run.importCollections(present(document.getRecipeCollections(), "recipeCollections"));
        run.importPlans(present(document.getMealPlans(), "mealPlans"));
        // Version 10 and earlier have no notes, and the upgrade step leaves the section out.
        List<ExportedPlanNote> notes = document.getPlanNotes();
        run.importPlanNotes(notes == null ? List.of() : notes);
        run.importShoppingLists(present(document.getShoppingLists(), "shoppingLists"));
        run.importLogs(present(document.getMealLogs(), "mealLogs"));
        run.importFuel(document.getFuelProfile(), present(document.getTrainingSessions(), "trainingSessions"));
        return new ImportReport()
                .sourceVersion(upgraded.sourceVersion())
                .recipes(run.links.recipeCount())
                .recipeCollections(run.tabs)
                .plannedMeals(run.plannedMeals)
                .shoppingLists(run.lists)
                .mealLogs(run.logs)
                .fuelProfile(run.fuelProfile)
                .trainingSessions(run.trainingSessions)
                .warnings(run.warnings());
    }

    private AccountExport bind(JsonNode document) {
        try {
            return objectMapper.treeToValue(document, AccountExport.class);
        } catch (JacksonException exception) {
            throw new IllegalArgumentException(
                    "The export is malformed at " + path(exception) + ": a value has the wrong type or is not allowed.",
                    exception);
        }
    }

    /** The JSON path of a binding failure, as {@code recipes[2].servings}. */
    private static String path(JacksonException exception) {
        StringBuilder path = new StringBuilder();
        for (JacksonException.Reference reference : exception.getPath()) {
            if (reference.getPropertyName() != null) {
                path.append(path.isEmpty() ? "" : ".").append(reference.getPropertyName());
            } else if (reference.getIndex() >= 0) {
                path.append('[').append(reference.getIndex()).append(']');
            }
        }
        return path.isEmpty() ? "the top level" : path.toString();
    }

    /** One import: the id mapping and what had to be left behind. */
    private final class Run {

        private final UUID household;
        private final UUID profile;
        /** What the export's recipes and ingredients were imported as. */
        private final LinkRemap links = new LinkRemap();
        /** Library slugs resolved so far; empty when the slug is not in this library. */
        private final Map<String, Optional<UUID>> librarySlugs = new HashMap<>();

        /** What the export's options (by their id in the document) were imported as. */
        private final Map<UUID, UUID> options = new HashMap<>();

        private final Set<UUID> documentOptionIds = new HashSet<>();

        private final Map<String, MissingLibraryRecipe> missingSlugs = new LinkedHashMap<>();
        /** Catalog slugs not in this instance's catalog, and the recipes that linked them. */
        private final Map<String, Set<String>> missingCatalogSlugs = new LinkedHashMap<>();
        /** Ingredient slugs this instance lacks, and how many planned foods were skipped for each. */
        private final Map<String, Integer> missingFoodSlugs = new LinkedHashMap<>();

        private int tabs;
        private boolean defaultCollection;
        private int plannedMeals;
        private int lists;
        private int logs;
        private boolean fuelProfile;
        private int trainingSessions;

        Run(UserProfileRecord importer) {
            this.household = importer.householdId();
            this.profile = importer.id();
        }

        void importIngredients(List<ExportedIngredient> exported) {
            eachAt("ingredients", exported, ingredient -> {
                String exportedSlug = present(ingredient.getSlug(), "slug");
                if (links.hasIngredient(exportedSlug)) {
                    throw new IllegalArgumentException("slug " + exportedSlug + " is used by another ingredient");
                }
                links.ingredient(
                        exportedSlug,
                        ingredients
                                .create(
                                        household,
                                        new IngredientDraft(
                                                present(ingredient.getName(), "name"),
                                                NutritionBasis.valueOf(present(ingredient.getBasis(), "basis")
                                                        .name()),
                                                fromApiNutrition(present(ingredient.getNutrition(), "nutrition"))))
                                .slug());
            });
        }

        /** Restores each recipe after the recipes its lines link to, so every link has a recipe to point at. */
        void importRecipes(List<ExportedRecipe> exported) {
            Map<UUID, Integer> positions = new HashMap<>();
            eachAt("recipes", exported, recipe -> {
                UUID exportedId = present(recipe.getId(), "id");
                if (positions.containsKey(exportedId)) {
                    throw new IllegalArgumentException("id " + exportedId + " is used by another recipe");
                }
                positions.put(exportedId, positions.size());
            });
            for (int index : new LinkedFirst(exported, positions).order()) {
                ExportedRecipe recipe = exported.get(index);
                at("recipes[" + index + "]", () -> importRecipe(recipe));
            }
        }

        private void importRecipe(ExportedRecipe recipe) {
            UUID exportedId = present(recipe.getId(), "id");
            List<Ingredient> lines = relinked(present(recipe.getIngredients(), "ingredients"));
            List<Ingredient> linkable = withoutUnknownIngredients(recipe.getTitle(), lines);
            NutritionSource source = NutritionSource.valueOf(
                    present(recipe.getNutritionSource(), "nutritionSource").name());
            // A calculated recipe that lost a link keeps the nutrition it was exported with.
            if (unlinkedCount(linkable) > unlinkedCount(lines)) {
                source = NutritionSource.MANUAL;
            }
            // The options' ids in the document, in the order of the options they become.
            List<UUID> optionKeys = new ArrayList<>();
            Recipe restored = recipes.restore(
                    household,
                    profile,
                    new RecipeDraft(
                            recipe.getTitle(),
                            recipe.getDescription(),
                            present(recipe.getServings(), "servings"),
                            recipe.getPrepMinutes(),
                            recipe.getCookMinutes(),
                            present(recipe.getTags(), "tags"),
                            fromApiNutrition(present(recipe.getNutrition(), "nutrition")),
                            source,
                            linkable,
                            present(recipe.getSteps(), "steps").stream()
                                    .map(step ->
                                            new RecipeStep(present(step, "step").getInstruction()))
                                    .toList(),
                            optionGroupsOf(recipe, optionKeys)),
                    present(recipe.getCreatedAt(), "createdAt").toInstant(),
                    present(recipe.getUpdatedAt(), "updatedAt").toInstant());
            Iterator<UUID> keys = optionKeys.iterator();
            for (RecipeOptionGroup group : restored.optionGroups()) {
                for (RecipeOption option : group.options()) {
                    UUID key = keys.next();
                    if (key != null) {
                        options.put(key, option.id());
                    }
                }
            }
            links.recipe(exportedId, restored.id());
            Integer rating = recipe.getRating();
            if (rating != null) {
                at("rating", () -> recipes.rate(household, restored.id(), rating));
            }
            // Through the upload's own checks, so an import has no second way to make a picture.
            eachAt(
                    "pictures",
                    present(recipe.getPictures(), "pictures"),
                    picture -> pictures.add(household, restored.id(), present(picture.getData(), "data")));
        }

        private List<Ingredient> relinked(List<IngredientQuantity> exported) {
            return links.relink(exported.stream()
                    .map(ingredient -> new Ingredient(
                            fromBigDecimal(present(ingredient, "ingredient").getQuantity()),
                            ingredient.getUnit(),
                            ingredient.getName(),
                            ingredient.getNote(),
                            ingredient.getCatalogSlug(),
                            ingredient.getRecipeId()))
                    .toList());
        }

        /**
         * The recipe's options as drafts, new ones: their lines linked as the
         * recipe's are, their ids in the document noted in {@code keys} (null
         * for an option without one), and an id used twice a 400.
         */
        private List<RecipeOptionGroupDraft> optionGroupsOf(ExportedRecipe recipe, List<UUID> keys) {
            List<RecipeOptionGroupDraft> groups = new ArrayList<>();
            List<RecipeOptionGroupInput> exported = recipe.getOptionGroups();
            eachAt("optionGroups", exported == null ? List.of() : exported, group -> {
                List<RecipeOptionDraft> drafts = new ArrayList<>();
                eachAt("options", present(group.getOptions(), "options"), option -> {
                    UUID key = option.getId();
                    if (key != null && !documentOptionIds.add(key)) {
                        throw new IllegalArgumentException("id " + key + " is used by another option");
                    }
                    keys.add(key);
                    drafts.add(new RecipeOptionDraft(
                            null,
                            present(option.getName(), "name"),
                            withoutUnknownIngredients(
                                    recipe.getTitle(), relinked(present(option.getIngredients(), "ingredients"))),
                            present(option.getSteps(), "steps").stream()
                                    .map(step -> new RecipeOptionStep(
                                            present(present(step, "step").getAfterStep(), "afterStep"),
                                            present(step.getInstruction(), "instruction")))
                                    .toList()));
                });
                groups.add(new RecipeOptionGroupDraft(
                        OptionGroupKind.valueOf(present(group.getKind(), "kind").name()), group.getName(), drafts));
            });
            return groups;
        }

        void importCollections(List<ExportedRecipeCollection> exported) {
            eachAt("recipeCollections", exported, tab -> {
                List<UUID> picks = new ArrayList<>();
                present(tab.getRecipeIds(), "recipeIds").forEach(id -> picks.add(imported(present(id, "recipeId"))));
                for (String slug : present(tab.getLibrarySlugs(), "librarySlugs")) {
                    Optional<UUID> library = library(present(slug, "librarySlug"));
                    library.ifPresentOrElse(picks::add, () -> missing(slug).tabsKeptWithout++);
                }
                RecipeCollection restored = collections.restore(
                        household,
                        profile,
                        new RecipeCollectionDraft(
                                present(tab.getName(), "name"),
                                present(tab.getTags(), "tags"),
                                tab.getFilterTags() == null ? List.of() : tab.getFilterTags(),
                                picks),
                        present(tab.getCreatedAt(), "createdAt").toInstant());
                byte[] picture = tab.getPicture();
                if (picture != null) {
                    at("picture", () -> collections.setPicture(household, profile, restored.id(), picture));
                }
                if (Boolean.TRUE.equals(tab.getIsDefault())) {
                    if (defaultCollection) {
                        throw new IllegalArgumentException("isDefault: another tab is already the default");
                    }
                    defaultCollection = true;
                    collections.setDefault(household, profile, restored.id());
                }
                tabs++;
            });
        }

        void importPlans(List<ExportedMealPlan> exported) {
            eachAt("mealPlans", exported, plan -> {
                LocalDate startDate = present(plan.getStartDate(), "startDate");
                eachAt("entries", present(plan.getEntries(), "entries"), entry -> {
                    PlannedItem item = resolvePlanned(entry);
                    if (item == null) {
                        return;
                    }
                    mealPlans.addEntry(
                            household,
                            Set.of(profile),
                            startDate,
                            present(entry.getDate(), "date"),
                            MealType.valueOf(
                                    present(entry.getMealType(), "mealType").name()),
                            item,
                            present(entry.getServings(), "servings").doubleValue());
                    plannedMeals++;
                });
            });
        }

        void importPlanNotes(List<ExportedPlanNote> exported) {
            eachAt("planNotes", exported, note -> {
                planNotes.restore(
                        household,
                        present(note.getText(), "text"),
                        present(note.getStartDate(), "startDate"),
                        present(note.getEndDate(), "endDate"),
                        present(note.getCreatedAt(), "createdAt").toInstant());
            });
        }

        void importShoppingLists(List<ExportedShoppingList> exported) {
            Set<LocalDate> weeks = new HashSet<>();
            eachAt("shoppingLists", exported, list -> {
                LocalDate startDate = present(list.getStartDate(), "startDate");
                if (!weeks.add(startDate)) {
                    throw new IllegalArgumentException("another list is for the same week, " + startDate);
                }
                List<ShoppingListItemDraft> items = new ArrayList<>();
                eachAt("items", present(list.getItems(), "items"), item -> items.add(toItemDraft(item)));
                shoppingLists.restore(
                        household,
                        startDate,
                        present(list.getGeneratedAt(), "generatedAt").toInstant(),
                        items);
                lists++;
            });
        }

        void importLogs(List<ExportedMealLog> exported) {
            eachAt("mealLogs", exported, log -> {
                mealLogs.restore(
                        profile,
                        household,
                        new MealLogDraft(
                                present(log.getDate(), "date"),
                                MealType.valueOf(
                                        present(log.getMealType(), "mealType").name()),
                                resolveLogged(log),
                                Set.of(),
                                present(log.getServings(), "servings").doubleValue(),
                                present(log.getDescription(), "description"),
                                fromApiNutrition(present(log.getNutrition(), "nutrition"))),
                        present(log.getLoggedAt(), "loggedAt").toInstant());
                logs++;
            });
        }

        void importFuel(@Nullable ExportedFuelProfile exported, List<ExportedTrainingSession> sessions) {
            if (exported != null) {
                at(
                        "fuelProfile",
                        () -> fuel.saveProfile(new FuelProfile(
                                profile,
                                present(exported.getEnabled(), "enabled"),
                                present(exported.getWeightKg(), "weightKg").doubleValue(),
                                Sex.valueOf(present(exported.getSex(), "sex").name()),
                                fromBigDecimal(exported.getBodyFatPercent()),
                                exported.getFtpWatts(),
                                Goal.valueOf(present(exported.getGoal(), "goal").name()),
                                present(exported.getProteinGPerKg(), "proteinGPerKg")
                                        .doubleValue())));
                fuelProfile = true;
            }
            eachAt("trainingSessions", sessions, session -> {
                fuel.addManual(
                        profile,
                        new TrainingSessionDraft(
                                present(session.getDate(), "date"),
                                Kind.valueOf(present(session.getKind(), "kind").name()),
                                Sport.valueOf(
                                        present(session.getSport(), "sport").name()),
                                present(session.getDurationMinutes(), "durationMinutes"),
                                fromBigDecimal(session.getWorkKj()),
                                Intensity.valueOf(present(session.getIntensity(), "intensity")
                                        .name())));
                trainingSessions++;
            });
        }

        /** The planned meal's recipe here, or null when its library recipe is not in this library. */
        /** What the entry plans here, or null when this instance lacks the library recipe or ingredient. */
        private @Nullable PlannedItem resolvePlanned(ExportedPlanEntry entry) {
            UUID recipeId = entry.getRecipeId();
            String slug = entry.getLibrarySlug();
            PlannedFoodInput food = entry.getFood();
            if ((recipeId == null ? 0 : 1) + (slug == null ? 0 : 1) + (food == null ? 0 : 1) != 1) {
                throw new IllegalArgumentException(
                        "a planned meal needs exactly one of recipeId, librarySlug, and food");
            }
            List<UUID> optionKeys = entry.getOptionIds() == null ? List.of() : entry.getOptionIds();
            if (recipeId != null) {
                return new PlannedItem.Recipe(imported(recipeId), importedOptions(optionKeys));
            }
            if (food != null) {
                if (!optionKeys.isEmpty()) {
                    throw new IllegalArgumentException("optionIds: a planned food has no options");
                }
                return resolveFood(food);
            }
            String librarySlug = present(slug, "librarySlug");
            Optional<UUID> library = library(librarySlug);
            if (library.isEmpty()) {
                missing(librarySlug).plannedMealsSkipped++;
            }
            return library.map(id -> new PlannedItem.Recipe(id, importedOptions(optionKeys)))
                    .orElse(null);
        }

        private @Nullable PlannedItem resolveFood(PlannedFoodInput food) {
            String exported = present(food.getCatalogSlug(), "catalogSlug");
            String own = links.ingredient(exported);
            if (own != null) {
                return new PlannedItem.Food(own, food.getUnit());
            }
            if (ingredients.findVisibleBySlugs(household, List.of(exported)).containsKey(exported)) {
                return new PlannedItem.Food(exported, food.getUnit());
            }
            missingFoodSlugs.merge(exported, 1, Integer::sum);
            return null;
        }

        /** The logged meal's recipe here, if it had one that still exists. */
        private @Nullable UUID resolveLogged(ExportedMealLog log) {
            UUID recipeId = log.getRecipeId();
            String slug = log.getLibrarySlug();
            if (recipeId != null && slug != null) {
                throw new IllegalArgumentException("a logged meal has at most one of recipeId and librarySlug");
            }
            if (recipeId != null) {
                return imported(recipeId);
            }
            if (slug == null) {
                return null;
            }
            Optional<UUID> library = library(slug);
            if (library.isEmpty()) {
                missing(slug).loggedMealsUnlinked++;
            }
            return library.orElse(null);
        }

        /** The options a planned meal's document ids became; one that is not an option of the export is a 400. */
        private Set<UUID> importedOptions(List<UUID> keys) {
            Set<UUID> imported = new LinkedHashSet<>();
            for (int i = 0; i < keys.size(); i++) {
                UUID key = present(keys.get(i), "optionIds[" + i + "]");
                UUID id = options.get(key);
                if (id == null) {
                    throw new IllegalArgumentException(
                            "optionIds[" + i + "]: " + key + " is not one of the export's options");
                }
                imported.add(id);
            }
            return imported;
        }

        private UUID imported(UUID exportedId) {
            UUID id = links.recipe(exportedId);
            if (id == null) {
                throw new IllegalArgumentException("recipeId " + exportedId + " is not one of the export's recipes");
            }
            return id;
        }

        /** The lines with links this instance's catalog cannot resolve dropped, and the recipes that lost one noted. */
        private List<Ingredient> withoutUnknownIngredients(String recipeTitle, List<Ingredient> lines) {
            Set<String> slugs = new HashSet<>();
            lines.forEach(line -> {
                if (line.catalogSlug() != null) {
                    slugs.add(line.catalogSlug());
                }
            });
            Set<String> known = ingredients.findVisibleBySlugs(household, slugs).keySet();
            return lines.stream()
                    .map(line -> {
                        String slug = line.catalogSlug();
                        if (slug == null || known.contains(slug)) {
                            return line;
                        }
                        missingCatalogSlugs
                                .computeIfAbsent(slug, key -> new LinkedHashSet<>())
                                .add(recipeTitle);
                        return new Ingredient(
                                line.quantity(), line.unit(), line.name(), line.note(), null, line.recipeId());
                    })
                    .toList();
        }

        private static long unlinkedCount(List<Ingredient> lines) {
            return lines.stream().filter(line -> line.catalogSlug() == null).count();
        }

        private Optional<UUID> library(String slug) {
            return librarySlugs.computeIfAbsent(
                    slug, key -> recipes.findBySlug(key).map(Recipe::id));
        }

        private MissingLibraryRecipe missing(String slug) {
            return missingSlugs.computeIfAbsent(slug, key -> new MissingLibraryRecipe());
        }

        List<String> warnings() {
            List<String> warnings = new ArrayList<>();
            missingSlugs.forEach((slug, counts) -> {
                List<String> effects = new ArrayList<>();
                if (counts.plannedMealsSkipped > 0) {
                    effects.add(count(counts.plannedMealsSkipped, "planned meal") + " skipped");
                }
                if (counts.loggedMealsUnlinked > 0) {
                    effects.add(count(counts.loggedMealsUnlinked, "logged meal") + " kept without the recipe link");
                }
                if (counts.tabsKeptWithout > 0) {
                    effects.add(count(counts.tabsKeptWithout, "tab") + " kept without it");
                }
                warnings.add("Library recipe \"" + slug + "\" is not in this server's library: "
                        + String.join(", ", effects) + ".");
            });
            missingCatalogSlugs.forEach((slug, recipeTitles) -> warnings.add("Ingredient \"" + slug
                    + "\" is not in this server's catalog, so it no longer counts toward nutrition in "
                    + String.join(
                            ", ",
                            recipeTitles.stream()
                                    .map(title -> "\"" + title + "\"")
                                    .toList())
                    + ", which keep the nutrition they were exported with."));
            missingFoodSlugs.forEach((slug, skipped) -> warnings.add("Ingredient \"" + slug
                    + "\" is not in this server's catalog: " + count(skipped, "planned food") + " skipped."));
            return warnings;
        }
    }

    /**
     * The document's recipes in an order that puts each after the recipes
     * its lines link to (ADR-0018). A link to an id that is not one of the
     * document's recipes, or a recipe that uses itself through its links,
     * is a 400 naming where.
     */
    private static final class LinkedFirst {

        private final List<ExportedRecipe> recipes;
        private final Map<UUID, Integer> positions;
        private final List<Integer> order = new ArrayList<>();
        private final Set<Integer> placing = new HashSet<>();
        private final Set<Integer> placed = new HashSet<>();

        LinkedFirst(List<ExportedRecipe> recipes, Map<UUID, Integer> positions) {
            this.recipes = recipes;
            this.positions = positions;
        }

        List<Integer> order() {
            for (int index = 0; index < recipes.size(); index++) {
                place(index);
            }
            return order;
        }

        /** Places the recipes the lines link first; a link to a recipe the document lacks is a 400 naming the line. */
        private void checkLinks(String where, @Nullable List<IngredientQuantity> lines) {
            List<IngredientQuantity> checked = lines == null ? List.of() : lines;
            for (int line = 0; line < checked.size(); line++) {
                IngredientQuantity ingredient = checked.get(line);
                UUID linked = ingredient == null ? null : ingredient.getRecipeId();
                if (linked == null) {
                    continue;
                }
                Integer position = positions.get(linked);
                if (position == null) {
                    throw new IllegalArgumentException(
                            where + "[" + line + "]: recipeId " + linked + " is not one of the export's recipes");
                }
                place(position);
            }
        }

        private void place(int index) {
            if (placed.contains(index)) {
                return;
            }
            String at = "recipes[" + index + "]";
            ExportedRecipe recipe = recipes.get(index);
            if (!placing.add(index)) {
                throw new IllegalArgumentException(at + ": \"" + recipe.getTitle()
                        + "\" uses itself as an ingredient, directly or through other recipes");
            }
            checkLinks(at + ".ingredients", recipe.getIngredients());
            List<RecipeOptionGroupInput> groups =
                    recipe.getOptionGroups() == null ? List.of() : recipe.getOptionGroups();
            for (int g = 0; g < groups.size(); g++) {
                List<RecipeOptionInput> options =
                        groups.get(g) == null || groups.get(g).getOptions() == null
                                ? List.of()
                                : groups.get(g).getOptions();
                for (int o = 0; o < options.size(); o++) {
                    RecipeOptionInput option = options.get(o);
                    if (option != null) {
                        checkLinks(
                                at + ".optionGroups[" + g + "].options[" + o + "].ingredients",
                                option.getIngredients());
                    }
                }
            }
            placing.remove(index);
            placed.add(index);
            order.add(index);
        }
    }

    private static ShoppingListItemDraft toItemDraft(ExportedShoppingListItem item) {
        return new ShoppingListItemDraft(
                present(item.getName(), "name"),
                item.getUnit(),
                fromBigDecimal(item.getQuantity()),
                present(item.getCategory(), "category"),
                present(item.getChecked(), "checked"),
                Boolean.TRUE.equals(item.getAdded()),
                Boolean.TRUE.equals(item.getAdjusted()) || Boolean.TRUE.equals(item.getRemoved())
                        ? new ShoppingList.Adjustment(
                                fromBigDecimal(item.getPlannedQuantity()), Boolean.TRUE.equals(item.getRemoved()))
                        : null);
    }

    /**
     * Applies the action to each element, prefixing any validation failure
     * with where it happened ({@code mealPlans[2].entries[0]: ...}).
     */
    private static <T> void eachAt(String field, List<T> elements, Consumer<T> action) {
        for (int i = 0; i < elements.size(); i++) {
            String at = field + "[" + i + "]";
            T element = elements.get(i);
            if (element == null) {
                throw new IllegalArgumentException(at + " is missing");
            }
            at(at, () -> action.accept(element));
        }
    }

    /** Runs the action, prefixing any validation failure with {@code path}. */
    private static void at(String path, Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException | NoSuchElementException exception) {
            String message = String.valueOf(exception.getMessage());
            String separator = NESTED_PATH.matcher(message).lookingAt() ? "." : ": ";
            throw new IllegalArgumentException(path + separator + message, exception);
        }
    }

    private static final class MissingLibraryRecipe {
        private int plannedMealsSkipped;
        private int loggedMealsUnlinked;
        private int tabsKeptWithout;
    }

    /** A required value the document left out (or set to null). */
    private static <T> T present(@Nullable T value, String field) {
        if (value == null) {
            throw new IllegalArgumentException(field + " is missing");
        }
        return value;
    }

    private static String count(int count, String noun) {
        return count + " " + noun + (count == 1 ? "" : "s");
    }

    private static Nutrition fromApiNutrition(org.openapitools.model.Nutrition nutrition) {
        return new Nutrition(
                fromBigDecimal(nutrition.getCalories()),
                fromBigDecimal(nutrition.getProteinG()),
                fromBigDecimal(nutrition.getCarbsG()),
                fromBigDecimal(nutrition.getFatG()));
    }

    private static @Nullable Double fromBigDecimal(@Nullable BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }
}
