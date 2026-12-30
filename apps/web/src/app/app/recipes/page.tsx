"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useEffect, useState } from "react";

import {
  clearDefaultRecipeCollection,
  listLibraryRecipes,
  listMyRecipes,
  listRecipeCollectionRecipes,
  listRecipeCollections,
  setDefaultRecipeCollection,
  type RecipeCollection,
  type RecipeSummary,
} from "@mimos/api-client";

import { useAuth } from "@/components/auth-provider";
import { PageHeader } from "@/components/page-header";
import { SignInPrompt } from "@/components/sign-in-prompt";
import { RecipeList } from "@/components/recipe-list";
import { TabCoverImage } from "@/components/tab-cover";
import { useAdminMode } from "@/lib/admin-mode";
import { apiClient } from "@/lib/api";
import {
  DEFAULT_RECIPE_SORT,
  RECIPE_SORTS,
  orderRecipes,
  parseRecipeSort,
  recipeTags,
  type RecipeSort,
} from "@/lib/recipe-order";
import { listHref, listLabel, rememberList } from "@/lib/recipe-list-view";
import {
  filterTagsFor,
  parseHiddenTabs,
  sameTab,
  tabFromParam,
  tabParam,
  toggleHiddenTab,
  type RecipeTab,
} from "@/lib/recipe-tabs";

/**
 * The recipe book: your own recipes and the curated library side by side,
 * both searchable. Personal recipes are edited on their page; library
 * recipes open there read-only.
 */
export default function RecipesPage() {
  // useSearchParams needs a boundary, or the build cannot prerender the page.
  return (
    <Suspense fallback={<PageHeader title="Recipes" />}>
      <RecipeBook />
    </Suspense>
  );
}

