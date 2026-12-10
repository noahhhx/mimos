import { execFileSync } from "node:child_process";
import { readdirSync } from "node:fs";
import { pathToFileURL } from "node:url";

/**
 * Prunes the pr-media branch (.agents/skills/verify-mimos/scripts/pr-media):
 * each pull request's media sits in pr-<number>/, and a pull request closed
 * or merged more than `days` ago loses it. The branch is rewritten to one
 * commit holding what is left, so the deleted files leave its history too
 * and clones stop fetching them. .github/workflows/pr-media.yml runs it
 * weekly.
 */

export const DEFAULT_DAYS = 90;

export interface PullState {
  number: number;
  state: "OPEN" | "CLOSED" | "MERGED";
  closedAt: string | null;
}

/** The pull request numbers of a pr-media checkout's top-level entries (pr-<n>). */
export function pullDirs(names: string[]): number[] {
  return names
    .map((name) => /^pr-(\d+)$/.exec(name)?.[1])
    .filter((n): n is string => n !== undefined)
    .map(Number)
    .sort((a, b) => a - b);
}

/** The pull requests closed or merged more than `days` before `now`; an open one never expires. */
export function expired(pulls: PullState[], now: Date, days: number): number[] {
  const cutoff = now.getTime() - days * 24 * 60 * 60 * 1000;
  return pulls
    .filter((pull) => pull.state !== "OPEN" && pull.closedAt !== null && Date.parse(pull.closedAt) < cutoff)
    .map((pull) => pull.number);
}

function usage(): never {
  console.error("usage: pr-media-prune.ts --dir <pr-media checkout> [--days <n>] [--dry-run]");
  process.exit(2);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const args = process.argv.slice(2);
  let dir: string | undefined;
  let days = DEFAULT_DAYS;
  let dryRun = false;
  for (let i = 0; i < args.length; i++) {
    if (args[i] === "--dir") dir = args[++i];
    else if (args[i] === "--days") days = Number(args[++i]);
    else if (args[i] === "--dry-run") dryRun = true;
    else usage();
  }
  if (!dir || !Number.isFinite(days) || days < 0) usage();
  const run = (cmd: string, ...rest: string[]) => execFileSync(cmd, rest, { cwd: dir, encoding: "utf8" }).trim();

  const pulls: PullState[] = [];
  for (const number of pullDirs(readdirSync(dir))) {
    try {
      pulls.push(JSON.parse(run("gh", "pr", "view", String(number), "--json", "number,state,closedAt")));
    } catch {
      console.warn(`pr-${number}: no such pull request; kept`);
    }
  }
  const prune = expired(pulls, new Date(), days);
  for (const pull of pulls) {
    const verdict = prune.includes(pull.number) ? "prune" : "keep";
    console.log(
      `pr-${pull.number}: ${pull.state.toLowerCase()}${pull.closedAt ? ` ${pull.closedAt}` : ""} → ${verdict}`,
    );
  }
  if (prune.length === 0) {
    console.log(`Nothing closed more than ${days} days ago.`);
  } else if (dryRun) {
    console.log(`Dry run: would prune ${prune.length} pull request(s).`);
  } else {
    const before = run("git", "rev-parse", "HEAD");
    run("git", "rm", "-r", "-q", ...prune.map((n) => `pr-${n}`));
    const tree = run("git", "write-tree");
    const commit = run(
      "git",
      "commit-tree",
      tree,
      "-m",
      `chore: prune media of pull requests closed over ${days} days ago (${prune.map((n) => `#${n}`).join(", ")})`,
    );
    // A root commit, so the pruned files leave the branch's history; the lease
    // refuses the push if pr-media moved (an upload) since the checkout.
    run("git", "push", `--force-with-lease=refs/heads/pr-media:${before}`, "origin", `${commit}:refs/heads/pr-media`);
    console.log(`Pruned ${prune.length} pull request(s); pr-media is now ${commit.slice(0, 7)}.`);
  }
}
