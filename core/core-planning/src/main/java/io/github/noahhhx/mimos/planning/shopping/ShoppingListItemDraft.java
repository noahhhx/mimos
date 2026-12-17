package io.github.noahhhx.mimos.planning.shopping;

import io.github.noahhhx.mimos.planning.shopping.ShoppingList.Adjustment;
import org.jspecify.annotations.Nullable;

/**
 * A shopping-list item to store; its id and position are assigned when it is
 * saved. Only a generated item ({@code added} false) has an adjustment.
 */
public record ShoppingListItemDraft(
        String name,
        @Nullable String unit,
        @Nullable Double quantity,
        String category,
        boolean checked,
        boolean added,
        @Nullable Adjustment adjustment) {}
