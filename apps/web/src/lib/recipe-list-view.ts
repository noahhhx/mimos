/**
 * The recipe list as a person left it: the tab, the search, and the tag
 * filters. It lives in the list URL, and the browser tab remembers the last
 * one so a recipe's back link can return to it.
 */

export type RecipeListView = { tab?: string; q?: string; tags?: readonly string[] };

/** The part of `Storage` this needs, so tests can pass a stand-in. */
export type ListStorage = Pick<Storage, "getItem" | "setItem">;

export const LIST_KEY = "mimos.recipes.list";
const LIST_PATH = "/app/recipes";

export function listHref({ tab, q, tags = [] }: RecipeListView): string {
  const params = new URLSearchParams();
  if (tab) {
    params.set("tab", tab);
  }
  if (q) {
    params.set("q", q);
  }
  for (const tag of tags) {
    params.append("tag", tag);
  }
  const query = params.toString();
  return query ? `${LIST_PATH}?${query}` : LIST_PATH;
}

/** The list's filters, or none: the tab's name (for a collection), the tags, and the quoted search. */
export function listLabel({ q, tags = [], tabName }: RecipeListView & { tabName?: string }): string {
  const parts = [tabName, tags.join(", "), q ? `"${q}"` : ""].filter(Boolean);
  return parts.length > 0 ? `Recipes · ${parts.join(" · ")}` : "Recipes";
}

export type RememberedList = { href: string; label: string; filtered: boolean };

export function rememberList(storage: ListStorage, view: RememberedList): void {
  storage.setItem(LIST_KEY, JSON.stringify(view));
}

/** The remembered list, or the plain one when nothing usable was stored. */
export function recalledList(storage: ListStorage): RememberedList {
  try {
    const value: unknown = JSON.parse(storage.getItem(LIST_KEY) ?? "null");
    if (typeof value === "object" && value !== null) {
      const { href, label, filtered } = value as Record<string, unknown>;
      if (
        typeof href === "string" &&
        (href === LIST_PATH || href.startsWith(`${LIST_PATH}?`)) &&
        typeof label === "string" &&
        typeof filtered === "boolean"
      ) {
        return { href, label, filtered };
      }
    }
  } catch {
    // Unreadable: the plain list stands.
  }
  return { href: LIST_PATH, label: "Recipes", filtered: false };
}
