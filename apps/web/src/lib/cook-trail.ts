/**
 * Cooking across linked recipes (ADR-0018): which ingredients and steps of
 * each recipe are ticked off, kept for the browser tab so following an
 * ingredient to the recipe it uses and coming back keeps them, and the
 * trail of recipes followed to get here, carried in the URL as `?via=`.
 */

/**
 * What the tab remembers about one recipe while cooking it: what is ticked
 * off, by the stable keys `withOptions` gives each line and step, so ticks
 * survive changing the picked options, and the picked options' ids.
 */
export type CookState = { title: string; ingredients: string[]; steps: string[]; options: string[] };

/** The part of `Storage` this needs, so tests can pass a stand-in. */
export type CookStorage = Pick<Storage, "getItem" | "setItem">;

const KEY_PREFIX = "mimos.cook.";
const ID = /^[0-9a-f-]{36}$/i;

/** The recipe's remembered state, or none when it was never ticked or the stored value is unreadable. */
export function readCookState(storage: CookStorage, recipeId: string): CookState | undefined {
  const raw = storage.getItem(KEY_PREFIX + recipeId);
  if (!raw) {
    return undefined;
  }
  try {
    const value: unknown = JSON.parse(raw);
    if (typeof value !== "object" || value === null) {
      return undefined;
    }
    const { title, ingredients, steps, options } = value as Record<string, unknown>;
    return {
      title: typeof title === "string" ? title : "",
      ingredients: keys(ingredients),
      steps: keys(steps),
      options: strings(options),
    };
  } catch {
    return undefined;
  }
}

export function writeCookState(storage: CookStorage, recipeId: string, state: CookState): void {
  storage.setItem(KEY_PREFIX + recipeId, JSON.stringify(state));
}

/**
 * The recipes followed to reach `currentId`, first one first, from the
 * `via` query value. Anything that is not a recipe id is dropped, and the
 * trail is cut before `currentId` or a repeat, so it never loops.
 */
export function parseTrail(via: string | null, currentId: string): string[] {
  const trail: string[] = [];
  for (const id of (via ?? "").split(",")) {
    if (id === currentId || trail.includes(id)) {
      break;
    }
    if (ID.test(id)) {
      trail.push(id);
    }
  }
  return trail;
}

/** Where a recipe in the trail, or the one being followed to, is opened: with the trail that leads to it. */
export function recipeHref(recipeId: string, via: string[]): string {
  return via.length > 0 ? `/app/recipes/${recipeId}?via=${via.join(",")}` : `/app/recipes/${recipeId}`;
}

/** Keys as stored. Before options, ticks were positions in the recipe's own lines; those are the keys of its lines now. */
function keys(value: unknown): string[] {
  if (!Array.isArray(value)) {
    return [];
  }
  return value.flatMap((item): string[] =>
    typeof item === "string" && item !== "" ? [item] : Number.isInteger(item) && item >= 0 ? [String(item)] : [],
  );
}

function strings(value: unknown): string[] {
  return Array.isArray(value) ? value.filter((item): item is string => typeof item === "string" && item !== "") : [];
}
