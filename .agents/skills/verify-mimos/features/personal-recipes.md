# Personal recipes

A signed-in user writes their own recipes, with title, description,
servings, times, tags, measured or unmeasured ingredients, steps, and
pictures. Nutrition is typed in or calculated from linked ingredients. The
user then edits, scales, rates, sorts, and filters recipes, groups them
into tabs, and shares them by link.

## Sub-features

- `recipe-create`: the `New recipe` form saves and lands on `/app/recipes/<uuid>`.
- `recipe-tag-suggestions`: `Tags (comma-separated)` suggests existing tags; choosing one fills it in.
- `recipe-form-errors`: per-row errors, browser-blocked input, and Enter submits.
- `recipe-edit`: edit or cancel, with repeated tags, partial nutrition, and unmeasured lines.
- `recipe-nutrition`: lines link to catalog ingredients, and totals update as you type.
- `recipe-scale`: the servings stepper (`Fewer servings`, `More servings`, `Reset`) scales amounts and each line's `kcal`.
- `calorie-displays`: calories per serving in the plan picker and inspector, and per ingredient on the recipe page (see Meal plan).
- `recipe-rating`: rate, keep the rating across a reload, and clear it.
- `recipe-pictures`: upload, re-encode to JPEG at most 1600px, remove, and cancel a removal.
- `recipe-sort-filter`: `Sort by`, tag chips, and `Clear tags`.
- `recipe-back-to-filters`: a recipe's trail names the list's filters and goes back to them.
- `recipe-tabs`: make a tab, set it as default, and delete it.
- `recipe-tab-filters`: a tab's **Filters** limit its `Filter by tag` row; none chosen shows every tag.
- `hide-recipe-tabs`: `Hide tab`, `Show hidden`, and `Hide again` on the tab bar.
- `duplicate-recipe`: `Duplicate` on a recipe page opens `<title> (1)`, an editable personal copy, for a library recipe too.
- `nav-recipe-search`: from 880px wide, the nav's looking glass (combobox `Find a recipe`) on any app page finds by title or ingredient and opens the recipe; `Nothing matches.` when none do.
- `recipe-sharing`: share by link; a guest views it and imports it.
- `recipe-as-ingredient`: use one recipe as another's ingredient.
- `recipe-options`: the form's `Options` section (`None`, `Versions`, `Build your own`) and the recipe page's picks (see Meal plan and Food log for planning and logging them). Android: `$S/harness mobile flow recipe-options`, which writes a recipe with a version, cooks it, plans it from the Kitchen, changes the picks in the plan, and logs it, then writes a recipe with a Build your own group and cooks it with one option picked.
- `ingredients`: the `Ingredients` nav tab (`/app/ingredients`): `Add ingredient`, `Edit <name>`, and `Delete <name>` for the household's own ingredients.

## How to get to it (user POV)

- From the app nav (`navigation "App"`), click the link `Recipes`, then the
  link `+ New recipe`.
- Open a recipe from the `Recipes` list to view, edit, scale, rate, or
  share it.
- Open a share link at `/shared/<token>` (signed out) or
  `/app/shared/<token>` (signed in).

## Driving it with the harness

Preconditions:

- Baseline from the [index](./README.md). Use user `test`, or a registered
  account for the tab, sort, and sharing scenarios.

- **Create (the full user path).** `$S/harness ui create-recipe`. It
  clicks `Recipes`, then `+ New recipe`, fills `Title`, `Description`,
  `Servings`, `Prep minutes`, `Cook minutes`, `Tags (comma-separated)`,
  `Ingredient 1 amount`, `Ingredient 1 unit`, `Ingredient 1 name`, and
  `Step 1`, then clicks `Create recipe`. The level-1 heading is the title
  `Harness soup <ISO time>`, and the URL matches
  `/app/recipes/<uuid>`. `main` has no alert.
