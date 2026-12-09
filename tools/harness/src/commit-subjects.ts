import { execFileSync } from "node:child_process";
import { pathToFileURL } from "node:url";

const TYPES = ["feat", "fix", "docs", "style", "refactor", "perf", "test", "build", "ci", "chore", "revert"];
const CONVENTIONAL = new RegExp(`^(${TYPES.join("|")})(\\([a-z0-9/,.-]+\\))?!?: \\S`);

/** Subjects that are not conventional commits (`type(scope): summary`). */
export function unconventional(subjects: string[]): string[] {
  return subjects.filter((subject) => subject !== "" && !CONVENTIONAL.test(subject));
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [range] = process.argv.slice(2);
  if (!range) {
    console.error("usage: commit-subjects.ts <base>..<head>");
    process.exit(2);
  }
  const subjects = execFileSync("git", ["log", "--no-merges", "--format=%s", range], { encoding: "utf8" }).split("\n");
  const bad = unconventional(subjects);
  for (const subject of bad) {
    console.error(
      `not a conventional commit: "${subject}"; write "<${TYPES.join("|")}>(scope): summary" in the present tense`,
    );
  }
  if (bad.length > 0) process.exit(1);
  console.log("Every commit subject is a conventional commit.");
}
