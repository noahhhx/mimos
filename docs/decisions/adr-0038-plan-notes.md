# ADR-0038: Plan notes

- Status: Accepted
- Date: 2026-12-10

## Context

The plan holds meals and, with fuel on, training. People also plan around
things that are not meals: dinner at a restaurant on Thursday, a holiday in
Spain from 12 to 19 December. Today there is nowhere to write that down, so
a week of planned dinners ignores the evening out and the shopping list
buys for days nobody is home.

A holiday does not stop at a Sunday. Meal plans are keyed by their Monday,
so a note stored inside a plan week would have to be split into
one row per week, or live in the week it starts in and be missed in the
others.

## Decision

- **A note is household data with its own days.** In `core-planning`,
  `PlanNote` is `(id, householdId, startDate, endDate, text, createdAt)`,
  beside `MealPlan` and with its own `PlanNoteService` and
  `PlanNoteRepository`. `endDate` is included and never before `startDate`
  (one day when they are equal), and at most 366 days after it. `text` is
  trimmed and has 1 to 200 characters. Any member of the household may add,
  change, or remove any of its notes, as with plan entries (ADR-0019).
  Another household's note is a 404.
- **Schema.** `V26__plan_notes.sql`: `plan_note` with `household_id`
  referencing `household` on delete cascade, `check (end_date >=
  start_date)`, and an index on `(household_id, start_date)`. It has no
  `meal_plan` reference, so reading or changing notes never creates a plan.
- **A week reads the notes that overlap it.** `getMealPlan` returns
  `notes`: every note with a day from Monday to Sunday of that week,
  ordered by `startDate`, then `createdAt`. A note that starts earlier or
  ends later shows in each week it touches, with its whole run in its
  fields.
- **API, additive.** `POST /api/v1/plan-notes` (`addPlanNote`, body `text`,
  `startDate`, and optional `endDate` that defaults to `startDate`),
  `PATCH /api/v1/plan-notes/{noteId}` (`updatePlanNote`, any of the three;
  the result must still pass the limits above, so moving `startDate` past
  `endDate` needs a new `endDate` in the same request), and `DELETE` on the
  same path (`deletePlanNote`). Problems are the usual 400 and 404. The
  operation descriptions state the limits, since they are all an agent
  reads (ADR-0014). `MealPlan.notes` is optional in the schema and says
  older servers leave it out.
- **Plugins do not see notes.** The plugin contract is unchanged; a
  plugin's plan context holds meals only (ADR-0006).
- **Export is version 11.** `planNotes` holds each note's `startDate`,
  `endDate`, `text`, and `createdAt`, oldest first. Import restores them
  through `PlanNoteService`, so they obey the same limits as the API, and a
  note counts as data when import checks that an account is empty. The
  version 10 step changes nothing: a document without `planNotes` has no
  notes, and import reads the missing section as empty. `export/v11.json`
  is the frozen fixture. `ImportReport` does not count notes.
- **The Notes row.** On the web plan page the Notes row sits directly under
  the day heads and shows with fuel on or off. A note is one chip over the
  days it covers, clipped to the week, with an arrow where it carries on
  into another week. Overlapping chips go in lanes: notes in start order,
  each in the first lane free for all its days (`laneNotes` in
  `lib/plan-ledger.ts`). The row has one lane per stacked chip, and one more
  when a day is covered in every lane, so each day always has room for its
  add button.
- **Adding and editing happen in the inspector** (ADR-0028). An empty part
  of a day's cell in the Notes row shows a quiet **+**, labelled "Add note
  for <day>", on hover or focus (always on touch screens). It and a chip
  open the inspector on a note: **Note**, **From** and **To** dates,
  **Save**, and **Remove note** for a saved one. Save closes the
  inspector. The selection stays page state and is never stored, and a note
  that is removed closes the inspector.

## Alternatives considered

- **A note per plan week.** The plan's own key, but a holiday becomes one
  row per week that must be edited and removed together, and the dates in
  each row are not the person's dates.
- **A note as a plan entry with a "note" slot.** It needs a recipe or food
  and a diners list that a note has no use for, and a run of days is not a
  slot.
- **Notes inside the plan response only for weeks that have a plan.** A
  plan is created on first read, so a note would then depend on someone
  having opened the week, or the read would create plans.

## Consequences

- The shopping list and planned totals ignore notes. A note does not
  remove the meals planned under it.
- Notes ride along in the account export but not in the plugin contract.
- The Android app does not show notes yet. Its three operations are listed
  as web only by design until it does.
- Deleting a household deletes its notes with it, so a person who joins
  another household leaves their own notes behind, as they do their plans.
