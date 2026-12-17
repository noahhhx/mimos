# Shopping list

Each week's shopping list is built from that week's meal plan. The user
generates or regenerates it, ticks items off, adds items no meal needs
(which survive regeneration), and moves between weeks.

## Sub-features

- `shopping-generate`: `Generate` builds the list from the plan, and `Regenerate` rebuilds it.
- `shopping-added`: the `Item`, `Amount`, and `Unit` fields with the `Add` button add your own item, marked `Added`.
- `shopping-tick`: an item's checkbox keeps its tick across regeneration.
- `shopping-basket`: a ticked item leaves its aisle for `In the basket`, the last section of the list.
- `shopping-remove`: only added items have `Remove <name>`.
- `shopping-week-nav`: `← Previous`, `Next →`, and `This week` move the `Week of <date>` eyebrow.

## How to get to it (user POV)

- From the app nav, click the link `Shopping` (`/app/shopping-list`).
- Open a specific week at `/app/shopping-list?week=<monday>`.

## Driving it with the harness

Preconditions:

- Baseline from the [index](./README.md). A registered account with
  something planned this week (the scenarios plan 2 bananas through the
  API).

- **Add, tick, and remove.** `$S/harness ui shopping-added-items`. Adding
  `bin bags` to a week with no list builds the list, so `Banana` appears
  too. The item shows `2 bin bags` and `Added`. After ticking it and
  clicking `Regenerate`, it stays checked. `Remove bin bags` gets a 204,
  and the list ends as `Banana` and `milk`.
- **Second view.** `$S/harness sql "select name, added, checked from
  shopping_list_item where name in ('bin bags','milk') order by name"
  --run latest`. `milk` is `added = t`. `bin bags` is gone unless an
  earlier run left one.
- **Basket.** `$S/harness ui shopping-basket --run latest`. Ticking
  `Banana` (Produce, the first aisle) moves it below `bin bags` into `In
  the basket`, and the `Produce` heading goes. It stays there after a
  reload, and unticking puts it back. The run keeps `before.png` and
  `ticked.png`.
- **Week navigation.** `$S/harness ui shopping-week-nav --run latest`.
- **From the plan.** `plan-food`'s step `the shopping list has the
  banana` covers `Generate` from a planned food.

## Gotchas

- `Add` must be found with `exact: true`, because `Add <Slot> for …`
  buttons exist on other pages, and the item rows have their own buttons.
- Removal is optimistic: the row disappears before the API answers. Wait
  for the `DELETE …/shopping-list/items/…` response, as the scenario does.
- Lists are per week and per household, so a reused account carries
  earlier runs' items.
