import assert from "node:assert/strict";
import { test } from "node:test";

import { expired, pullDirs } from "../src/pr-media-prune.ts";

test("only pr-<number> entries are pull requests' media", () => {
  assert.deepEqual(pullDirs(["README.md", "pr-49", "pr-7", "pr-x", "pr-12.png", "notes"]), [7, 49]);
});

test("a pull request closed or merged more than the window ago expires; an open one never does", () => {
  const now = new Date("2026-12-10T00:00:00Z");
  const pulls = [
    { number: 1, state: "MERGED" as const, closedAt: "2026-09-01T00:00:00Z" },
    { number: 2, state: "CLOSED" as const, closedAt: "2026-08-01T00:00:00Z" },
    { number: 3, state: "MERGED" as const, closedAt: "2026-11-30T00:00:00Z" },
    { number: 4, state: "OPEN" as const, closedAt: null },
    { number: 5, state: "MERGED" as const, closedAt: "2026-09-11T00:00:01Z" },
  ];
  assert.deepEqual(expired(pulls, now, 90), [1, 2]);
  assert.deepEqual(expired(pulls, now, 0), [1, 2, 3, 5]);
});
