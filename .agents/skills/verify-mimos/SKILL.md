---
name: verify-mimos
description: Prove a Mimos change works by driving the real app — the Next.js web app at localhost:3000 (primary), its REST API at :8080, and, when the change touches it, the Android app — on an isolated local compose stack (project mimos-verify) through the repo's harness. Use before reporting a user-facing change as done, when asked to verify, demo, or check a feature end to end, or to confirm a bug fix on the running stack.
---

# Verify Mimos

Mimos is a recipe app: a public recipe library, and behind sign-in a
Kitchen home, personal recipes, a weekly meal plan, a shopping list, and a
food log. Users touch the web app (`apps/web`); the Android app
(`apps/mobile`) is secondary. Both talk to the API (`apps/api`), with
Keycloak for sign-in and Postgres for data.

You drive it with the repo's harness (`tools/harness`, reference
`docs/harness/usage.md`) through this skill's wrapper, which pins every
compose call to project **`mimos-verify`**: its own containers, images, and
database volume. The developer's own `mimos` stack and its data are never
touched. Ports are fixed (web 3000, API 8080, Keycloak 8081, Postgres 5432,
fakes 8090/8091), so **only one stack runs at a time**. If doctor says
another project holds the ports, stop and tell the user; never stop their stack.

The helpers are at `.agents/skills/verify-mimos/scripts/` and run from any
directory. Below, `S=.agents/skills/verify-mimos/scripts`, run from the repo root.

| Helper | Does |
| --- | --- |
| `$S/launch [--fresh] [--no-debug] [--observability]` | Port check, optional DB wipe, `harness up --debug` (rebuilds images from the working tree), then polls doctor until usable. |
| `$S/observability` | Proves the monitoring contract on a stack launched with `--observability`: metrics only on :8082, a known trace across web and API in Tempo, one scrubbed error event in the sink. Exit 0 holds, 1 broken. |
| `$S/doctor [--ports]` | Read-only readiness check. Exit 0 ready, 1 not ready (`FAIL` lines), 2 someone else's stack. |
| `$S/harness <cmd> …` | `devenv shell -- harness <cmd>` with `COMPOSE_PROJECT_NAME=mimos-verify`. Use it for **every** harness command in a verification. |
| `$S/cleanup [--keep-data]` | `harness reset` (or `down`) for mimos-verify only; evidence stays. |
| `$S/pr-media <pr> <file>...` | Uploads screenshots or videos to the `pr-media` branch and prints Markdown for the PR description. A weekly workflow deletes them 90 days after the PR closes. |

## Launch

```sh
$S/launch --fresh      # empty database: migrations + seed library + realm users, from scratch
$S/launch              # reuse mimos-verify's existing database
```

`harness up` builds every image from the working tree, starts the stack with
the fakes (intervals.icu, Open Food Facts) and the debug overlay, and waits
for healthchecks. Ready means `launch` printed `Ready: drive it.`: the API
answers `UP` (Flyway ran), user `test` gets a token, `/api/v1/me` is 200,
the seed library is non-empty, and `/recipes` renders. A first build takes
minutes (Maven and Next.js); later ones hit the layer cache. `--no-debug` gives
CI's shape. Use it only when a debug-overlay difference matters.

Your code changes reach the stack only through a rebuild: after editing,
rerun `$S/launch` (doctor flags an image as `stale` if you forget).

Monitoring (only when the change touches api or web instrumentation,
compose env, the management port, error reporting, or Android
`ErrorReporting`): launch with `--observability`, run `$S/observability`, and
quote its output as evidence. A failing line is a finding, not flakiness.
`cleanup` removes the overlay's services too.

Mobile (only when the change touches `apps/mobile`): after launch,
`$S/harness mobile up` (needs `/dev/kvm`; builds and installs the debug
APK), then `$S/harness mobile flow <name>` (flows in `apps/mobile/flows/`).
Never delete `.harness/android/`: it is the emulator's storage.

## Doctor

```sh
$S/doctor
```

Run it first whenever anything looks off, and before reporting results. It
checks: which compose project owns each port; that every mimos-verify
service is running and healthy and was started from this checkout; API
health, the Keycloak realm, a real password-grant token for `test`, the
seed library, and the web page; and that no image is stale against the
working tree (`harness status`). It writes nothing.

## Drive

Accounts: `test` / `mimos-test` and `test2` / `mimos-test` exist in the
realm. For state that must start empty, register a fresh account (the
`register()` fixture, or `$S/harness user create`, which prints
`MIMOS_USER=user-…`, password `mimos-test`, usable with `--as`).

**Browser (primary).** Proof is a Playwright scenario run by the harness:

```sh
$S/harness ui <scenario>               # tools/harness/scenarios/<scenario>.spec.ts, headless Chromium
$S/harness ui <scenario> --as test2
$S/harness ui <scenario> --run latest  # append to the current run folder
```

- An existing scenario that covers the feature: run it. The feature map
  names them.
