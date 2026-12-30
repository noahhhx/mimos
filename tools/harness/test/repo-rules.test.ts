import assert from "node:assert/strict";
import { test } from "node:test";

import { check } from "../src/repo-rules.ts";

const rulesBroken = (path: string, text: string) => check(path, text).map((v) => `${v.rule} at ${v.line}`);

test("an em-dash in a web string, an app string, a seed recipe, or an API message fails", () => {
  assert.deepEqual(rulesBroken("apps/web/src/app/page.tsx", "const a = 1;\n<p>Plan — then cook</p>"), [
    "no em-dash in user-facing copy at 2",
  ]);
  assert.equal(rulesBroken("apps/mobile/shared/src/commonMain/kotlin/A.kt", 'Text("a — b")').length, 1);
  assert.equal(
    rulesBroken("core/core-recipes/src/main/resources/library/library-seed.json", '{"t":"a — b"}').length,
    1,
  );
  assert.equal(rulesBroken("apps/api/src/main/java/X.java", 'throw new IllegalArgumentException("a — b");').length, 1);
  assert.equal(rulesBroken("deploy/keycloak/themes/mimos/login/resources/js/theme.js", 'label = "a — b";').length, 1);
});

test("an em-dash in a comment, a developer doc, or a test passes, and in the user guide fails", () => {
  const commented = "// a — b\nconst url = 'http://x'; // c — d\n/**\n * e — f\n */\n{/* g — h */}\n<!-- i — j -->";
  assert.deepEqual(rulesBroken("apps/web/src/app/page.tsx", commented), []);
  assert.deepEqual(rulesBroken("docs/decisions/adr-0001-backend-module-layout.md", "a — b"), []);
  assert.deepEqual(rulesBroken("plugins/country-week/src/wheel.test.ts", '"a — b"'), []);
  assert.deepEqual(rulesBroken("docs/guide/index.md", "a — b"), ["no em-dash in user-facing copy at 1"]);
  assert.deepEqual(rulesBroken("CHANGELOG.md", "a — b"), ["no em-dash in user-facing copy at 1"]);
});

test("a curly quote or quote entity in copy or the guide fails, and a straight one passes", () => {
  assert.deepEqual(rulesBroken("apps/web/src/components/x.tsx", "<p>Nothing matches “{q}”.</p>"), [
    "straight quotes in user-facing copy at 1",
  ]);
  assert.equal(rulesBroken("apps/web/src/components/x.tsx", "<span>+ Add &ldquo;{t}&rdquo;</span>").length, 1);
  assert.equal(rulesBroken("docs/guide/recipes.md", "Tap “Save”.").length, 1);
  assert.deepEqual(rulesBroken("apps/web/src/components/x.tsx", '<p>Nothing matches "{q}".</p>'), []);
});

test("an error that blames the API fails", () => {
  assert.deepEqual(
    rulesBroken("apps/mobile/shared/src/commonMain/kotlin/A.kt", 'Notice("The API rejected the request.")'),
    ["errors say what failed at 1"],
  );
  assert.deepEqual(rulesBroken("apps/web/src/app/page.tsx", 'setError("Could not load the recipe.");'), []);
});

test("filler in copy or the guide fails, and the same words in a comment pass", () => {
  assert.deepEqual(
    rulesBroken("apps/web/src/app/page.tsx", "<SignInPrompt>You need to sign in to plan meals.</SignInPrompt>"),
    ["no filler in user-facing copy at 1"],
  );
  assert.equal(rulesBroken("apps/web/src/app/page.tsx", '"Please try again."').length, 1);
  assert.equal(
    rulesBroken("apps/mobile/shared/src/commonMain/kotlin/A.kt", '"Ask whoever runs it to update."').length,
    1,
  );
  assert.equal(rulesBroken("docs/guide/plugins.md", "Plugins installed on this Mimos.").length, 1);
  assert.deepEqual(rulesBroken("apps/web/src/lib/share.ts", "/** The link to give someone, on this Mimos. */"), []);
});

test("instance in the user docs fails, and in code passes", () => {
  assert.deepEqual(rulesBroken("docs/self-hosting.md", "Run your own instance."), [
    "say server, not instance, in the user docs at 1",
  ]);
  assert.deepEqual(rulesBroken("apps/web/src/lib/household.ts", "const instance = new URL(origin);"), []);
});

test("an en dash for a range passes", () => {
  assert.deepEqual(rulesBroken("apps/web/src/app/page.tsx", "<p>20–25 minutes</p>"), []);
});

