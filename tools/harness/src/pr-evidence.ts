import { execFileSync } from "node:child_process";
import { pathToFileURL } from "node:url";

/**
 * A pull request that changes what a user sees shows it: a screenshot or a
 * video in its description. CI runs this on every pull request, and again
 * when its description is edited (.github/workflows/pr.yml).
 */

/** How a reviewer is shown the change, and the way out for a change nobody can see. */
export const FIX =
  "add a screenshot or video of the change to the pull request's description " +
  "(.agents/skills/verify-mimos/scripts/pr-media <pr> <file>... uploads one and prints its Markdown), " +
  'or a line "No visible change: <why>" when nothing on screen differs';

const WEB = /^apps\/web\/(src\/.*\.(tsx|css)|public\/.*)$/;
const KEYCLOAK_THEME = /^deploy\/keycloak\/themes\//;
const MOBILE_RESOURCES = /^apps\/mobile\/[^/]+\/src\/[A-Za-z]*[Mm]ain\/(res|composeResources)\//;
const MOBILE_KOTLIN = /^apps\/mobile\/[^/]+\/src\/[A-Za-z]*[Mm]ain\/.*\.kt$/;
const TEST = /\.test\.tsx?$/;

/**
 * The changed files a user can see: the web app's components and styles,
 * the Keycloak theme, the Android app's resources, and Kotlin files with a
 * composable. `read` answers a file's content at the head of the change.
 */
export function visibleChanges(paths: string[], read: (path: string) => string | undefined): string[] {
  return paths.filter((path) => {
    if (TEST.test(path)) return false;
    if (WEB.test(path) || KEYCLOAK_THEME.test(path) || MOBILE_RESOURCES.test(path)) return true;
    return MOBILE_KOTLIN.test(path) && (read(path) ?? "").includes("@Composable");
  });
}

/** Whether a description shows something: an image, a video, or a link to one. */
export function hasMedia(body: string): boolean {
  return (
    /!\[[^\]]*\]\([^)\s]+/.test(body) ||
    /<(img|video)\b/i.test(body) ||
    /https?:\/\/\S+\.(png|jpe?g|gif|webp|mp4|webm|mov)\b/i.test(body) ||
    /https:\/\/github\.com\/user-attachments\/(assets|files)\//.test(body)
  );
}

/** Whether a description says nothing on screen differs, with a reason. */
export function saysNoVisibleChange(body: string): boolean {
  return /^\s*no visible change:\s*\S/im.test(body);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [range] = process.argv.slice(2);
  const [base, head] = range?.split("..") ?? [];
  if (!base || !head) {
    console.error("usage: PR_BODY=<description> pr-evidence.ts <base>..<head>");
    process.exit(2);
  }
  const git = (...args: string[]) => execFileSync("git", args, { encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });
  const paths = git("diff", "--name-only", "--diff-filter=d", `${base}...${head}`).split("\n").filter(Boolean);
  const visible = visibleChanges(paths, (path) => {
    try {
      return git("show", `${head}:${path}`);
    } catch {
      return undefined;
    }
  });
  const body = process.env.PR_BODY ?? "";
  if (visible.length === 0) {
    console.log("No file a user sees changed.");
  } else if (hasMedia(body)) {
    console.log(`${visible.length} file(s) a user sees changed; the description shows the change.`);
  } else if (saysNoVisibleChange(body)) {
    console.log(`${visible.length} file(s) a user sees changed; the description says nothing on screen differs.`);
  } else {
    console.error(`These files change what a user sees:\n${visible.map((path) => `  ${path}`).join("\n")}`);
    console.error(`The description shows none of it; ${FIX}.`);
    process.exit(1);
  }
}
