# Shared test cases

Rules the Android app repeats from the web are tested from one set of cases
here, so the two cannot drift apart. Each file is plain JSON.

| File | What it pins | Read by |
| ---- | ------------ | ------- |
| `recipe-text.json` | How a recipe's ingredient amounts, counted names, and servings read | `apps/web/test/format.test.ts`; the app's `commonTest` (`RecipeFormatTest`) |
| `recipe-order.json` | The recipes list's sorts, tag filter, and tag list, and the sort keys | `apps/web/test/recipe-order.test.ts` (`node --test`); the app's `commonTest`, through a generated constant (`generateTestCases` in `apps/mobile/shared/build.gradle.kts`) |
| `recipe-input.json` | The recipe form's values from a recipe, the `RecipeInput` and per-row errors it makes, the nutrition estimate's request and rows, the unit choices, and the options a recipe has as typed (None, Versions, Build your own), what they send, how each error names its version, option, and row, how a step's "after step" is numbered by the form's rows and saved, what deleting a step does to them, and what changing the style keeps, edits made under Versions flowing back to a group they came from (`linked`) | `apps/web/test/recipe-input.test.ts`; the app's `commonTest` (`RecipeDraftTest`) |
| `recipe-options.json` | A recipe with its picked options merged in (lines, steps, nutrition, and the keys and option names they carry), what picking an option leaves picked, the picks that stand and their names, whether a recipe has options, a group's name and rule, a planned meal's option ids and names, and the `?options=` link | `apps/web/test/recipe-options.test.ts`; the app's `commonTest` (`RecipeOptionsTest`), except the `?options=` link, which the app has no use for |
| `ingredient-links.json` | What an ingredient line links to as it is typed and picked, and how the form describes the link and why it did not count | `apps/web/test/ingredient-links.test.ts`; the app's `commonTest` (`IngredientLinksTest`) |
| `catalog-match.json` | Searching the ingredient catalog, the entry a line's name suggests, and how an entry reads | `apps/web/test/catalog-match.test.ts`; the app's `commonTest` (`CatalogMatchTest`) |
| `recipe-pictures.json` | The picture limits, the size a picture is shrunk to, and the JPEG qualities tried | `apps/web/test/recipe-pictures.test.ts`; the app's `commonTest` (`PictureDraftTest`) |
| `household.json` | How a household and its members are named, and an invite's web link and the app link the web's join page offers (`io.github.noahhhx.mimos://join?instance=…&token=…`), which the app reads back | `apps/web/test/household.test.ts`; the app's `commonTest` (`InviteLinkTest`) |
| `account-data.json` | The export's file name, which files the import sends, and how an import's report reads | `apps/web/test/account-data.test.ts`; the app's `commonTest` (`AccountDataTest`) |
| `panels.json` | Which of a plugin's week-panel blocks show while its wheel spins, their keys, and whether a wheel has a landing (an unknown block type included) | `apps/web/test/panels.test.ts`; the app's `commonTest` (`PanelRulesTest`) |
| `wheel.json` | The wheel's geometry: segment angles, where it rests and where a spin ends, when two angles are one position, the segments' fills, and the icons' size | `apps/web/test/wheel.test.ts`; the app's `commonTest` (`PanelRulesTest`) |
| `plan.json` | A new meal's servings and diners, toggling a diner, the diners' chip labels, how a planned amount reads, a new planned food's amount, a typed food amount, the note on meals with unknown nutrition, and the log of a planned food's amount | `apps/web/test/plan-cases.test.ts`; the app's `commonTest` (`PlanRulesTest`) |
| `shopping.json` | The shopping list's aisles and their order, the basket ticked items gather in, the add-an-item form's units, and the item it makes or what to fix | `apps/web/test/shopping.test.ts`; the app's `commonTest` (`ShoppingRulesTest`) |
| `log-entry.json` | What the Log page's form logs (a recipe in servings and its picked options, an ingredient or a product by amount, anything else by hand), the totals it previews, a food's units and starting amount, the What search, and the week table's cells | `apps/web/test/log-entry.test.ts`; the app's `commonTest` (`LogRulesTest`) |
| `barcode.json` | What a typed barcode is, the lookup's messages and the product's page, and the ingredient a scanned product becomes and when one already exists | `apps/web/test/barcode.test.ts` and `planned-item.test.ts`; the app's `commonTest` (`BarcodeTest`) |
| `kitchen.json` | The Kitchen home's greeting by hour, tonight's meal and the heading it goes under, the week's dinners, the plugin thought for an open evening, what is still to buy, and a recipe's total minutes | `apps/web/test/kitchen.test.ts`; the app's `commonTest` (`KitchenRulesTest`) |
| `fuel.json` | The fuel profile's goals, sexes, and field errors, which fields a 400 names, how a training session reads, the intervals.icu connection's summary, note, and suggestions, and a day's planned calories against its target | `apps/web/test/fuel.test.ts`, `fuel-fields.test.ts`, `intervals-icu.test.ts`, and `plan-ledger.test.ts`; the app's `commonTest` (`FuelRulesTest`) |
| `recipe-history.json` | How long ago a recipe was eaten reads, the eight-week window, and the meal picker's list under each history filter | `apps/web/test/recipe-history.test.ts`; the app's `commonTest` (`RecipeHistoryTest`) |

A recipe in a case is a sketch: `id` and `title`, with `tags`, `createdAt`,
and `updatedAt` defaulting to none and `2025-01-01T00:00:00Z`. Expected
orders are lists of ids. A catalog entry is a sketch too: its calories, with
the other three values 0. A `RecipeInput` a case expects is as the API is sent
it, with absent fields left out, and names only the fields the case is about;
form rows are as the web holds them, `catalogSlug: ""` meaning a line its
author chose not to count. A change to a rule changes its cases first; both
readers must pass.
