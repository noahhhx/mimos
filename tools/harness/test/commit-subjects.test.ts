import assert from "node:assert/strict";
import { test } from "node:test";

import { unconventional, unsquashed } from "../src/commit-subjects.ts";

test("conventional subjects pass, with or without a scope or a bang", () => {
  assert.deepEqual(
    unconventional(["fix(harness): restart the adb server", "build: raise main to 0.1.4", "feat(api)!: drop v0", ""]),
    [],
  );
});

test("a subject without a known type fails", () => {
  assert.deepEqual(unconventional(["Update .gitignore", "feature: x", "fix:no space"]), [
    "Update .gitignore",
    "feature: x",
    "fix:no space",
  ]);
});

test("autosquash subjects are unsquashed, not unconventional", () => {
  const subjects = ["fixup! feat(web): add a button", "squash! fix: x", "amend! docs: y", "feat(web): add a button"];
  assert.deepEqual(unconventional(subjects), []);
  assert.deepEqual(unsquashed(subjects), subjects.slice(0, 3));
});

test("the commit-msg hook agrees with the CI check", async () => {
  const { execFileSync } = await import("node:child_process");
  const { mkdtempSync, writeFileSync } = await import("node:fs");
  const { join } = await import("node:path");
  const { tmpdir } = await import("node:os");
  const hook = new URL("../../git-hooks/commit-msg", import.meta.url).pathname;
  const dir = mkdtempSync(join(tmpdir(), "commit-msg-"));
  const subjects = [
    "fix(harness): restart the adb server",
    "build: raise main to 0.1.4",
    "feat(api)!: drop v0",
    "Update .gitignore",
    "feature: x",
    "fix:no space",
    "Let items added to the shopping list carry a note",
    "fixup! feat(web): add a button",
  ];
  for (const subject of subjects) {
    const file = join(dir, "MSG");
    writeFileSync(file, `${subject}\n\nbody`);
    let accepted = true;
    try {
      execFileSync("sh", [hook, file], { stdio: "ignore" });
    } catch {
      accepted = false;
    }
    assert.equal(accepted, unconventional([subject]).length === 0, subject);
  }
});