function RecipeBook() {
  const SORT_KEY = "mimos.recipes.sort";
  const HIDDEN_KEY = "mimos.recipes.hidden";

  const { user } = useAuth();
  const router = useRouter();
  const search = useSearchParams();
  const adminMode = useAdminMode();
  const param = search.get("tab");
  const urlQuery = search.get("q") ?? "";
  const urlTags = search.getAll("tag");
  const urlTagsKey = urlTags.join("\n");
  const [collections, setCollections] = useState<RecipeCollection[] | null>(null);
  const [query, setQuery] = useState(urlQuery);
  const [mine, setMine] = useState<RecipeSummary[] | null>(null);
  const [library, setLibrary] = useState<RecipeSummary[] | null>(null);
  const [members, setMembers] = useState<{ key: string; recipes: RecipeSummary[] } | null>(null);
  const [sort, setSort] = useState<RecipeSort>(DEFAULT_RECIPE_SORT);
  const [hidden, setHidden] = useState<Set<string> | null>(null);
  const [revealed, setRevealed] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const selectedTags = new Set(urlTags);

  const tab: RecipeTab | null =
    collections === null || hidden === null ? null : tabFromParam(param, collections, hidden);
  const openId = tab?.kind === "collection" ? tab.id : undefined;
  const membersKey = openId === undefined ? undefined : `${openId}\n${query}`;

  useEffect(() => {
    try {
      setSort(parseRecipeSort(window.localStorage.getItem(SORT_KEY)));
    } catch {
      // Storage can be unavailable; the default stands.
    }
  }, []);

  useEffect(() => {
    try {
      setHidden(parseHiddenTabs(window.localStorage.getItem(HIDDEN_KEY)));
    } catch {
      setHidden(new Set());
    }
  }, []);

  // The search lives in the URL too, so a recipe's back link can return to it.
  // Only typing syncs; a changed URL is not copied back into the box.
  // biome-ignore lint/correctness/useExhaustiveDependencies: only typing should run this.
  useEffect(() => {
    if (query !== urlQuery) {
      router.replace(listHref({ tab: param ?? undefined, q: query, tags: urlTags }), { scroll: false });
    }
  }, [query]);

  const shownTab = tab === null ? null : tabParam(tab);
  const shownName = tab?.kind === "collection" ? collections?.find((each) => each.id === tab.id)?.name : undefined;
  useEffect(() => {
    if (shownTab === null) {
      return;
    }
    const view = { tab: shownTab, q: query, tags: urlTagsKey === "" ? [] : urlTagsKey.split("\n") };
    try {
      rememberList(window.sessionStorage, {
        href: listHref(view),
        label: listLabel({ ...view, tabName: shownName }),
        filtered: Boolean(shownName) || view.q !== "" || view.tags.length > 0,
      });
    } catch {
      // Storage unavailable: the back link goes to the plain list.
    }
  }, [shownTab, shownName, query, urlTagsKey]);

  const toggleHidden = (target: RecipeTab) => {
    const next = toggleHiddenTab(hidden ?? new Set(), target);
    setHidden(next);
    try {
      window.localStorage.setItem(HIDDEN_KEY, JSON.stringify([...next]));
    } catch {
      // Not remembered, but the choice still applies.
    }
  };

  const chooseSort = (next: RecipeSort) => {
    setSort(next);
    try {
      window.localStorage.setItem(SORT_KEY, next);
    } catch {
      // Not remembered, but the choice still applies.
    }
  };

  useEffect(() => {
    if (!user) {
      return;
    }
    let cancelled = false;
    void listRecipeCollections({ client: apiClient }).then((result) => {
      if (cancelled) {
        return;
      }
      if (result.error) {
        setError("Could not load your tabs.");
      }
      setCollections(result.data ?? []);
    });
    return () => {
      cancelled = true;
    };
  }, [user]);

  useEffect(() => {
    if (!user) {
      return;
    }
    let cancelled = false;
    const load = async () => {
      const results = await Promise.all([
        listMyRecipes({ client: apiClient, query: query ? { q: query } : {} }),
        listLibraryRecipes({ client: apiClient, query: query ? { q: query } : {} }),
      ]);
      if (cancelled) {
        return;
      }
      const failed = results.find((result) => result.error);
      if (failed) {
        setError("Could not load recipes.");
        return;
      }
      setError(null);
      setMine(results[0].data ?? []);
      setLibrary(results[1].data ?? []);
    };
    void load();
    return () => {
      cancelled = true;
    };
  }, [user, query]);

  useEffect(() => {
    if (!user || openId === undefined || membersKey === undefined) {
      return;
    }
    let cancelled = false;
    void listRecipeCollectionRecipes({
      client: apiClient,
      path: { collectionId: openId },
      query: query ? { q: query } : {},
    }).then((result) => {
      if (cancelled) {
        return;
      }
      if (result.error) {
        setError("Could not load the tab.");
        return;
      }
      setMembers({ key: membersKey, recipes: result.data ?? [] });
    });
    return () => {
      cancelled = true;
    };
  }, [user, openId, query, membersKey]);

  if (!user) {
    return (
      <>
        <PageHeader title="Recipes" />
        <SignInPrompt>Sign in to use Mimos.</SignInPrompt>
      </>
    );
  }

  const open = (next: RecipeTab) => router.push(listHref({ tab: tabParam(next), q: query }), { scroll: false });
  const opened = openId === undefined ? undefined : collections?.find((collection) => collection.id === openId);

  const toggleDefault = async (collection: RecipeCollection) => {
    const on = !collection.isDefault;
    const path = { collectionId: collection.id };
    const result = on
      ? await setDefaultRecipeCollection({ client: apiClient, path })
      : await clearDefaultRecipeCollection({ client: apiClient, path });
    if (result.error) {
      setError("Could not change the default tab.");
      return;
    }
    if (param !== collection.id) {
      router.replace(`/app/recipes?tab=${collection.id}`, { scroll: false });
    }
    setCollections((current) =>
      (current ?? []).map((each) => ({
        ...each,
        isDefault: each.id === collection.id ? on : on ? false : each.isDefault,
      })),
    );
  };

  const tabRecipes =
    tab?.kind === "mine"
      ? mine
      : tab?.kind === "library"
        ? library
        : members !== null && members.key === membersKey
          ? members.recipes
          : null;
  const availableTags = filterTagsFor(
    recipeTags(tabRecipes ?? []),
    tab?.kind === "collection" ? opened?.filterTags : undefined,
  );
  const activeTags = new Set([...selectedTags].filter((tag) => availableTags.includes(tag)));
  const displayedRecipes = tabRecipes === null ? null : orderRecipes(tabRecipes, sort, activeTags);

  const chooseTags = (next: Set<string>) =>
    router.replace(listHref({ tab: param ?? undefined, q: query, tags: [...next] }), { scroll: false });

  const toggleTag = (tag: string) => {
    const next = new Set(selectedTags);
    if (!next.delete(tag)) {
      next.add(tag);
    }
    chooseTags(next);
  };

  const existing = new Set(["mine", "library", ...(collections ?? []).map((collection) => collection.id)]);
  const hiddenCount = [...(hidden ?? [])].filter((each) => existing.has(each)).length;

  const tabButton = (target: RecipeTab, label: string) => {
    const active = tab !== null && sameTab(tab, target);
    const isHidden = hidden?.has(tabParam(target)) ?? false;
    if (isHidden && !active && !(adminMode && revealed)) {
      return null;
    }
    return (
      <button
        key={tabParam(target)}
        type="button"
        role="tab"
        aria-selected={active}
        className={[active ? "active" : "", isHidden ? "hidden-tab" : ""].filter(Boolean).join(" ") || undefined}
        onClick={() => open(target)}
      >
        {label}
      </button>
    );
  };

  const emptyCopy =
    activeTags.size > 0
      ? "No recipe has all these tags."
      : tab?.kind === "mine"
        ? adminMode
          ? "No recipes yet. Write one, or cook from the library."
          : "No recipes yet. Turn on admin mode to write one."
        : tab?.kind === "collection"
          ? query
            ? `Nothing in this tab matches "${query}".`
            : adminMode
              ? "Nothing here yet. Edit the tab to pick recipes or tags."
              : "Nothing here yet."
          : query
            ? `Nothing in the library matches "${query}".`
            : "The library is empty.";

  return (
    <>
      <PageHeader
        title="Recipes"
        actions={
          adminMode && (
            <>
              <Link href="/app/recipes/tabs/new" className="button secondary">
                + New tab
              </Link>
              <Link href="/app/recipes/new" className="button">
                + New recipe
              </Link>
            </>
          )
        }
      />

      <div className="tabs" role="tablist">
        {collections !== null && collections.length > 0 && tabButton({ kind: "gallery" }, "Tabs")}
        {tabButton({ kind: "mine" }, `My recipes (${mine?.length ?? "…"})`)}
        {tabButton({ kind: "library" }, `Library (${library?.length ?? "…"})`)}
        {collections?.map((collection) => tabButton({ kind: "collection", id: collection.id }, collection.name))}
        {adminMode && hiddenCount > 0 && (
          <button type="button" onClick={() => setRevealed((on) => !on)}>
            {revealed ? "Hide again" : `Show hidden (${hiddenCount})`}
          </button>
        )}
      </div>

      {error && (
        <div className="card error" role="alert">
          <p>{error}</p>
        </div>
      )}

      {tab === null ? (
        <p className="muted">Loading…</p>
      ) : tab.kind === "gallery" ? (
        <TabGallery collections={collections ?? []} adminMode={adminMode} />
      ) : (
        <>
          {adminMode && (
            <p className="button-row">
              {opened && (
                <>
                  <Link href={`/app/recipes/tabs/${opened.id}`} className="button secondary small">
                    Edit tab
                  </Link>
                  <button
                    type="button"
                    className={opened.isDefault ? "button small" : "button secondary small"}
                    aria-pressed={opened.isDefault}
                    onClick={() => void toggleDefault(opened)}
                  >
                    Open by default
                  </button>
                </>
              )}
              <button
                type="button"
                className={hidden?.has(tabParam(tab)) ? "button small" : "button secondary small"}
                aria-pressed={hidden?.has(tabParam(tab)) ?? false}
                onClick={() => toggleHidden(tab)}
              >
                Hide tab
              </button>
            </p>
          )}

          <div className="recipe-filters">
            <input
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search by title, description, or tag…"
              aria-label="Search recipes"
            />
            <label>
              Sort by
              <select value={sort} onChange={(e) => chooseSort(parseRecipeSort(e.target.value))}>
                {(Object.keys(RECIPE_SORTS) as RecipeSort[]).map((key) => (
                  <option key={key} value={key}>
                    {RECIPE_SORTS[key].label}
                  </option>
                ))}
              </select>
            </label>
          </div>

          {availableTags.length > 0 && (
            // biome-ignore lint/a11y/useSemanticElements: a <fieldset> has the same group role but brings its own border, padding, and form semantics.
            <div className="button-row" role="group" aria-label="Filter by tag">
              {availableTags.map((tag) => {
                const active = activeTags.has(tag);
                return (
                  <button
                    key={tag}
                    type="button"
                    className={active ? "button small tag-filter" : "button secondary small tag-filter"}
                    aria-pressed={active}
                    onClick={() => toggleTag(tag)}
                  >
                    {tag}
                  </button>
                );
              })}
              {activeTags.size > 0 && (
                <button type="button" className="button secondary small" onClick={() => chooseTags(new Set())}>
                  Clear tags
                </button>
              )}
            </div>
          )}

          {displayedRecipes === null ? (
            <p className="muted">Loading…</p>
          ) : displayedRecipes.length === 0 ? (
            <div className="card">
              <p>{emptyCopy}</p>
            </div>
          ) : (
            <RecipeList recipes={displayedRecipes} hrefOf={(recipe) => `/app/recipes/${recipe.id}`} />
          )}
        </>
      )}
    </>
  );
}

