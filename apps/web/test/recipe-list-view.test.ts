import assert from "node:assert/strict";
import { describe, it } from "node:test";

import {
  LIST_KEY,
  listHref,
  listLabel,
  recalledList,
  rememberList,
  type ListStorage,
} from "../src/lib/recipe-list-view.ts";

function memoryStorage(): ListStorage {
  const values = new Map<string, string>();
  return {
    getItem: (key) => values.get(key) ?? null,
    setItem: (key, value) => void values.set(key, value),
  };
}

describe("list href", () => {
  it("is the plain list with no view", () => {
    assert.equal(listHref({}), "/app/recipes");
  });

  it("carries tab, search, and every tag", () => {
    assert.equal(
      listHref({ tab: "mine", q: "thai soup", tags: ["curry", "a&b"] }),
      "/app/recipes?tab=mine&q=thai+soup&tag=curry&tag=a%26b",
    );
  });
});

describe("list label", () => {
  it("is plain without filters", () => {
    assert.equal(listLabel({}), "Recipes");
  });

  it("names tab, tags, and quoted search", () => {
    assert.equal(
      listLabel({ tabName: "Dinner", tags: ["curry", "rice"], q: "soup" }),
      'Recipes · Dinner · curry, rice · "soup"',
    );
  });
});

describe("remembered list", () => {
  it("reads back what was written", () => {
    const storage = memoryStorage();
    const view = { href: "/app/recipes?tag=curry", label: "Recipes · curry", filtered: true };
    rememberList(storage, view);
    assert.deepEqual(recalledList(storage), view);
  });

  it("falls back to the plain list when nothing, junk, or a foreign href is stored", () => {
    const plain = { href: "/app/recipes", label: "Recipes", filtered: false };
    const storage = memoryStorage();
    assert.deepEqual(recalledList(storage), plain);
    storage.setItem(LIST_KEY, "{nope");
    assert.deepEqual(recalledList(storage), plain);
    storage.setItem(LIST_KEY, JSON.stringify({ href: "https://evil.example", label: "x", filtered: true }));
    assert.deepEqual(recalledList(storage), plain);
    storage.setItem(LIST_KEY, JSON.stringify({ href: "/app/recipesx", label: "x", filtered: true }));
    assert.deepEqual(recalledList(storage), plain);
  });
});
