import assert from "node:assert/strict";
import { describe, it } from "node:test";

import type { RecipeCollection, RecipeCollectionInput } from "@mimos/api-client";

import {
  filterTagsFor,
  landingTab,
  normalizeTag,
  parseHiddenTabs,
  pickedFirst,
  saveTab,
  tabDraftOf,
  tabFromParam,
  tabParam,
  tagChoices,
  toCollectionInput,
  toggleFilterTag,
  toggleHiddenTab,
  toggleTag,
  togglePick,
  type TabApi,
  type TabDraft,
} from "../src/lib/recipe-tabs.ts";

const tab = (id: string, isDefault = false) => ({ id, isDefault });

describe("landingTab", () => {
  it("opens My recipes when the household has no tabs", () => {
    assert.deepEqual(landingTab([]), { kind: "mine" });
  });

  it("opens the gallery when there are tabs and none is the default", () => {
    assert.deepEqual(landingTab([tab("a"), tab("b")]), { kind: "gallery" });
  });

  it("opens the caller's default tab", () => {
    assert.deepEqual(landingTab([tab("a"), tab("b", true)]), { kind: "collection", id: "b" });
  });
});

describe("pickedFirst", () => {
  const recipes = [{ id: "a" }, { id: "b" }, { id: "c" }, { id: "d" }];

  it("lists the picked recipes first, each group in its original order", () => {
    assert.deepEqual(
      pickedFirst(recipes, ["d", "b"]).map((r) => r.id),
      ["b", "d", "a", "c"],
    );
  });

  it("keeps the order when nothing is picked", () => {
    assert.deepEqual(
      pickedFirst(recipes, []).map((r) => r.id),
      ["a", "b", "c", "d"],
    );
  });

  it("ignores picks that are not in the list", () => {
    assert.deepEqual(
      pickedFirst(recipes, ["gone", "c"]).map((r) => r.id),
      ["c", "a", "b", "d"],
    );
  });
});

describe("tabFromParam", () => {
  const tabs = [tab("a"), tab("b", true)];

  it("applies the landing rule without a param", () => {
    assert.deepEqual(tabFromParam(null, tabs), { kind: "collection", id: "b" });
  });

  it("reads the built-in tabs and the gallery", () => {
    assert.deepEqual(tabFromParam("mine", tabs), { kind: "mine" });
    assert.deepEqual(tabFromParam("library", tabs), { kind: "library" });
    assert.deepEqual(tabFromParam("tabs", tabs), { kind: "gallery" });
  });

  it("opens a tab that exists", () => {
    assert.deepEqual(tabFromParam("a", tabs), { kind: "collection", id: "a" });
  });

  it("falls back to the landing rule for a deleted tab", () => {
    assert.deepEqual(tabFromParam("gone", tabs), { kind: "collection", id: "b" });
    assert.deepEqual(tabFromParam("gone", []), { kind: "mine" });
  });

  it("does not open an empty gallery", () => {
    assert.deepEqual(tabFromParam("tabs", []), { kind: "mine" });
  });

  it("round-trips through tabParam", () => {
    for (const each of [{ kind: "gallery" }, { kind: "mine" }, { kind: "library" }, { kind: "collection", id: "a" }]) {
      assert.deepEqual(tabFromParam(tabParam(each as never), tabs), each);
    }
  });
});

