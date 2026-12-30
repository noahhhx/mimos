import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { pathToFileURL } from "node:url";

export type Violation = { rule: string; fix: string; path: string; line: number; text: string };

type Rule = {
  name: string;
  fix: string;
  applies: (path: string) => boolean;
  /** `block` is the CSS selector line the match sits under, if any. */
  matches?: (line: string, block: string) => boolean;
};

const BUILD_MANIFEST = /(^|\/)(pom\.xml|package\.json|[^/]*\.gradle\.kts|libs\.versions\.toml)$/;

const USER_FACING_COPY = [
  /^apps\/web\/src\/.*\.(tsx?|css)$/,
  /^apps\/mobile\/shared\/src\/commonMain\/.*\.kt$/,
  /^apps\/mobile\/androidApp\/src\/main\/res\/.*\.xml$/,
  /^(apps\/api|core\/[^/]+|integrations\/[^/]+)\/src\/main\/java\/.*\.java$/,
  /^core\/core-recipes\/src\/main\/resources\/library\/.*\.json$/,
  /^plugins\/[^/]+\/src\/(?!.*\.test\.ts$).*\.ts$/,
  /^deploy\/keycloak\/themes\/.*\.(css|js|ftl|properties)$/,
];

const USER_DOCS = /^(CHANGELOG\.md|docs\/((index|self-hosting)\.md|(guide|plugins)\/.*\.md))$/;

/**
 * The blocks that may transition or animate (ADR-0017, ADR-0040): the wheel,
 * a button's press, the profile menu and meal picker, the plan's phone sheet,
 * ticking off, the admin mode switch (ADR-0046), plugin panels, the theme
 * crossfade, a loading picture, and the rules that turn motion off (keyboard
 * input, reduced motion).
 */
const MOTION_ALLOWED =
  /^(\.wheel|::view-transition|:root\[data-input="keyboard"\]|@media \(prefers-reduced-motion|(\.button|\.profile-panel|\.picker|\.inspector-sheet|\.tick|\.tick-box|\.tick-text|\.switch|\.week-panel-body|\.week-panel-sign|\.fade-in)(?![\w-]))/;

const isCopy = (path: string) => USER_FACING_COPY.some((pattern) => pattern.test(path));
const isCopyOrDocs = (path: string) => isCopy(path) || USER_DOCS.test(path);

export const RULES: Rule[] = [
  {
    name: "no em-dash in user-facing copy",
    fix: "rewrite the sentence with a period, comma, colon, or semicolon (en dashes are fine for ranges)",
    applies: isCopyOrDocs,
    matches: (line) => line.includes("\u2014"),
  },
  {
    name: "straight quotes in user-facing copy",
    fix: "use \" and ' instead of curly quotes or &ldquo; entities (docs/design/index.md, Words)",
    applies: isCopyOrDocs,
    matches: (line) => /[\u201c\u201d\u2018\u2019]|&[lr][sd]quo;/.test(line),
  },
  {
    name: "errors say what failed",
    fix: 'write "Could not <verb> <thing>.", such as "Could not save the recipe." (docs/design/index.md, Words)',
    applies: isCopy,
    matches: (line) => /API rejected/.test(line),
  },
  {
    name: "no filler in user-facing copy",
    fix: 'cut it: "Sign in to…" not "You need to sign in to…", "its admin" or "your server" not "whoever runs it" or "this Mimos", and no please, successfully, or simply (docs/design/index.md, Words)',
    applies: isCopyOrDocs,
    matches: (line) => /\b(please|successfully|simply|you need to|whoever runs|this Mimos)\b/i.test(line),
  },
  {
    name: "say server, not instance, in the user docs",
    fix: 'a user runs Mimos on a server; call it "the server" or "your server" (docs/design/index.md, Words)',
    applies: (path) => USER_DOCS.test(path),
    matches: (line) => /\binstances?\b/i.test(line),
  },
  {
    name: "no NEXT_PUBLIC_ variables in the web app",
    fix: "read public config at runtime through src/lib/config.ts and /runtime-config.js (ADR-0012)",
    applies: (path) => path.startsWith("apps/web/"),
    matches: (line) => line.includes("NEXT_PUBLIC_"),
  },
  {
    name: "no literal colors in web components",
    fix: "use a token from src/app/globals.css (ADR-0008)",
    applies: (path) => /^apps\/web\/src\/.*\.(tsx?|css)$/.test(path) && path !== "apps/web/src/app/globals.css",
    matches: (line) => /#[0-9a-fA-F]{3,8}\b|\brgba?\(|\bhsla?\(/.test(line),
  },
  {
    name: "no motion or rounded corners in the web app",
    fix: "Evening Kitchen has straight edges, and motion only where ADR-0040 lists it: the wheel, a button's press, the profile menu and meal picker, the plan's phone sheet, ticking off, the admin mode switch, plugin panels, the theme crossfade and a loading picture (ADR-0008, ADR-0017, ADR-0040, ADR-0046). A new case needs an ADR and an entry in MOTION_ALLOWED",
    applies: (path) => /^apps\/web\/src\/.*\.(tsx?|css)$/.test(path),
    matches: (line, block) =>
      (/\b(transition|animation)(-[a-z-]+)?\s*:|@keyframes|\btransition(Property|Duration)?\s*:/.test(line) &&
        !/:\s*none\s*[;}]?\s*$/.test(line) &&
        !MOTION_ALLOWED.test(block.trimStart())) ||
      /\bborder(-[a-z-]+)?-radius\s*:(?!\s*0(px)?\s*([;!}]|$))/.test(line) ||
      /\bborderRadius\s*:(?!\s*0\b)/.test(line),
  },
  {
    name: "no cloud-provider SDKs",
    fix: "use only containers, Postgres, an S3-compatible API, and standard OIDC; never a provider's own API (ADR-0031)",
    applies: (path) => BUILD_MANIFEST.test(path),
    matches: (line) =>
      /com\.google\.cloud|com\.azure|com\.amazonaws|@google-cloud\/|@azure\/|firebase|@aws-sdk\/(?!client-s3\b)/.test(
        line,
      ),
  },
  {
    name: "no source directory named target",
    fix: "rename the package: .gitignore and .dockerignore drop every target directory as build output",
    applies: (path) => /\/src\/(.+\/)?target\//.test(path),
  },
];

