# ADR-0045: Recipe options

- Status: Accepted
- Date: 2026-12-24
- Extends: [ADR-0018](adr-0018-recipes-as-ingredients.md),
  [ADR-0011](adr-0011-account-export-import.md) (export format version 13)

## Context

Some recipes are a base with choices: a margherita with toppings, a
sandwich with or without chicken, a curry with naan. Today each mix is a
recipe of its own, or a note nobody can plan or shop for.

Six directions were mocked up
(`docs/design/mockups/optional-recipes/index.html`). The owner chose two,
Versions and Build your own, with the author picking one per recipe.

## Decision

### One shape for both

A recipe may have **option groups**. Each group has a kind and one or more
**options**; an option has a name, ingredient lines, and steps.

- `VERSION`: named versions of the recipe. A recipe has at most one such
  group, with no name, and then no other group.
- `PICK_ONE`: a named group from which at most one option is picked.
- `PICK_ANY`: a named group from which any number are picked.

Nothing picked is always allowed and is the recipe as written, "Original"
beside versions. So no separate field says which style a recipe uses, and
nothing after the form needs to know.

An option only adds. Its lines are ordinary ingredient lines, so one can
link a catalog entry or another recipe (ADR-0018), under the same rules on
cycles. Each of its steps says which of the recipe's steps it comes after
(0 for before the first); deleting a step in the form renumbers them,
so they keep following the step they named. An option needs at least one line or step.

### A recipe with options is a recipe

Picking options gives a plain recipe: the option lines after the base
lines, option steps after the step they name, in option order, and
nutrition per serving that is the base's plus each option's. A value the
base does not know stays unknown; one an option does not know adds
nothing. Option amounts are for the recipe's own servings and scale with
them. The shopping list, planned totals, and the log read that recipe and
have no rules of their own.

An option's nutrition is always calculated from its lines, also when the
recipe's own is typed in.

### Picks belong to the planned meal

A planned recipe keeps the ids of its picked options, and the plan can
change them. A log copies the picked nutrition and names the options in
its description, "Margherita pizza (Pepperoni)", as history. Picks while
reading a recipe last for the browser tab, like ticks; opening a planned
meal starts from its picks (`?options=`).

A recipe another recipe links counts as written, with nothing picked.

### Options keep their ids

Saving a recipe sends the ids of the options it keeps, so planned meals
keep their picks. An option left out is deleted and drops out of the meals
that picked it. A `RecipeInput` without `optionGroups` keeps the options
as they are, since apps released before this never send it; an empty list
removes them. Kept steps that point past a shortened method move to its
end. A meal that has several picks in a group that takes one, because
the group was edited, reads as its first option: the picks stay stored,
and every reader (totals, shopping, log, export) takes that one.

## Consequences

- Option lines and steps live in `recipe_ingredient` and `recipe_step` with
  an `option_id`, so search, cycle checks, and what a share reaches cover
  them unchanged (migration V29).
- Export format 13 adds `optionGroups` to recipes and `optionIds` to
  planned meals. A shared recipe's copy takes its options along.
- Everyone at a planned meal eats the same options. Picks per person were
  mocked up and left out.
- An option cannot replace or remove a base line. A version without the
  mozzarella needs a base without it.
