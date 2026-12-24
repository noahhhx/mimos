# ADR-0044: When a recipe was last eaten, while planning

- Status: Accepted
- Date: 2026-12-24

## Context

People plan a week partly by what they have had lately. The food log
knows, but only day by day, and the plan page showed none of it.

Four directions were mocked up with a real log: history in the meal
picker, on the planned week, as a list beside the week, and on a page of
its own. The owner chose the picker, with its filters off until chosen,
and the history of a planned recipe when it is selected.

A real log also shaped the rules. A few things eaten nearly every day top
any list of the most eaten, so the picker's lists keep to the slot's meal.

## Decision

- **Eaten means logged.** A recipe's history is the caller's own meal logs
  that link it (ADR-0005). A planned meal nobody logged does not count,
  nor does another household member's log. Two logs of a recipe on one day
  are one time.
- **Recipes only.** A single food is logged as text ("Banana, 1 piece"),
  with no link to its ingredient, so it has no history.
- **One read, additive.** `GET /api/v1/logs/recipes?from&to`
  (`listRecipeHistory`, an MCP tool) returns, for each recipe logged on or
  before `to`: `lastEaten`, which may be before `from`; the distinct
  `dates` in the range; and the `mealTypes` it was ever logged as. The
  range follows the other log reads: inclusive, at most 62 days. Nothing
  new is stored, so there is no migration and the export is unchanged.
- **Eight weeks, up to today.** Clients ask from the Monday seven weeks
  before this week's until today, whichever week is being planned.
- **The picker opens as it did.** Its three filters, Longest ago, Most
  often, and Not logged, are off each time it opens; choosing the one that
  is on turns it off. With none on, the list is unchanged.
- **A filter lists the slot's meal.** Longest ago and Most often keep
  recipes logged as that meal. Not logged keeps recipes tagged with its
  name. A search looks through every recipe, in the filter's order.
- **Only when, not how often.** A recipe shows when it was last eaten
  ("3 weeks ago"), with no count and no week-by-week marks. Most often still
  orders by the days eaten in the eight weeks.
- **A failed read says so.** The history loads beside the picker's list
  and never holds it up. If it fails, a filter shows an error, never every
  recipe as not logged.
- **The rules are shared.** `libraries/test-cases/recipe-history.json`
  holds the cases the web and the Android app both run.

## Consequences

- The history is only as good as the log: a meal eaten and not logged
  reads as not eaten.
- A recipe never logged and not tagged with a meal is missing from Not
  logged until it is searched for.
- The read covers every recipe log up to `to`, since `lastEaten` has no
  lower bound. It returns one short row per recipe.
- History for single foods would need a log to link its ingredient; that
  is a separate decision.
- It is information, not a score (ADR-0022): no colors or words for too
  often or too soon.
