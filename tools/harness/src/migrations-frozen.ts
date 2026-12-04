import { execFileSync } from "node:child_process";
import { pathToFileURL } from "node:url";

import { MIGRATIONS_DIR } from "./config.ts";

/**
 * Flyway migrations a release shipped are applied to servers already, so they
 * never change: a fix is the next V<n>__ file. Takes `git diff --name-status`
 * output against the last release and names every shipped migration that was
 * modified, deleted, or renamed.
 */
export function editedMigrations(nameStatus: string): string[] {
  return nameStatus
    .split("\n")
    .filter(Boolean)
    .flatMap((line) => {
      const [status = "", path = ""] = line.split("\t");
      if (!path.startsWith(`${MIGRATIONS_DIR}/`) || status === "A") return [];
      return [`${path} (${status.startsWith("R") ? "renamed" : status === "D" ? "deleted" : "modified"})`];
    });
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [tag] = process.argv.slice(2);
  if (!tag) {
    console.error("usage: migrations-frozen.ts <release-tag>");
    process.exit(2);
  }
  const diff = execFileSync("git", ["diff", "--name-status", "-M", tag, "--", MIGRATIONS_DIR], { encoding: "utf8" });
  const edited = editedMigrations(diff);
  if (edited.length > 0) {
    console.error(`Migrations ${tag} shipped are applied on servers already; add the next V<n>__ file instead:`);
    for (const line of edited) console.error(`  ${line}`);
    process.exit(1);
  }
  console.log(`No migration ${tag} shipped has changed.`);
}
