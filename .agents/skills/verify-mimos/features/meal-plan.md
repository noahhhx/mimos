# Meal plan

The Plan page is a week ledger: a table of days by meal slots. A user fills
a slot with a recipe or a single food (searched, or scanned by barcode),
sets amounts in the inspector, and sees each day's planned calories against
its target. Households share a week. The Country of the Week plugin
suggests a cuisine for the week.

## Sub-features

- `plan-recipe`: `Add <Slot> for <day>` opens the dialog `Pick a meal`, and a pick fills the cell.
- `plan-food`: plan a catalog food (banana) or a barcode product without a recipe.
- `plan-totals`: each day's `Planned for <day>: <kcal> of <target> kcal` updates live.
- `plan-notes`: the Notes row: `Add note for <day>` opens the inspector's `Note`, `From`, and `To`; a run of days is one chip that carries into the next week.
- `plan-week-nav`: `Week of <date>`, with previous and next weeks.
- `plan-shared-week`: household members see and plan the same week (the `Whose meals` tabs).
- `plan-country-week`: opt in on Plugins, spin the wheel, choose or change a country.
- `plan-history`: the picker's `Filter` group (`Longest ago`, `Most often`, `Not logged`, all off on open) and, for a selected planned recipe, the inspector's `Last eaten` section. Android: `$S/harness mobile flow recipe-history`.
- `plan-options`: a recipe with options asks for them in the picker, lists them under its name in the plan, and saves each change in its details. Android: `$S/harness mobile flow recipe-options`.
- `calorie-displays`: the picker rows' `kcal per serving` and the inspector's `kcal per serving` line.
- `plan-fuel`: training-day targets from the fuel profile and intervals.icu.

## How to get to it (user POV)

- From the app nav, click the link `Plan` (`/app/plan`).
- From the Kitchen home's week rail.
- From `/app/plugins`, turn on Country of the Week. The plan then shows
  the group `Plugins for this week`.

## Driving it with the harness

Preconditions:

- Baseline from the [index](./README.md). Use a registered account for an
  empty week (the scenarios do this). The open-food-facts fake is up
  (doctor checks it).

- **Plan foods.** `$S/harness ui plan-food`. In a fresh account's week it
  plans a banana as Monday's snack through `Pick a meal`, scans Marmite by
  the typed barcode `50184453`, sees the totals change, generates the
  shopping list with the banana, and logs the snack. Expect `Banana,
  2 pieces` on `/app/log`.
- **Second view.** In the same scenario, `apiAs(page)("GET",
  "/api/v1/plans/<monday>")` returns an entry with `food.catalogSlug ===
  "banana"` and no `recipeId`. From outside, run `$S/harness sql "select
  count(*) from meal_plan_entry where created_at > now() - interval '10
  minutes'" --run latest`.
- **Calorie displays.** `$S/harness ui calorie-displays`. In a fresh account with a calculated recipe (497 kcal a serving) and a typed one without calories, it proves `· 2 servings · 497 kcal per serving` in the picker (none for the typed one), the line `497 kcal per serving` in the inspector's first section, and each ingredient's calories on the recipe page, scaling with `More servings`. Screenshots at desktop and 390 px land in the run.
- **Recipe history.** `$S/harness ui recipe-history`. In a fresh account with recipes logged on past days through the API, it proves the plain picker list, each filter, turning one off, a typed search under a filter, the failed load, and the inspector section before and after `Log`. Screenshots at desktop and 390 px, light and dark, land in the run.
- **Food search.** `$S/harness ui food-search`. In a fresh account with
  `Fresh egg pasta` and `Salt and pepper chicken` (an egg line), typing
  `egg` in `Pick a meal`, the recipe form's `Ingredient 1 name`, and the
  Log's `What` offers `Egg` before `Fresh egg pasta`, and never the
  chicken. Screenshots of each picker, the plan one also at 390 px, land in
  the run.
- **Notes.** `$S/harness ui plan-notes`. In a fresh account it adds a
  note on Wednesday and a holiday from Friday to next Tuesday, stacks a
  third note under the holiday, steps to next week to see the holiday
  clipped, then edits and removes. `apiAs(page)("GET",
  "/api/v1/plans/<monday>")` lists them under `notes`.
- **Totals.** `$S/harness ui planned-totals --run latest`.
- **Shared week.** `$S/harness ui shared-week --run latest` and
  `$S/harness ui household --run latest`.
- **Country of the Week.** `$S/harness ui plugin-opt-in --run latest`, then
  `$S/harness ui country-wheel --run latest`.
- **Fuel.** `$S/harness ui fuel-profile`, `fuel-targets`, and
  `intervals-icu`, each with `--run latest`.
- **Options.** `$S/harness ui recipe-options --run latest`, steps from
  `the meal picker asks for a recipe's options` on. In the picker, a recipe
  with options shows `Version` (a select) or its tiles and a `Plan` button
  instead of planning at once; a recipe without options plans in one click.
  The ledger entry lists the picks (`Oily`, `Oil, Salt`). In the inspector,
  `Version` or the tiles save each change (PATCH `optionIds` in the HAR), the
  `kcal per serving` line follows, and the title link ends in
  `?options=<uuid>`. Second view: `$S/harness api GET /api/v1/plans/<monday>
  --run latest` lists each entry's `options`, and `POST
  /api/v1/plans/<monday>/shopping-list` has the picked options'
  ingredients.
- **Kitchen rail.** `$S/harness ui kitchen-home --run latest`. It plans
  the week's earlier evenings and restores them.

## Gotchas

- Days count from Monday in the browser's local time zone
  (`browserWeek()`). A run near midnight or on a Sunday crosses weeks, so
  compute dates the way the fixture does.
- Use the `planLedger(page)` helper in `fixtures.ts` instead of new selectors.
  Cells show names only; amounts live in the inspector
  (`complementary "Details"`).
- The seed has one cuisine, Italy, so country-dependent journeys choose
  `IT`. A random spin may land elsewhere and find no suggestions.
- `plan-food` resets the Open Food Facts fake at its start.