describe("draft edits", () => {
  const draft = tabDraftOf();

  it("normalizes a typed tag and ignores a blank one", () => {
    assert.equal(normalizeTag("  Weeknight "), "weeknight");
    assert.equal(normalizeTag("   "), undefined);
  });

  it("toggles tags and picks", () => {
    const tagged = toggleTag(toggleTag(draft, "soup"), "quick");
    assert.deepEqual(tagged.tags, ["soup", "quick"]);
    assert.deepEqual(toggleTag(tagged, "soup").tags, ["quick"]);
    assert.deepEqual(togglePick(togglePick(draft, "r1"), "r1").recipeIds, []);
  });

  it("offers every recipe tag once, lowercase, sorted, keeping chosen ones", () => {
    assert.deepEqual(tagChoices([{ tags: ["Soup", "quick"] }, { tags: ["soup"] }], ["zesty"]), [
      "quick",
      "soup",
      "zesty",
    ]);
  });

  it("toggles filter tags apart from tags", () => {
    const filtered = toggleFilterTag(toggleFilterTag(draft, "eggs"), "milk");
    assert.deepEqual(filtered.filterTags, ["eggs", "milk"]);
    assert.deepEqual(filtered.tags, []);
    assert.deepEqual(toggleFilterTag(filtered, "eggs").filterTags, ["milk"]);
  });

  it("carries a tab's filter tags into its draft and input", () => {
    const saved = { ...collection(), filterTags: ["eggs"] };
    const edited = tabDraftOf(saved);
    assert.deepEqual(edited.filterTags, ["eggs"]);
    assert.deepEqual(toCollectionInput(edited), {
      input: { name: "Soups", tags: [], filterTags: ["eggs"], recipeIds: [] },
    });
    assert.deepEqual(tabDraftOf(collection()).filterTags, []);
  });

  it("refuses more than 12 filters", () => {
    const many = Array.from({ length: 13 }, (_, i) => `t${i}`);
    assert.deepEqual(toCollectionInput({ ...draft, name: "Soups", filterTags: many }), {
      errors: ["A tab can have at most 12 filters."],
    });
  });

  it("requires a name and trims it", () => {
    assert.deepEqual(toCollectionInput({ ...draft, name: "  " }), { errors: ["Give the tab a name."] });
    assert.deepEqual(toCollectionInput({ ...draft, name: " Soups " }), {
      input: { name: "Soups", tags: [], filterTags: [], recipeIds: [] },
    });
  });
});

const collection = (patch: Partial<RecipeCollection> = {}): RecipeCollection => ({
  id: "c1",
  name: "Soups",
  tags: [],
  recipeIds: [],
  isDefault: false,
  recipeCount: 0,
  createdAt: "2026-11-23T00:00:00Z",
  ...patch,
});

function fakeApi(failing: Set<string> = new Set(), stored: RecipeCollection = collection()) {
  const calls: string[] = [];
  const fail = { ok: false as const, status: 500, message: "boom" };
  const api: TabApi = {
    create: async (input: RecipeCollectionInput) => {
      calls.push("create");
      return failing.has("create") ? fail : { ok: true, value: collection({ name: input.name }) };
    },
    replace: async (id, input) => {
      calls.push(`replace ${id}`);
      return failing.has("replace") ? fail : { ok: true, value: { ...stored, id, name: input.name } };
    },
    uploadCover: async (id) => {
      calls.push(`upload ${id}`);
      return failing.has("upload") ? fail : { ok: true, value: collection({ id, pictureId: "p1" }) };
    },
    removeCover: async (id) => {
      calls.push(`remove ${id}`);
      return failing.has("remove") ? fail : { ok: true, value: undefined };
    },
    setDefault: async (id, on) => {
      calls.push(`default ${id} ${on}`);
      return failing.has("default") ? fail : { ok: true, value: undefined };
    },
  };
  return { api, calls };
}

