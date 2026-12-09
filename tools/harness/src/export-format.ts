import { createHash } from "node:crypto";
import { execFileSync } from "node:child_process";
import { readdirSync, readFileSync } from "node:fs";
import { pathToFileURL } from "node:url";

import { load } from "js-yaml";

export const SPEC = "contracts/api/openapi.yaml";
export const PIN = "contracts/api/account-export.pin";
export const FIXTURES = "apps/api/src/test/resources/export";
const PROSE = new Set(["description", "summary", "example", "examples", "title"]);
const BUMP =
  "bump the export format (ADR-0011): append an ExportUpgrader step, freeze export/v<N>.json, " +
  `say "version <N>" in AccountExport's description, and write "<N> <hash>" to ${PIN}`;

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

/**
 * A hash of every schema AccountExport reaches through $ref, without its
 * prose: the shape an old export must still bind to.
 */
export function exportShape(specYaml: string): string {
  const spec = load(specYaml);
  const schemas =
    isObject(spec) && isObject(spec.components) && isObject(spec.components.schemas) ? spec.components.schemas : {};
  const reached = new Map<string, unknown>();
  const strip = (value: unknown): unknown => {
    if (Array.isArray(value)) return value.map(strip);
    if (!isObject(value)) return value;
    const kept: Record<string, unknown> = {};
    for (const key of Object.keys(value).sort()) {
      if (PROSE.has(key) && typeof value[key] !== "object") continue;
      const item = value[key];
      if (key === "$ref" && typeof item === "string") visit(item.replace("#/components/schemas/", ""));
      kept[key] = strip(item);
    }
    return kept;
  };
  const visit = (name: string) => {
    if (reached.has(name)) return;
    reached.set(name, null);
    reached.set(name, strip(schemas[name]));
  };
  visit("AccountExport");
  const canonical = JSON.stringify([...reached.entries()].sort(([a], [b]) => a.localeCompare(b)));
  return createHash("sha256").update(canonical).digest("hex").slice(0, 16);
}

export function parsePin(text: string): { version: number; hash: string } {
  const [version = "", hash = ""] = text.trim().split(/\s+/);
  return { version: Number(version), hash };
}

/** What is wrong with the pinned export format today; empty when it holds. */
export function pinProblems(specYaml: string, pinText: string, fixtureVersions: number[]): string[] {
  const pin = parsePin(pinText);
  const hash = exportShape(specYaml);
  const newest = Math.max(...fixtureVersions);
  const found: string[] = [];
  if (pin.hash !== hash) found.push(`AccountExport's shape is ${hash}, not the pinned ${pin.hash}; ${BUMP}`);
  if (pin.version !== newest)
    found.push(`${PIN} names version ${pin.version} but the newest fixture is v${newest}.json`);
  if (!new RegExp(`version ${pin.version}\\b`).test(specYaml.slice(specYaml.indexOf("    AccountExport:")))) {
    found.push(`AccountExport's description must say "version ${pin.version}"`);
  }
  return found;
}

/** A shape changed since a release without a new version: the pin was rewritten in place. */
export function rewrittenPin(releasedPin: string, currentPin: string): string[] {
  const before = parsePin(releasedPin);
  const now = parsePin(currentPin);
  return before.hash !== now.hash && now.version <= before.version
    ? [`AccountExport changed since the release but stayed version ${now.version}; ${BUMP}`]
    : [];
}

export function fixtureVersions(dir = FIXTURES): number[] {
  return readdirSync(dir).flatMap((name) => {
    const match = /^v(\d+)\.json$/.exec(name);
    return match ? [Number(match[1])] : [];
  });
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [flag, tag] = process.argv.slice(2);
  const pin = readFileSync(PIN, "utf8");
  const found = pinProblems(readFileSync(SPEC, "utf8"), pin, fixtureVersions());
  if (flag === "--since" && tag) {
    let released: string | undefined;
    try {
      released = execFileSync("git", ["show", `${tag}:${PIN}`], {
        encoding: "utf8",
        stdio: ["ignore", "pipe", "ignore"],
      });
    } catch {
      released = undefined;
    }
    if (released !== undefined) found.push(...rewrittenPin(released, pin));
  }
  for (const line of found) console.error(line);
  if (found.length > 0) process.exit(1);
  console.log(`The account export is format version ${parsePin(pin).version}, shape ${parsePin(pin).hash}.`);
}