function TabGallery({ collections, adminMode }: { collections: RecipeCollection[]; adminMode: boolean }) {
  return (
    <ul className="tab-gallery" aria-label="Tabs">
      {collections.map((collection) => (
        <li key={collection.id}>
          <Link href={`/app/recipes?tab=${collection.id}`} className="tab-tile">
            <span className="tab-tile-cover" aria-hidden="true">
              {collection.pictureId ? (
                <TabCoverImage collectionId={collection.id} pictureId={collection.pictureId} alt="" />
              ) : (
                <span className="tab-tile-blank">{collection.name}</span>
              )}
            </span>
            <span className="tab-tile-name">{collection.name}</span>
            <span className="tab-tile-meta">
              {collection.recipeCount === 1 ? "1 recipe" : `${collection.recipeCount} recipes`}
              {collection.isDefault && <span className="tag">Default</span>}
            </span>
          </Link>
        </li>
      ))}
      {adminMode && (
        <li>
          <Link href="/app/recipes/tabs/new" className="tab-tile">
            <span className="tab-tile-cover tab-tile-new" aria-hidden="true">
              +
            </span>
            <span className="tab-tile-name">New tab</span>
            <span className="tab-tile-meta">Pick recipes or tags</span>
          </Link>
        </li>
      )}
    </ul>
  );
}
