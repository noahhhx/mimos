package io.github.noahhhx.mimos.planning.shopping;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A week's shopping list: aggregated items grouped by aisle category. The
 * {@code items} are the ones on the list; the {@code removedItems} are the
 * planned ones a person removed (ADR-0042), which can be put back. A list
 * read for the export holds every row in {@code items}, removed ones
 * included, and no {@code removedItems}.
 */
public record ShoppingList(
        UUID id,
        LocalDate startDate,
        Instant generatedAt,
        List<ShoppingListItem> items,
        List<ShoppingListItem> removedItems) {

    /**
     * A person's change to a generated line (ADR-0042): its amount was
     * changed, or the line was {@code removed}. {@code plannedQuantity} is
     * what the plan said for the line then (null: unmeasured), so
     * regeneration keeps the change only while the plan still says that.
     */
    public record Adjustment(@Nullable Double plannedQuantity, boolean removed) {}

    /**
     * One line. A generated line is the total measured quantity of an
     * ingredient across the week, or null when every recipe leaves it
     * unmeasured (ADR-0007). An {@code added} line was put on the list by
     * hand, with whatever amount it was given, and regeneration keeps it
     * (ADR-0027). Only a generated line has an {@code adjustment}; a removed
     * one is kept so regeneration remembers it, and is not on the list.
     */
    public record ShoppingListItem(
            UUID id,
            String name,
            @Nullable String unit,
            @Nullable Double quantity,
            String category,
            boolean checked,
            boolean added,
            @Nullable Adjustment adjustment) {

        public boolean removed() {
            return adjustment != null && adjustment.removed();
        }

        /** What the plan says for this line: its quantity, unless a person changed it. */
        public @Nullable Double plannedQuantity() {
            return adjustment == null ? quantity : adjustment.plannedQuantity();
        }

        ShoppingListItemDraft toDraft() {
            return new ShoppingListItemDraft(name, unit, quantity, category, checked, added, adjustment);
        }
    }
}
