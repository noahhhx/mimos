package io.github.noahhhx.mimos.api.account;

import java.util.List;
import java.util.function.UnaryOperator;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Brings an account export of any supported format version up to the
 * current one (ADR-0011). Each step turns version N into N + 1 on the raw
 * JSON tree, before anything is bound to the current model, so an old
 * document is upgraded rather than misread.
 *
 * <p>Changing the export's shape means: append a step here (the current
 * version follows from the number of steps), update {@code AccountExport}
 * in the OpenAPI contract, and add a frozen {@code export/v<N>.json}
 * fixture. Never edit or remove a step, or old exports stop importing.
 */
public final class ExportUpgrader {

    public static final String FORMAT = "mimos.export";

    /** {@code STEPS.get(i)} upgrades version {@code i + 1} to {@code i + 2}. */
    private static final List<UnaryOperator<ObjectNode>> STEPS = List.of(
            ExportUpgrader::markNutritionManual,
            ExportUpgrader::allowRecipeLinks,
            ExportUpgrader::keepOnlyOwnMeals,
            ExportUpgrader::addTraining,
            ExportUpgrader::addRecipePictures,
            ExportUpgrader::allowPlannedFoods,
            ExportUpgrader::allowAddedShoppingItems,
            ExportUpgrader::allowRecipeRatings,
            ExportUpgrader::addRecipeCollections,
            ExportUpgrader::allowPlanNotes,
            ExportUpgrader::allowItemAdjustments,
            ExportUpgrader::allowRecipeOptions);

    /** The version this instance exports. */
    public static final int CURRENT_VERSION = STEPS.size() + 1;

    private final List<UnaryOperator<ObjectNode>> steps;

    ExportUpgrader(List<UnaryOperator<ObjectNode>> steps) {
        this.steps = List.copyOf(steps);
    }

    /** The upgrader with every step this instance knows. */
    public static ExportUpgrader standard() {
        return new ExportUpgrader(STEPS);
    }

    int currentVersion() {
        return steps.size() + 1;
    }

    /** Checks the document is a supported export and upgrades a copy of it to the current version. */
    public Upgraded upgrade(JsonNode document) {
        if (!(document instanceof ObjectNode exported)
                || !document.path("format").isString()
                || !FORMAT.equals(document.path("format").asString())) {
            throw new IllegalArgumentException("Not a Mimos export: \"format\" must be \"" + FORMAT + "\".");
        }
        JsonNode versionNode = exported.path("version");
        if (!versionNode.isIntegralNumber() || !versionNode.canConvertToInt() || versionNode.asInt() < 1) {
            throw new IllegalArgumentException("The export has no valid format version.");
        }
        int version = versionNode.asInt();
        if (version > currentVersion()) {
            throw new IllegalArgumentException("This export is from a newer Mimos (format version "
                    + version + "). This server reads up to " + currentVersion()
                    + ". Update Mimos, then import again.");
        }
        ObjectNode upgraded = exported.deepCopy();
        for (int from = version; from < currentVersion(); from++) {
            upgraded = steps.get(from - 1).apply(upgraded);
            upgraded.put("version", from + 1);
        }
        return new Upgraded(version, upgraded);
    }

    /**
     * Version 2 (ADR-0015, ADR-0016): every recipe says where its nutrition
     * comes from, and all version 1 nutrition was typed; the user's own
     * ingredients get a section, empty before they existed.
     */
    private static ObjectNode markNutritionManual(ObjectNode document) {
        document.putArray("ingredients");
        document.path("recipes").forEach(recipe -> {
            if (recipe instanceof ObjectNode exported) {
                exported.put("nutritionSource", "MANUAL");
            }
        });
        return document;
    }

    /**
     * Version 3 (ADR-0018): an ingredient line may link another recipe in
     * the document by its {@code id}. Version 2 had no such links, so its
     * data comes through unchanged.
     */
    private static ObjectNode allowRecipeLinks(ObjectNode document) {
        return document;
    }

    /**
     * Version 4 (ADR-0019): the plans hold only the meals the exporter
     * eats, since a household's other members plan meals too. Every
     * version 3 entry was the exporter's, so its data comes through
     * unchanged.
     */
    private static ObjectNode keepOnlyOwnMeals(ObjectNode document) {
        return document;
    }

    /**
     * Version 5 (ADR-0022): the exporter's fuel profile, absent when they
     * have none, and the training sessions they entered by hand. Version 4
     * had neither, so it gets an empty sessions section and no profile.
     */
    private static ObjectNode addTraining(ObjectNode document) {
        document.putArray("trainingSessions");
        return document;
    }

    /**
     * Version 6 (ADR-0023): every recipe carries its pictures, base64. Version
     * 5 had none, so each recipe gets an empty list.
     */
    private static ObjectNode addRecipePictures(ObjectNode document) {
        document.path("recipes").forEach(recipe -> {
            if (recipe instanceof ObjectNode exported) {
                exported.putArray("pictures");
            }
        });
        return document;
    }

    /**
     * Version 7 (ADR-0026): a plan entry may plan a food, an ingredient by
     * slug, instead of a recipe. Version 6 had none, so its data comes
     * through unchanged.
     */
    private static ObjectNode allowPlannedFoods(ObjectNode document) {
        return document;
    }

    /**
     * Version 8 (ADR-0027): a shopping-list item may be marked {@code added},
     * put on the list by hand. Version 7 had none, and an item without the
     * flag is generated, so its data comes through unchanged.
     */
    private static ObjectNode allowAddedShoppingItems(ObjectNode document) {
        return document;
    }

    /**
     * Version 9 (ADR-0035): a recipe may carry its household's {@code rating},
     * 1 to 5. Version 8 had none, and a recipe without one is unrated, so its
     * data comes through unchanged.
     */
    private static ObjectNode allowRecipeRatings(ObjectNode document) {
        return document;
    }

    private static ObjectNode addRecipeCollections(ObjectNode document) {
        document.putArray("recipeCollections");
        return document;
    }

    /**
     * Version 11 (ADR-0038): the household's {@code planNotes}. Version 10
     * had none, and a document without the section has no notes, so its data
     * comes through unchanged. A tab's optional {@code filterTags} (ADR-0036)
     * joined this version before its release; a tab without it shows every tag.
     */
    private static ObjectNode allowPlanNotes(ObjectNode document) {
        return document;
    }

    /**
     * Version 12 (ADR-0042): a generated shopping-list item may be
     * {@code adjusted} (its amount changed) or {@code removed}. Version 11
     * had neither, and an item without the flags is as the plan made it, so
     * its data comes through unchanged.
     */
    private static ObjectNode allowItemAdjustments(ObjectNode document) {
        return document;
    }

    /**
     * Version 13 (ADR-0045): a recipe may have {@code optionGroups}, their
     * options each with an {@code id} that planned meals name in
     * {@code optionIds}. Version 12 had none, and a recipe or meal without them
     * has no options, so its data comes through unchanged.
     */
    private static ObjectNode allowRecipeOptions(ObjectNode document) {
        return document;
    }

    /** A document at the current version, and the version it was exported in. */
    public record Upgraded(int sourceVersion, ObjectNode document) {}
}