test("a NEXT_PUBLIC_ variable anywhere in the web app fails", () => {
  assert.deepEqual(rulesBroken("apps/web/next.config.ts", "process.env.NEXT_PUBLIC_API_URL"), [
    "no NEXT_PUBLIC_ variables in the web app at 1",
  ]);
});

test("a literal color in a component fails, and globals.css may define them", () => {
  assert.equal(rulesBroken("apps/web/src/components/Card.tsx", 'style={{ color: "#c2410c" }}').length, 1);
  assert.equal(rulesBroken("apps/web/src/components/card.css", "border: 1px solid rgba(0, 0, 0, 0.1);").length, 1);
  assert.deepEqual(rulesBroken("apps/web/src/app/globals.css", "--accent: #c2410c;"), []);
  assert.deepEqual(rulesBroken("apps/web/src/components/Card.tsx", 'style={{ color: "var(--accent)" }}'), []);
});

test("a source package named target fails once per file", () => {
  assert.deepEqual(rulesBroken("core/core-fueling/src/main/java/io/x/target/A.java", "a\nb"), [
    "no source directory named target at 1",
  ]);
  assert.deepEqual(rulesBroken("core/core-fueling/src/main/java/io/x/targets/A.java", "a"), []);
});

test("motion or a rounded corner in the web app fails, except the plugin wheel's spin", () => {
  const css =
    ".card {\n  transition: opacity 0.2s;\n  border-radius: 4px;\n}\n.wheel-disc.turning {\n  transition: transform 3s;\n}\n.flat {\n  border-radius: 0;\n}";
  assert.deepEqual(rulesBroken("apps/web/src/app/globals.css", css), [
    "no motion or rounded corners in the web app at 2",
    "no motion or rounded corners in the web app at 3",
  ]);
  assert.equal(rulesBroken("apps/web/src/components/x.tsx", "<div style={{ borderRadius: 6 }} />").length, 1);
  assert.equal(rulesBroken("apps/web/src/app/globals.css", "@keyframes pulse {").length, 1);
});

test("the motion ADR-0040 lists passes; the same transition elsewhere fails", () => {
  const allowed = [
    ".button {\n  transition: transform 140ms;\n}",
    ".profile-panel[data-leaving] {\n  transition-duration: 110ms;\n}",
    ".picker {\n  transition: opacity 150ms;\n}",
    ".inspector-sheet {\n  transition: transform 420ms;\n}",
    ".tick input:checked + .tick-box svg {\n  transition: stroke-dashoffset 200ms;\n}",
    ".switch > span {\n  transition: transform 160ms;\n}",
    ".week-panel-body {\n  transition: grid-template-rows 240ms;\n}",
    ".fade-in {\n  transition: opacity 320ms;\n}",
    "::view-transition-old(root) {\n  animation-duration: 260ms;\n}",
    ':root[data-input="keyboard"] .picker {\n  transition-duration: 0s;\n}',
    "@media (prefers-reduced-motion: reduce) {\n  .tick-text {\n    transition-duration: 0s;\n  }\n}",
    "@media (max-width: 1099px) {\n  .inspector-sheet {\n    transition: transform 420ms;\n  }\n}",
  ].join("\n");
  assert.deepEqual(rulesBroken("apps/web/src/app/globals.css", allowed), []);
  assert.deepEqual(rulesBroken("apps/web/src/app/globals.css", ".button-row {\n  transition: transform 1s;\n}"), [
    "no motion or rounded corners in the web app at 2",
  ]);
  assert.equal(rulesBroken("apps/web/src/app/globals.css", ".switch-row {\n  transition: opacity 1s;\n}").length, 1);
  assert.equal(rulesBroken("apps/web/src/app/globals.css", ".picker-results {\n  transition: all 1s;\n}").length, 1);
  assert.equal(
    rulesBroken("apps/web/src/app/globals.css", ".picker-options {\n  transition: opacity 1s;\n}").length,
    1,
  );
  assert.equal(
    rulesBroken(
      "apps/web/src/app/globals.css",
      "@media (max-width: 1099px) {\n  .ledger {\n    transition: opacity 1s;\n  }\n}",
    ).length,
    1,
  );
});

test("a cloud-provider SDK in a build manifest fails; an S3 client does not", () => {
  assert.equal(rulesBroken("apps/web/package.json", '"@google-cloud/storage": "1.0.0"').length, 1);
  assert.equal(rulesBroken("apps/api/pom.xml", "<groupId>com.azure</groupId>").length, 1);
  assert.deepEqual(rulesBroken("apps/api/package.json", '"@aws-sdk/client-s3": "3.0.0"'), []);
});
