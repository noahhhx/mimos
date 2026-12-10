# Mimos verification map

This directory is the maintained source for proving Mimos's user-facing
behavior. Read this index, then use the feature's file as the recipe.
`S=.agents/skills/verify-mimos/scripts` throughout, run from the repo root.

## Baseline preconditions

- `$S/launch` (add `--fresh` for an empty database) printed `Ready: drive it.`
- `$S/doctor` exits 0. Exit 2 means someone else's stack holds the ports:
  stop and report, do not drive or stop it.
- The images include your change. Doctor reports no `stale` image.
- Realm users `test` and `test2` (password `mimos-test`) exist. The seed
  library has 13 recipes, including `Shakshuka`, `Red Lentil Dahl`, and
  `Minestrone`. The ingredient catalog includes `banana`.
- Only the mimos-verify stack is driven, never the developer's `mimos` one.

## Driving conventions

- Drive the browser with `$S/harness ui <scenario>`. A scenario is
  `tools/harness/scenarios/<scenario>.spec.ts`. To prove new behavior,
  write or extend one, and keep it.
- Prefer ARIA roles and accessible names: `getByRole`, `getByLabel`. Scope
  `role=alert` to `main`.
- Sign in through the `loggedInPage` fixture (as `test`, or `--as`). Use
  `register(page, "<name>-" + Date.now().toString(36))` when the account
  must start empty.
- Set up preconditions through `apiAs(page)` or `$S/harness api`. Never set
  up the behavior under test that way.
- Name everything a run creates with a timestamp. Reruns share the database
  until `$S/launch --fresh`.
- Put one verification in one run folder: pass `--run latest` after the
  first command.

## Proof and skip reporting

- Report the scenario name and the run folder path (`.harness/runs/<UTC>-…`).
- UI proof is the run's `summary.md` with the scenario passing, plus a
  screenshot or ARIA snapshot of the end state and the HAR request that
  caused it.
- Mutation proof needs a second view. Reload or reopen the item in the
  browser, then check `$S/harness sql "…" --run latest` or
  `$S/harness api GET … --run latest`.
- Prove each entry point you claim. If one is unreachable (no emulator,
  no `/dev/kvm`, missing seed), report the command you tried and the unmet
  precondition. Never report it as verified through another path.
- A failed scenario is reported as a failure with its `summary.md`. Do not
  loosen a scenario until it passes.

## Feature entry contract

Each feature file starts with an H1 title and one paragraph describing
what the user sees. It then has exactly four H2 sections, in this order:

1. `Sub-features`: short IDs, one line each.
2. `How to get to it (user POV)`: every entry point a user has.
3. `Driving it with the harness`: starts with `Preconditions:`, then
   labeled bullets that pair a user action with an exact command and the
   result you should observe.
4. `Gotchas`: traps that waste or invalidate a run.

## Features

- [Public recipe library](./public-library.md): the signed-out `/recipes`
  page, its search, and a recipe page. No scenario covers it yet.
- [Personal recipes](./personal-recipes.md): create, edit, scale, rate,
  picture, sort and filter, tabs, and sharing.
- [Meal plan](./meal-plan.md): the week ledger, planning recipes and
  foods, totals, and the Country of the Week plugin.
- [Shopping list](./shopping-list.md): generate from the plan, add your own
  items, and move between weeks.
- [Food log](./food-log.md): log a recipe in servings, a custom meal, or a
  scanned product.
- [Sign-in and Kitchen home](./sign-in-and-kitchen.md): Keycloak sign-in
  and registration, the profile menu, the Kitchen home, and data
  export/import.
