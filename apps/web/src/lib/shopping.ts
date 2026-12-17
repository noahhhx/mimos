import type { ShoppingListItem, ShoppingListItemInput } from "@mimos/api-client";

import { UNITS } from "./recipe-input.ts";

/** Store order: the aisles a shopper walks, in the order they meet them. Unknown categories go last. */
const AISLE_ORDER = ["Produce", "Meat & Seafood", "Dairy & Eggs", "Bakery", "Frozen", "Pantry", "Other"];

export interface Aisle {
  category: string;
  items: ShoppingListItem[];
}

/**
 * The shopping list as the store sees it: grouped by aisle, what's still to
 * buy above what's in the basket. Aisles with something left come first, in
 * store order; aisles already done follow, in the same order. Within each
 * part the list's own order is kept.
 */
export function aislesToShop(items: ShoppingListItem[]): Aisle[] {
  const byCategory = new Map<string, ShoppingListItem[]>();
  for (const item of items) {
    byCategory.set(item.category, [...(byCategory.get(item.category) ?? []), item]);
  }
  const rank = (category: string) => {
    const index = AISLE_ORDER.indexOf(category);
    return index === -1 ? AISLE_ORDER.length : index;
  };
  const aisles = [...byCategory].map(([category, aisleItems]) => ({
    category,
    items: [...aisleItems.filter((item) => !item.checked), ...aisleItems.filter((item) => item.checked)],
  }));
  const done = (aisle: Aisle) => aisle.items.every((item) => item.checked);
  return aisles.sort((a, b) => Number(done(a)) - Number(done(b)) || rank(a.category) - rank(b.category));
}

/**
 * The list as it shows: aisles hold only what is still to buy, and every
 * ticked item gathers in one basket at the end, in the order `aislesToShop`
 * gives them. An aisle with nothing left to buy is left out.
 */
export function basketView(items: ShoppingListItem[]): { aisles: Aisle[]; basket: ShoppingListItem[] } {
  const aisles = aislesToShop(items);
  return {
    aisles: aisles
      .map((aisle) => ({ ...aisle, items: aisle.items.filter((item) => !item.checked) }))
      .filter((aisle) => aisle.items.length > 0),
    basket: aisles.flatMap((aisle) => aisle.items.filter((item) => item.checked)),
  };
}

/** The units the item forms offer: a recipe's metric units, with "" for pieces. */
export const ADD_ITEM_UNITS = UNITS;

/** An item form as typed: every field a string, as inputs give them. */
export interface AddItemFields {
  name: string;
  quantity: string;
  unit: string;
}

/** The most an item's amount can be, as the API allows. */
const MAX_QUANTITY = 10_000;

/** A typed amount as a number: none when left empty, or what to fix. */
function typedQuantity(typed: string): { quantity?: number } | { error: string } {
  const trimmed = typed.trim();
  if (!trimmed) {
    return {};
  }
  const quantity = Number(trimmed);
  if (!Number.isFinite(quantity) || quantity <= 0 || quantity > MAX_QUANTITY) {
    return { error: `The amount must be more than 0 and at most ${MAX_QUANTITY}.` };
  }
  return { quantity };
}

/**
 * The form's fields as an item to add or to replace an added item with, or
 * what to fix first. Only a name is needed; an amount is optional, and a
 * unit needs an amount.
 */
export function itemInput(
  fields: AddItemFields,
  units: string[] = ADD_ITEM_UNITS,
): { input: ShoppingListItemInput } | { error: string } {
  const name = fields.name.trim();
  if (!name) {
    return { error: "Say what to buy." };
  }
  if (name.length > 200) {
    return { error: "Keep the name to 200 characters." };
  }
  const unit = fields.unit.trim();
  if (!units.includes(unit)) {
    return { error: "Choose a unit from the list." };
  }
  const typed = typedQuantity(fields.quantity);
  if ("error" in typed) {
    return typed;
  }
  if (typed.quantity === undefined) {
    return unit ? { error: "Give an amount for the unit, or choose pieces." } : { input: { name } };
  }
  return { input: unit ? { name, quantity: typed.quantity, unit } : { name, quantity: typed.quantity } };
}

/**
 * A new amount for a generated item as an edit of it, or what to fix first.
 * Its name and unit are the plan's, so they go back as they are. A unit
 * needs an amount.
 */
export function plannedItemInput(
  item: Pick<ShoppingListItem, "name" | "unit">,
  quantity: string,
): { input: ShoppingListItemInput } | { error: string } {
  const typed = typedQuantity(quantity);
  if ("error" in typed) {
    return typed;
  }
  if (typed.quantity === undefined) {
    return item.unit ? { error: "Give an amount." } : { input: { name: item.name } };
  }
  return {
    input: item.unit
      ? { name: item.name, quantity: typed.quantity, unit: item.unit }
      : { name: item.name, quantity: typed.quantity },
  };
}

/**
 * The units an item's edit form offers: the usual ones, and the item's own
 * when an agent gave it free text such as "pack" (the API takes any).
 */
export function unitChoices(unit: string | undefined): string[] {
  return unit && !ADD_ITEM_UNITS.includes(unit) ? [...ADD_ITEM_UNITS, unit] : ADD_ITEM_UNITS;
}

/** What an item's edit form starts with: the item as it shows. */
export function fieldsOf(item: ShoppingListItem): AddItemFields {
  return { name: item.name, quantity: item.quantity === undefined ? "" : String(item.quantity), unit: item.unit ?? "" };
}