- New behavior: write `tools/harness/scenarios/<name>.spec.ts` following
  `docs/harness/step-2-browser.md#writing-a-scenario`: import `test`,
  `expect`, `register`, `apiAs`, `planLedger` from `./fixtures.ts`; start
  from `loggedInPage` or `register(page, …)`; one test, phases in
  `test.step`; timestamped names; `role=alert` scoped to `main`. Keep it:
  CI runs every scenario, and the repo expects the reproduction to stay as a
  regression test.
- Selectors: roles and accessible names. The app nav is
  `getByRole("navigation", { name: "App" })` with links `Kitchen`,
  `Recipes`, `Plan`, `Shopping`, `Log`; the signed-in landmark is the
  heading `This week`.
- Extra captures inside a scenario: `page.screenshot({ path:
  test.info().outputPath("<what>.png") })` and `await
  expect(locator).toMatchAriaSnapshot()` or `locator.ariaSnapshot()` written
  to `test.info().outputPath(...)`.
- Exploring before writing a scenario: the Playwright MCP server in
  `.mcp.json` (repo root). Exploration is not proof.

**API.** `$S/harness api GET /api/v1/recipes` (as `test`; `--as`, `--anon`,
`--body file.json`, `-H Name:Value`). Exit 1 on status ≥ 400. Paths are in
`contracts/api/openapi.yaml`. Use it for setup and for a second view of
stored state, not as a stand-in for the UI path the user takes.

**Database (side effects).** `$S/harness sql "select title from recipe
where owner_profile_id is not null order by created_at desc limit 5"`. It is
read-only unless `--write`. Tables: `recipe`, `recipe_ingredient`,
`meal_plan`, `meal_plan_entry`, `shopping_list`, `shopping_list_item`,
`meal_log`, `user_profile` (keyed by `subject_id`), `household`,
`recipe_share`, `recipe_collection`, `plugin_opt_in`.

**When it fails.** Read `summary.md`, then `$S/harness logs --request-id
<id> --run latest` and `$S/harness diag --run latest`. Breakpoints: `$S/harness debug break
Class:line --then "ui <scenario>"`. Full loop in the `mimos-harness` skill.

## Evidence

Every evidence command writes `.harness/runs/<UTC>-<command>/`, and
`.harness/runs/latest` links to the newest run. That directory is gitignored
and survives cleanup. Group one verification into one run: start it with the
first command, then pass `--run latest` (or the folder name) to the rest.

| Source | File in the run |
| --- | --- |
| Overview: failing step, every API call with request ID, failed requests in full | `summary.md` |
| Browser | `browser/<scenario>/…/trace.zip` (`npx playwright show-trace`), `network.har`, `console.jsonl`, screenshots, video on failure |
| API | `api/exchanges.jsonl` |
| DB | `sql/<n>.txt` |
| Logs and diagnostics | `logs/*.log`, `diag/` |
| Mobile | `mobile/flows/<name>/` (`report.xml`, screenshots, `app-requests.log`) |

Proof standards:

- Drive the real user path: the same buttons, links, and forms a user
  reaches from the nav, signed in through the real Keycloak form. Setting up
  preconditions through the API is fine. The behavior under test is not.
- Capture the action and the result: a screenshot or ARIA snapshot before
  and after, plus the HAR showing the request it sent.
- Check the side effect from a second view: reload the page, reopen the
  item from its list, or `$S/harness sql` / `$S/harness api GET`.
- Fakes stand in only for third-party services (intervals.icu, Open Food
  Facts), where the production boundary already isolates them. Never fake
  the API, Keycloak, or Postgres.
- A failing run is evidence too: report it with its `summary.md` path.
- Report the run folder path(s) and the scenario name(s) with your result.
- A pull request with a visible change (web, Android, Keycloak theme) shows
  it in its description, and CI checks that (`AGENTS.md`). Take the
  screenshots from the run, adding `page.screenshot` at phone (390 px) and
  desktop width where layout changed. For a video of a passing run, add
  `test.use({ video: "on" })` to the scenario while you record, since
  videos are kept only on failure by default. Then run
  `$S/pr-media <pr> <file>...` and paste its output under "Screenshots or
  video". Upload after `gh pr create`, which gives you the number, then
  `gh pr edit <pr> --body-file <file>`.
- `harness prune` keeps the newest 50 runs and any from the last 7 days. To
  keep a proof longer, copy its run folder out of `.harness/runs/`.

## Cleanup

```sh
$S/cleanup              # stop mimos-verify and delete its DB volume
$S/cleanup --keep-data  # stop it but keep the DB for the next launch
```

Cleanup acts only on project mimos-verify, by compose label. It never runs
`docker kill`/`rm` by name and never touches `mimos`, `mimos-release`,
`.harness/android/`, or `.harness/runs/`. Run it after every verification,
including failed attempts. If you started the emulator, also run `$S/harness
mobile down`. Scenarios you wrote stay in `tools/harness/scenarios/`.
Delete only throwaway ones you did not mean to keep.

## Feature map

`features/README.md` indexes the user-facing features and how to prove
each. Read the matching file before driving. If a change adds or alters a
feature, update its file (or add one) in the same change.