function blankComments(text: string): string {
  const blank = (comment: string) => comment.replace(/[^\n]/g, " ");
  return text
    .replace(/\/\*[\s\S]*?\*\//g, blank)
    .replace(/<!--[\s\S]*?-->/g, blank)
    .replace(/<#--[\s\S]*?-->/g, blank)
    .replace(/(^|[^:"'\\])\/\/.*$/gm, (_, before: string) => before);
}

export function check(path: string, text: string): Violation[] {
  const rules = RULES.filter((rule) => rule.applies(path));
  if (rules.length === 0) return [];
  const original = text.split("\n");
  const code = blankComments(text).split("\n");
  return rules.flatMap((rule) => {
    const { matches } = rule;
    if (!matches) return [{ rule: rule.name, fix: rule.fix, path, line: 1, text: path }];
    let block = "";
    return code.flatMap((line, i) => {
      // The innermost selector, so a rule nested in @media is judged by its own.
      if (/^\s*\S.*\{\s*$/.test(line)) block = line;
      else if (/^\s*\}/.test(line)) block = "";
      return matches(line, block)
        ? [{ rule: rule.name, fix: rule.fix, path, line: i + 1, text: (original[i] ?? "").trim() }]
        : [];
    });
  });
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const files = execFileSync("git", ["ls-files", "-z"], { encoding: "utf8" }).split("\0").filter(Boolean);
  const found = files.flatMap((path) =>
    RULES.some((rule) => rule.applies(path)) ? check(path, readFileSync(path, "utf8")) : [],
  );
  for (const v of found) console.error(`${v.path}:${v.line}: ${v.rule}: ${v.fix}\n    ${v.text}`);
  if (found.length > 0) process.exit(1);
  console.log(`Repository rules hold across ${files.length} tracked files.`);
}
