import assert from "node:assert/strict";
import { test } from "node:test";

import { changedLevelsNote } from "../src/commands/loglevel.ts";

test("status reminds to reset log levels the harness changed, and is quiet otherwise", () => {
  assert.equal(changedLevelsNote({}), undefined);
  assert.equal(
    changedLevelsNote({ "io.github.noahhhx.mimos": null, ROOT: "INFO" }),
    "log levels changed by harness loglevel are still set (ROOT, io.github.noahhhx.mimos); run harness loglevel --reset when done",
  );
});