describe("saveTab", () => {
  const blob = new Blob(["jpeg"]);
  const fresh: TabDraft = {
    ...tabDraftOf(),
    name: "Soups",
    cover: { kind: "new", prepared: { blob } },
    openByDefault: true,
  };

  it("creates, uploads the cover, then makes it the default", async () => {
    const { api, calls } = fakeApi();
    const done = await saveTab(api, { draft: fresh });
    assert.deepEqual(calls, ["create", "upload c1", "default c1 true"]);
    assert.equal(done.error, undefined);
    assert.equal(done.saved?.isDefault, true);
    assert.deepEqual(done.draft.cover, { kind: "saved", pictureId: "p1" });
  });

  it("retries a failed cover by replacing the saved tab, never creating it twice", async () => {
    const first = await saveTab(fakeApi(new Set(["upload"])).api, { draft: fresh });
    assert.equal(first.error, "boom");
    assert.equal(first.saved?.id, "c1");
    const { api, calls } = fakeApi();
    await saveTab(api, first);
    assert.deepEqual(calls, ["replace c1", "upload c1", "default c1 true"]);
  });

  it("removes a cover taken away, and counts one already gone as removed", async () => {
    const saved = collection({ pictureId: "p1" });
    const { api, calls } = fakeApi(new Set(), saved);
    api.removeCover = async (id) => {
      calls.push(`remove ${id}`);
      return { ok: false, status: 404, message: "gone" };
    };
    const done = await saveTab(api, { saved, draft: { ...tabDraftOf(saved), cover: { kind: "none" } } });
    assert.deepEqual(calls, ["replace c1", "remove c1"]);
    assert.equal(done.error, undefined);
  });

  it("clears the default only when it changed", async () => {
    const saved = collection({ isDefault: true });
    const { api, calls } = fakeApi(new Set(), saved);
    await saveTab(api, { saved, draft: { ...tabDraftOf(saved), openByDefault: false } });
    assert.deepEqual(calls, ["replace c1", "default c1 false"]);
  });

  it("sends nothing when the name is missing", async () => {
    const { api, calls } = fakeApi();
    const done = await saveTab(api, { draft: tabDraftOf() });
    assert.deepEqual(calls, []);
    assert.equal(done.error, "Give the tab a name.");
  });
});

describe("hidden tabs", () => {
  it("reads the stored array of tab params", () => {
    assert.deepEqual(parseHiddenTabs('["library","c1"]'), new Set(["library", "c1"]));
  });

  it("ignores missing, broken, or oddly shaped storage without throwing", () => {
    assert.deepEqual(parseHiddenTabs(null), new Set());
    assert.deepEqual(parseHiddenTabs("{nope"), new Set());
    assert.deepEqual(parseHiddenTabs('{"a":1}'), new Set());
    assert.deepEqual(parseHiddenTabs('["mine",3,null,{"x":1},"library"]'), new Set(["mine", "library"]));
  });

  it("hides a tab, then shows it again, without changing the original set", () => {
    const none = new Set<string>();
    const hid = toggleHiddenTab(none, { kind: "library" });
    assert.deepEqual(hid, new Set(["library"]));
    assert.deepEqual(none, new Set());
    assert.deepEqual(toggleHiddenTab(hid, { kind: "library" }), new Set());
    assert.deepEqual(toggleHiddenTab(none, { kind: "collection", id: "c1" }), new Set(["c1"]));
  });

  it("never hides the gallery", () => {
    assert.deepEqual(toggleHiddenTab(new Set(), { kind: "gallery" }), new Set());
  });

  it("lands on the library instead of a hidden My recipes", () => {
    assert.deepEqual(landingTab([], new Set(["mine"])), { kind: "library" });
    assert.deepEqual(tabFromParam(null, [], new Set(["mine"])), { kind: "library" });
    assert.deepEqual(tabFromParam("gone", [], new Set(["mine"])), { kind: "library" });
  });

  it("lands on My recipes when the library is hidden too", () => {
    assert.deepEqual(landingTab([], new Set(["mine", "library"])), { kind: "mine" });
  });

  it("keeps the default tab and gallery rules, and opens a hidden tab asked for by name", () => {
    const hidden = new Set(["mine"]);
    assert.deepEqual(landingTab([tab("a", true)], hidden), { kind: "collection", id: "a" });
    assert.deepEqual(landingTab([tab("a")], hidden), { kind: "gallery" });
    assert.deepEqual(tabFromParam("mine", [], hidden), { kind: "mine" });
  });
});

describe("filterTagsFor", () => {
  const all = ["Breakfast", "eggs", "milk", "sausage", "toast"];

  it("offers every tag when none are chosen", () => {
    assert.deepEqual(filterTagsFor(all, []), all);
    assert.deepEqual(filterTagsFor(all, undefined), all);
  });

  it("keeps only the chosen tags, in order, ignoring case", () => {
    assert.deepEqual(filterTagsFor(all, ["sausage", "breakfast", "eggs"]), ["Breakfast", "eggs", "sausage"]);
  });

  it("hides a chosen tag no recipe has", () => {
    assert.deepEqual(filterTagsFor(all, ["eggs", "bacon"]), ["eggs"]);
    assert.deepEqual(filterTagsFor(all, ["bacon"]), []);
  });
});
