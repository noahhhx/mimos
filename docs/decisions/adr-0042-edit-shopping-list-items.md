# ADR-0042: Change and remove shopping list items

- Status: Accepted
- Date: 2026-12-17
- Amends: ADR-0027 (only added items can be removed)

## Context

A generated shopping list is the plan's, and ADR-0027 let people add to it
but not change it. A recipe wants 125 g of lentils and the cupboard has
half a bag; the household already has the salt. The only answers were to
change the plan or tick the item, and an added item's typo meant removing
and adding it again. A change to a generated line cannot just be stored:
regenerating rebuilds every generated line from the plan, which would
undo it. It also must not outlive the plan it was made against, or a line
the plan has since doubled would still show last week's amount.

## Decision

- **An added item can change fully.** `PUT
  /api/v1/plans/{startDate}/shopping-list/items/{itemId}`
  (`editShoppingListItem`, an MCP tool) takes `ShoppingListItemInput`, the
  body of `addShoppingListItem`, with the same limits. Name, amount, and
  unit replace the old ones, and the aisle follows the new name. The item
  keeps its id, position, and tick.
- **A generated item changes only its amount.** Its name and unit are
  what the plan calls the line, so the request must repeat them (compared
  as the shopping list matches lines: the normalized name, the unit
  trimmed and lowercased); anything else is a 400, "Only the amount of a
  planned item can change." Omitting the amount leaves the line
  unmeasured.
- **Any item can be removed.** `removeShoppingListItem` deletes an added
  item, as before. A generated item is kept as a removed row, so a
  regeneration can remember it, and is not in `items`.
- **A removed generated item can be put back.** `ShoppingList.removedItems`
  lists them. `POST
  /api/v1/plans/{startDate}/shopping-list/items/{itemId}/restore`
  (`restoreShoppingListItem`, an MCP tool) returns the item to the list with
  the plan's amount and its tick; any other id is a 404.
- **An adjustment is a change to a generated line.**
  `V28__shopping_list_item_adjustments.sql` adds `adjusted`,
  `planned_quantity`, and `removed` to `shopping_list_item`. In the domain
  it is one value on a generated item, `Adjustment(plannedQuantity,
  removed)`, and null for an item nobody changed or an added one.
  `plannedQuantity` is what the plan gave the line when it was first
  adjusted (null: unmeasured); a second edit keeps it. An edit to exactly
  that amount clears the adjustment, so the item is no longer `edited`.
- **Regeneration keeps an adjustment while the plan agrees.** For each
  generated line, if the previous line was adjusted and its
  `plannedQuantity` equals the line's new total, the previous amount,
  removal, and adjustment carry over. Otherwise the plan's line comes back
  fresh and the adjustment is dropped. Ticks carry over by line as before.
  A line the plan no longer has is gone, its adjustment with it.
- **Reads keep removed rows apart.** `items` holds only items not
  removed. Ticking, editing, and removing see only those; a removed item is
  a 404 for them, and only restoring finds it. Rows still count toward the
  1,000-item limit.
- **Locking.** Editing and removing lock the week's list row first
  (`lockOrCreateList`), so neither races a regeneration.
- **API, additive.** `ShoppingListItem.edited` is true when a generated
  item's amount was changed. `ShoppingList.removedItems` is new; older
  clients ignore it. `ShoppingListItemPatch` is unchanged, so
  ticking works as before for every client.
- **Export is version 12.** An exported item may carry `adjusted`,
  `plannedQuantity`, and `removed`; removed items are exported so a
  restore keeps them off the list. Version 11 had none, so its upgrade
  step changes nothing; `export/v12.json` is the frozen fixture.
- **The web edits in place; the app does not yet.** Each item has Edit and
  Remove on the Shopping list page, and a Removed section with Put back.
  The Android app calls none of the new paths (`editShoppingListItem` and
  `restoreShoppingListItem` are on the web-only list) and still shows
  Remove only on added items.

## Consequences

- The shopping list is the plan's lines as a person has adjusted them, not
  only the plan's. The plan still decides what a line is.
- A change holds only for the amount the plan gave then. If the plan
  changes that line and later changes it back, the change is not
  restored; the line comes from the plan each time.
- A removed generated line returns when the plan changes it, with the
  plan's amount, not the one it had. Putting it back returns it the same
  way; a change it had before removal is not kept.
- Item ids still change on regeneration, as in ADR-0027 and ADR-0034: an
  edit or a removal for an id from before a regeneration is a 404.
