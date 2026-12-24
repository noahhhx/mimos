# Food log

The Log page records what a user actually ate: a library or personal recipe
counted in servings, a custom item with typed calories, an ingredient by
weight, or a packaged product found by barcode. Each day lists its entries
and totals.

## Sub-features

- `log-recipe`: pick from the `What` search (`Library · <n> kcal per serving`), set `Servings`, and see `Comes to <n> kcal`.
- `log-custom`: type a name and `Calories`, then `Log meal`.
- `log-delete`: an entry's `Delete` button removes it.
- `log-barcode`: the scan dialog with a typed barcode or the fake camera, for unknown products, outages, and serving sizes.
- `log-from-plan`: `Log` on a planned meal in the plan inspector.
- `log-options`: a recipe with options offers them under `What`; the total includes them and the entry names them.

## How to get to it (user POV)

- From the app nav, click the link `Log` (`/app/log`). The form is under the
  heading `Log something else`.
- On the Plan page, select a planned meal, then click `Log`.

## Driving it with the harness

Preconditions:

- Baseline from the [index](./README.md), with user `test` and the seed
  recipe `Shakshuka`. Barcode journeys need the open-food-facts fake.

- **Log a recipe and a custom meal.** `$S/harness ui log-recipe`. It types
  `shaksh` into `What` and picks the option `Shakshuka` with `Library ·`.
  The `Calories` field disappears and `Servings` shows `1`. Set `1.5`;
  the `.log-total` text reads `Comes to <n> kcal`. After `Log meal`, a row
  with `Shakshuka` and `(1.5 servings)` appears. A custom `Harness snack
  <stamp>` logged at `210` shows `210 kcal`. Both are deleted at the end.
- **Second view.** `log-recipe` deletes what it logs, so prove
  persistence with the logs that stay. After `plan-food`, run
  `$S/harness sql "select description, servings, calories, logged_at from
  meal_log where description like 'Banana%' order by logged_at desc limit
  1" --run latest`, which shows the row just logged. For `test`'s own logs,
  `$S/harness api GET "/api/v1/logs?from=<date>&to=<date>" --run latest`
  works too. `from` and `to` are required, inclusive, and at most 62 days
  apart. `--as` takes only `test`, `test2`, or a `harness user create`
  account, not one a scenario registered. For a new log journey, have the
  scenario reload `/app/log` and assert the row before it deletes anything.
- **Options.** `$S/harness ui recipe-options --run latest`, steps `logging
  from the inspector` and `the Log page offers`. From the inspector, `Log`
  sends `optionIds` and the entry reads `<title> (Oily)` with the picked
  version's calories added. On `/app/log`, picking a recipe with options
  shows its `Version` select or tiles, and `.log-total` rises when one is
  picked. Second view: `$S/harness api GET "/api/v1/logs?from=<date>&to=<date>"
  --run latest`.
- **Barcode.** `$S/harness ui log-barcode --run latest`. It uses full
  Chromium and the fake camera. Expect 30 g of Nutella logged, with no
  request to any host other than localhost in the HAR.
- **From the plan.** `$S/harness ui plan-food --run latest`, step `log
  the snack`. The status reads `Banana logged.`

## Gotchas

- `log-recipe` counts this run's entries against what the day already
  held, because `test`'s today can carry earlier runs' logs. Don't assert an
  absolute count.
- The kcal in an option is rounded per serving, so 1.5 servings can be off
  by 1.
- `log-barcode` needs `channel: "chromium"`, since the headless shell has
  no camera. It fails on a host without the nixpkgs Chromium from devenv.
- Logs are per person, not per household. `GET /api/v1/logs` as another
  member never shows them.
