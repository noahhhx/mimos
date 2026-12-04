import assert from "node:assert/strict";
import { test } from "node:test";

import { MIGRATIONS_DIR } from "../src/config.ts";
import { editedMigrations } from "../src/migrations-frozen.ts";

test("a new migration passes", () => {
  assert.deepEqual(editedMigrations(`A\t${MIGRATIONS_DIR}/V40__notes.sql\n`), []);
});

test("an edited, deleted, or renamed shipped migration fails", () => {
  const diff = [
    `M\t${MIGRATIONS_DIR}/V9__ingredient_catalog.sql`,
    `D\t${MIGRATIONS_DIR}/V8__plugin_opt_ins.sql`,
    `R100\t${MIGRATIONS_DIR}/V7__unmeasured_ingredients.sql\t${MIGRATIONS_DIR}/V7__unmeasured.sql`,
    "M\tapps/api/src/main/java/X.java",
  ].join("\n");
  assert.deepEqual(editedMigrations(diff), [
    `${MIGRATIONS_DIR}/V9__ingredient_catalog.sql (modified)`,
    `${MIGRATIONS_DIR}/V8__plugin_opt_ins.sql (deleted)`,
    `${MIGRATIONS_DIR}/V7__unmeasured_ingredients.sql (renamed)`,
  ]);
});