- **Created recipe, second view.** `$S/harness sql "select r.title,
  r.servings, r.prep_minutes, r.cook_minutes, (select count(*) from
  recipe_ingredient i where i.recipe_id = r.id) as ingredients from recipe r
  where r.title like 'Harness soup %' order by r.created_at desc limit 1"
  --run latest`. Expect 1 row with servings 2, prep 10, cook 20, and
  ingredients 1.
- **Tag suggestions.** `$S/harness ui recipe-tag-suggestions --run latest`.
- **Form errors.** `$S/harness ui recipe-form-errors --run latest`.
- **Edit.** `$S/harness ui edit-recipe --run latest`.
- **Nutrition.** `$S/harness ui calculated-nutrition --run latest` and
  `$S/harness ui counted-ingredients --run latest`.
- **Scale.** `$S/harness ui scale-recipe --run latest`. Its screenshot is
  `browser/scale-recipe/…/scaled.png`, which shows `2.5 Eggs` and `500 g
  All-purpose flour`.
- **Rate.** `$S/harness ui recipe-rating --run latest`.
- **Pictures.** `$S/harness ui recipe-pictures --run latest`.
- **Sort and filter.** `$S/harness ui recipe-sort-filter --run latest`.
- **Tabs.** `$S/harness ui recipe-tabs --run latest`.
- **Tab filters.** `$S/harness ui recipe-tab-filters --run latest`.
- **Hide tabs.** `$S/harness ui hide-recipe-tabs --run latest`.
- **Duplicate.** `$S/harness ui duplicate-recipe --run latest`. Its
  screenshots are `recipe`, `copy`, and `library` at desktop and phone width.
- **Nav search.** `$S/harness ui nav-recipe-search --run latest`. Its
  screenshots are `nav-desktop`, `search-desktop` (list open), and `nav-390`,
  where the field is not shown.
- **Share.** `$S/harness ui recipe-sharing --run latest`. A guest browser
  opens the link.
- **Recipe as ingredient.** `$S/harness ui recipe-as-ingredient --run latest`.
- **Options.** `$S/harness ui recipe-options --run latest`. In a fresh
  account it writes a recipe with `Versions` and one with `Build your own`
  through the form: the radio group `Options`, the tabs and `+ Version`,
  `Group 1 name` and `Group 1 rule`, and the option rows (`Version 1
  ingredient 1 name`, `Group 1 option 1 step 1 comes after`). It proves the
  per-row error (`Version "Oily", ingredient 1's amount must be more than 0,
  or blank.`), that switching style keeps what was typed, and `Adds <n> kcal
  per serving.` under an option. On the recipe page it picks a version or
  tiles (`aria-pressed`), and checks the ingredients under the version's
  name or `Extras` (`li.from-row`), its steps in place (`li.extra`), the nutrition, the
  `?options=` in the URL, and that ticks survive a pick. Screenshots at
  desktop and 390 px land in the run, `cook-*` and `form-*`. Check them: the
  choices come before the ingredients on the phone, and nothing scrolls
  sideways.
  Its second view is `$S/harness api GET /api/v1/recipes/<id> --run latest`,
  whose `optionGroups` hold the kinds, names, and options in order.
- **Ingredients tab.** `$S/harness ui ingredients --run latest`.

## Gotchas

- Titles carry timestamps, so reruns pile recipes up in `test`'s list. Use
  `$S/launch --fresh` for a clean list, or a registered account.
- `create-recipe` is the regression test for the recipe 415
  (`docs/harness/step-7-recipe-415.md`). If it fails, read the HAR's
  `Content-Type` first.
- `recipe-pictures` asserts page-level scroll at phone width. A failure
  there is real layout, not flakiness.
- `harness api POST /api/v1/recipes` is fine for preconditions (as in
  `scale-recipe`), but it does not prove `recipe-create`.
- Two copies of a recipe's choices are in the page, one hidden by the
  screen's width. `getByRole` sees only the shown one; a CSS locator needs
  `.recipe-choices:visible`.
- In a form with options, `getByLabel("Ingredient 1 name")` also matches
  `Version 1 ingredient 1 name`. Use `{ exact: true }` for the recipe's own
  rows.
