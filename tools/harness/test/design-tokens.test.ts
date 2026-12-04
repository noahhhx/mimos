import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";

const root = new URL("../../../", import.meta.url);
const read = (path: string) => readFileSync(new URL(path, root), "utf8");

/** Each colour token's values in order of appearance: light first, dark second. */
function colours(css: string): Map<string, string[]> {
  const found = new Map<string, string[]>();
  for (const [, name, value] of css.matchAll(/^\s*--([a-z-]+):\s*(#[0-9a-fA-F]{3,8})\s*;/gm)) {
    if (name && value) found.set(name, [...(found.get(name) ?? []), value.toLowerCase()]);
  }
  return found;
}

const app = colours(read("apps/web/src/app/globals.css"));

for (const mirror of [
  "deploy/keycloak/themes/mimos/login/resources/css/mimos.css",
  "docs/assets/stylesheets/mimos.css",
]) {
  test(`${mirror} mirrors the app's colour tokens, light and dark`, () => {
    const theirs = colours(read(mirror));
    assert.ok(app.size > 0);
    for (const [name, values] of app) {
      assert.deepEqual(theirs.get(name), values, `--${name} in ${mirror} must match apps/web/src/app/globals.css`);
    }
  });
}
