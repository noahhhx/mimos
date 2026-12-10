import assert from "node:assert/strict";
import { test } from "node:test";

import { hasMedia, saysNoVisibleChange, visibleChanges } from "../src/pr-evidence.ts";

test("web components, styles, public assets, and the Keycloak theme are visible; logic and tests are not", () => {
  const paths = [
    "apps/web/src/app/app/plan/page.tsx",
    "apps/web/src/app/globals.css",
    "apps/web/public/icon.svg",
    "deploy/keycloak/themes/mimos/login/login.ftl",
    "apps/web/src/lib/server-api.ts",
    "apps/web/src/components/recipe-list.test.tsx",
    "apps/api/src/main/java/Foo.java",
    "apps/web/package.json",
  ];
  assert.deepEqual(
    visibleChanges(paths, () => undefined),
    paths.slice(0, 4),
  );
});

test("Android resources and Kotlin with a composable are visible; other Kotlin is not", () => {
  const files: Record<string, string> = {
    "apps/mobile/shared/src/commonMain/kotlin/plan/PlanScreen.kt": "@Composable\nfun PlanScreen() {}",
    "apps/mobile/shared/src/commonMain/kotlin/plan/PlanRepository.kt": "class PlanRepository",
    "apps/mobile/shared/src/commonTest/kotlin/plan/PlanScreenTest.kt": "@Composable fun x() {}",
  };
  const paths = [
    ...Object.keys(files),
    "apps/mobile/androidApp/src/main/res/values/strings.xml",
    "apps/mobile/shared/src/commonMain/composeResources/drawable/logo.xml",
  ];
  assert.deepEqual(
    visibleChanges(paths, (path) => files[path]),
    [paths[0], paths[3], paths[4]],
  );
});

test("an image, a video, or a link to one shows the change", () => {
  for (const body of [
    "![plan page](https://raw.githubusercontent.com/o/r/pr-media/pr-1/plan.png)",
    '<img width="400" src="x.png">',
    "<video src=x controls></video>",
    "Recording: https://example.com/flow.webm",
    "https://github.com/user-attachments/assets/0b8e7c1a-1234",
  ]) {
    assert.equal(hasMedia(body), true, body);
  }
  for (const body of ["", "Adds a button.", "see [the docs](https://example.com/docs)", "![]()"]) {
    assert.equal(hasMedia(body), false, body);
  }
});

test("No visible change needs a reason on its own line", () => {
  assert.equal(saysNoVisibleChange("Refactor.\n\nNo visible change: moves a hook, the page renders the same."), true);
  assert.equal(saysNoVisibleChange("no visible change: types only"), true);
  assert.equal(saysNoVisibleChange("No visible change:"), false);
  assert.equal(saysNoVisibleChange("There is no visible change: maybe"), false);
});
