package io.github.noahhhx.mimos.planning.plan;

import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What a plan entry plans (ADR-0026): exactly one of a recipe and a single
 * food. A food is an ingredient by its catalog slug, shared or the owner's
 * own; a null unit counts pieces. A recipe is planned with the ids of the
 * options picked on it (ADR-0045), none for the recipe as written.
 */
public sealed interface PlannedItem {

    record Recipe(UUID recipeId, Set<UUID> optionIds) implements PlannedItem {}

    record Food(String catalogSlug, @Nullable String unit) implements PlannedItem {}
}
