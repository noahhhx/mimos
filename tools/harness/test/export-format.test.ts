import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";

import { exportShape, FIXTURES, fixtureVersions, PIN, pinProblems, rewrittenPin, SPEC } from "../src/export-format.ts";

const root = new URL("../../../", import.meta.url);
const read = (path: string) => readFileSync(new URL(path, root), "utf8");

const spec = `
components:
  schemas:
    AccountExport:
      type: object
      description: One person's data, in export format version 3.
      properties:
        recipes: { type: array, items: { $ref: "#/components/schemas/Recipe" } }
    Recipe:
      type: object
      properties:
        title: { type: string, description: The name. }
    Unrelated:
      type: object
`;

test("the committed export format matches its pin, its newest fixture, and its description", () => {
  assert.deepEqual(pinProblems(read(SPEC), read(PIN), fixtureVersions(new URL(FIXTURES, root).pathname)), []);
});

test("a field added anywhere the export reaches changes its shape; prose and unrelated schemas do not", () => {
  const shape = exportShape(spec);
  assert.notEqual(exportShape(spec.replace("title: {", "notes: { type: string }\n        title: {")), shape);
  assert.equal(exportShape(spec.replace("The name.", "What it is called.")), shape);
  assert.equal(
    exportShape(spec.replace("    Unrelated:\n      type: object", "    Unrelated:\n      type: string")),
    shape,
  );
});

test("a changed shape on the old version fails and names the fix", () => {
  const changed = spec.replace("title: {", "notes: { type: string }\n        title: {");
  const [problem] = pinProblems(changed, `3 ${exportShape(spec)}`, [1, 2, 3]);
  assert.match(problem ?? "", /append an ExportUpgrader step, freeze export\/v<N>\.json/);
});

test("the pin must follow the newest fixture and the description", () => {
  assert.deepEqual(pinProblems(spec, `4 ${exportShape(spec)}`, [1, 2, 3, 4]), [
    `AccountExport's description must say "version 4"`,
  ]);
  assert.equal(pinProblems(spec, `3 ${exportShape(spec)}`, [1, 2, 3, 4]).length, 1);
});

test("rewriting the pin's hash without a new version fails against the release", () => {
  assert.equal(rewrittenPin("3 aaaa", "3 bbbb").length, 1);
  assert.deepEqual(rewrittenPin("3 aaaa", "4 bbbb"), []);
  assert.deepEqual(rewrittenPin("3 aaaa", "3 aaaa"), []);
});
