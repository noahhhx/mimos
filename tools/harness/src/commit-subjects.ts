import { execFileSync } from "node:child_process";
import { pathToFileURL } from "node:url";

const TYPES = ["feat", "fix", "docs", "style", "refactor", "perf", "test", "build", "ci", "chore", "revert"];
const CONVENTIONAL = new RegExp(`^(${TYPES.join("|")})(\\([a-z0-9/,.-]+\\))?!?: \\S`);
/** Subjects `git commit --fixup` and friends write; the commit-msg hook allows them while a branch is in progress. */
const AUTOSQUASH = /^(fixup|squash|amend)! /;

/** Subjects that are not conventional commits (`type(scope): summary`), leaving out the autosquash ones. */
export function unconventional(subjects: string[]): string[] {
  return subjects.filter((subject) => subject !== "" && !AUTOSQUASH.test(subject) && !CONVENTIONAL.test(subject));
}

/** Subjects of commits meant to be folded into another before merge (`fixup!`, `squash!`, `amend!`). */
export function unsquashed(subjects: string[]): string[] {
  return subjects.filter((subject) => AUTOSQUASH.test(subject));
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [range] = process.argv.slice(2);
  if (!range) {
    console.error("usage: commit-subjects.ts <base>..<head>");
    process.exit(2);
  }
  const git = (...args: string[]) =>
    execFileSync("git", ["log", ...args, range], { encoding: "utf8" })
      .split("\n")
      .filter(Boolean);
  // Pull requests are rebase-merged, so every commit here lands on main as it is.
  const subjects = git("--no-merges", "--format=%s");
  const problems = [
    ...unconventional(subjects).map(
      (subject) =>
        `not a conventional commit: "${subject}"; write "<${TYPES.join("|")}>(scope): summary" in the present tense`,
    ),
    ...unsquashed(subjects).map(
      (subject) => `not squashed: "${subject}"; fold it in with git rebase -i --autosquash origin/main`,
    ),
    ...git("--merges", "--format=%h %s").map(
      (merge) => `a merge commit: "${merge}"; rebase onto origin/main instead of merging it in`,
    ),
  ];
  for (const problem of problems) console.error(problem);
  if (problems.length > 0) process.exit(1);
  console.log("Every commit is a tidy conventional commit.");
}
