import assert from "node:assert/strict";
import { describe, it } from "node:test";

import { parseAdminMode } from "../src/lib/admin-mode.ts";

describe("parseAdminMode", () => {
  it("is on when nothing is stored", () => {
    assert.equal(parseAdminMode(null), true);
    assert.equal(parseAdminMode(undefined), true);
  });

  it("is off only for off", () => {
    assert.equal(parseAdminMode("off"), false);
    assert.equal(parseAdminMode("on"), true);
  });

  it("is on for anything else", () => {
    assert.equal(parseAdminMode(""), true);
    assert.equal(parseAdminMode("OFF"), true);
    assert.equal(parseAdminMode("false"), true);
  });
});
