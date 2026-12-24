# Planning a week

**Plan** shows a week as a table: days across, Monday to Sunday, and four
slots down: breakfast, lunch, dinner, and snack. Today is marked. Use **←
Previous**, **Next →**, and **This week** to move between weeks.

![The week plan: a table of days and meals, with a meal selected and its details beside the table](../assets/screenshots/plan.png)

Select a meal to see its details beside the table, where you
[change it](#changing-a-planned-meal). Select it again, choose **✕**, or
press Escape to close them. On a phone, the table scrolls sideways and the
details open at the bottom.

## Adding a meal

1. Point at a slot and choose **+**. On a phone, **+** always shows.
2. Search your recipes, the library, and ingredients, or scroll. Each
   recipe shows its servings and calories per serving.
3. Choose a recipe. It goes in for 2 servings, or one per person eating
   it when you [share a household](#planning-for-a-household). An
   ingredient plans [a single food](#planning-a-single-food) instead.

![Picking a meal for a snack: a recipe, an ingredient, and Scan a barcode](../assets/screenshots/plan-picker.png)

A slot can hold more than one recipe, such as a main and a side.

### A recipe with options

A recipe with [options](recipes.md#options) asks which to plan before it
goes in: a version, or a pick from each group. Choose them, then **Plan**.
The calories per serving follow your picks. Any other recipe goes in with
one choice, as above.

The planned meal lists its options under its name. The Kitchen's
**Tonight** shows them too, counts them in its calories, and **Start
cooking** opens the recipe with them picked. The
[shopping list](shopping-list.md) and the [food log](log.md) include them.

## Planning a single food

Not everything needs a recipe. A slot can hold one ingredient, such as a
banana.

1. Choose **+** in a slot.
2. Type the ingredient's name. Ingredients follow the recipes, shared and
   your household's own, with calories.
3. Choose it. It goes in for each person eating it, at 1 piece, or 100 g
   or 100 ml when measured that way.

A planned food shows its name and amount, like "Banana, 1 piece". Select
it and type over its **Amount**, instead of using the servings buttons.
Press Enter or leave the field to save. An amount Mimos can't use reverts.

**Scan a barcode** in the picker looks a product up in
[Open Food Facts](https://world.openfoodfacts.org), as on the
[log page](log.md#logging-something-else). If the product has all four
nutrition values, Mimos saves it as one of your household's ingredients
and plans it at its serving size, or 100 g or 100 ml without one. Scanning
it again reuses that ingredient, which you can also find by name. If a
value is missing, the new-ingredient form opens with what Mimos found, so
you can fill in the rest. **Cancel** returns to the picker and saves
nothing.

A planned food works like any meal: **Log** logs your share, the
[planned total](#your-planned-total) and [Fuel for the day](fuel.md) count
it, and the [shopping list](shopping-list.md) lists it by name and
amount.

## What you've eaten lately

The picker can list recipes by what's in your [food log](log.md). Choose
one of:

- **Longest ago**: what you've had at this meal, starting with what you
  haven't eaten for longest.
- **Most often**: the same recipes, starting with the ones you ate most in
  the last eight weeks.
- **Not logged**: recipes tagged with this meal, such as `dinner`, that
  you have never logged.

Each recipe shows when you last ate it. Choose the same button again to go
back to the full list. Searching looks through every recipe, not only this
meal's. Under **Not logged**, it finds only recipes you have never logged.

Select a planned recipe to see when you last ate that one.

Only recipes you log count, once a day at most. Your household's logs, and
foods that aren't recipes, don't.

## Changing a planned meal

Select a meal. Its details show its name, linked to the recipe, and:

| Control     | What it does                                                    |
| ----------- | --------------------------------------------------------------- |
| **Servings** **−** / **+** | Fewer or more servings of a recipe, half a serving at a time, with its calories per serving below. A planned food has an **Amount** field instead. |
| **Options** | A recipe's versions (a **Version** menu with **Original** first) or groups of options to pick from. Each change is saved at once, and the calories per serving follow. |
| **Who eats it** | Who in the household eats the meal. Only when you [share a household](#planning-for-a-household). |
| **Log**     | Adds the meal to your [food log](log.md) for that day. Only on meals you eat. |
| **Remove from plan** | Takes the meal out of the plan.                        |

The [shopping list](shopping-list.md) and food log scale each recipe to
the servings you planned, with the options you picked.

To swap a meal, use **Remove from plan** and add another. The Kitchen's
**Swap meal** brings you here.

## Notes

The **Notes** row, under the day names, holds notes for a day ("Dinner
out") or a run of days ("Holiday in Spain", 12 to 19 December). Point at
an empty part of a day and choose **+**. On a phone, **+** always shows.

Write the **Note**, set **From** and **To** (the same day for one note),
and choose **Save**. A note covers its days across the table, and notes
that overlap stack. One that goes on into another week shows there too,
with an arrow. Select a note to change it, or choose **Remove**.

A note is for you and your [household](household.md). It does not change
the plan, the [shopping list](shopping-list.md), or any total.

## Your planned total

The **Planned** row shows each day's calories if you eat what you
planned. A day with nothing planned shows a dash. Select a day, by its
name or **Planned** figure, to see protein, carbs, and fat too.

![Thursday selected: its planned calories, protein, carbs, and fat beside the table](../assets/screenshots/plan-totals.png)

- A meal you eat alone counts every serving.
- A [shared](#planning-for-a-household) meal counts your share: servings
  divided by the people eating it. **Log** fills in the same share.
- A value a recipe lacks (calories, protein, carbs, or fat) adds nothing,
  while its other values still count. The day says how many meals have
  unknown nutrition. A value no meal has shows a dash, not 0. Add the
  recipe's nutrition to count it.

In a shared household, totals show in **Mine** only. **Everyone** shows
none.

With [fuel targets](fuel.md) on, the table also has a **Training** row,
the **Planned** row reads calories against **Fuel for the day**, such as
"2244 of 3706 kcal", and a day's details show training and both rows of
nutrition.

## Planning for a household

In a [shared household](household.md), everyone plans the same week. Each
meal says who eats it, so a dinner can be for everyone and a lunch for
one.

![A shared week: dinners for both, and a lunch each](../assets/screenshots/plan-shared.png)

**Who eats it.** The table shows the initials of who eats each meal.
Select a meal for a button per person under **Who eats it**. A filled
button means that person eats it; choose one to add or remove them. The
last filled button can't be removed.

A new meal starts with:

| Meal                      | Who eats it      | Servings             |
| ------------------------- | ---------------- | -------------------- |
| Dinner                    | Everyone         | One for each person  |
| Breakfast, lunch, snack   | You              | One                  |

Servings are what gets cooked for everyone together, so the
[shopping list](shopping-list.md) buys for the whole household. Changing
who eats a meal leaves its servings alone; use **−** and **+**.

**Mine and Everyone.** **Mine** shows the meals you eat, shared dinners
included. **Everyone** shows the whole household's, with yours not eaten
greyed. Mimos remembers your choice on each device.

A household of one sees no initials, **Who eats it**, or toggle.

## Suggestions

A [plugin](plugins.md) that suggests meals shows its ideas under
**Suggestions**, beside the week (below it on a phone). Each card names
its plugin and the meals it would add.

![A suggestion card from Country of the Week](../assets/screenshots/plan-suggestions.png){ width="420" }

**Add to plan** adds the meals to the slots on the card. Nothing is added
until you choose. The Kitchen may also offer one dinner for an open
evening.

## Country of the Week

With the [Country of the Week](plugins.md#country-of-the-week) plugin on,
a **Country of the Week** line sits beside the week (below it on a phone).
It stays closed until you open it.

![Country of the Week after a spin, offering to choose the country](../assets/screenshots/plan-country-wheel.png){ width="640" }

1. Open the **Country of the Week** line and choose **Spin**.
2. When the wheel stops, choose one:
    - **Choose** locks the country to this week. Nothing is added to your
      plan.
    - **Skip** spins again. The country stays on the wheel for later.
    - **Remove from wheel** takes the country off the wheel for good,
      then spins again.

A week with a country shows its flag and name on the closed line. To pick
again, open it and choose **Change country**; the country goes back on the
wheel. Dinners from its cuisine appear under [Suggestions](#suggestions)
when the library has any.

## Your plan on every device

Plans save as you go, so your phone shows the week you planned on your
laptop.
