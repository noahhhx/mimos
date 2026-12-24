# Food log

**Log** shows what you've eaten, with calories, protein, carbs, and fat
added up for each day of the week. The numbers are information only: no
streaks, and no goals unless you turn on [fuel targets](fuel.md), which
sit beside what you logged with no score.

![The food log: a week of daily totals, and one day's meals](../assets/screenshots/log.png)

## Logging a planned meal

In the [plan](planning.md), select a meal you've eaten and choose
**Log**. Mimos works out its nutrition from the recipe and the planned
servings. A recipe without nutrition still logs and adds nothing to the
totals.

A meal planned with [options](recipes.md#options) logs them too: their
nutrition is added, and the entry names them, like "Margherita pizza
(Pepperoni)".

In a [household](household.md), you log your share of a shared meal.
**Log** asks for **Your share**, starting at the servings divided by the
people eating, to the nearest 0.1: 3 servings for 2 people is 1.5 each.
Change it if you ate more or less, then choose **Log share**. **Log**
shows only on meals you eat.

A [planned food](planning.md#planning-a-single-food) logs the same way,
as your share of its amount.

## Logging something else

For anything you didn't plan, log a recipe, an ingredient, a packaged
food by barcode, or describe it.

To log a recipe:

1. In **Log**, choose the day in the week's table.
2. Under **Log something else**, type the recipe's name in **What**. The
   list shows your household's recipes and the library's, with calories
   per serving.
3. Choose the recipe and the meal.
4. In **Servings**, enter how much you ate, from 0.1 to 100.
5. Choose **Log meal**.

If the recipe has [options](recipes.md#options), they appear under
**What**. Pick the ones you had. The total shown includes them, and the
entry names them.

Nutrition comes from the recipe, as for a planned meal. If you type over
the recipe's name, the entry stops being that recipe.

To log a single ingredient, such as sugar in your coffee or a banana:

1. In **Log**, choose the day in the week's table.
2. Under **Log something else**, type the ingredient's name in **What**.
   The list shows shared and household ingredients, with calories per
   100 g, per 100 ml, or each.
3. Choose the ingredient and the meal.
4. Enter the **Amount** and **Unit**. Mimos offers only units that fit: g,
   kg, ml, l, tsp, tbsp, or pieces. It starts at 100 g, 100 ml, or 1
   piece.
5. Choose **Log meal**.

The entry is named with the amount, like "Sugar, 15 g", and keeps the
nutrition you saw, so a later fix to the ingredient doesn't change it.

To log a packaged food by its barcode:

1. In **Log**, choose the day in the week's table.
2. Under **Log something else**, choose **Scan a barcode**.
3. Hold the barcode up to the camera, or type its number in **Barcode
   number** and choose **Look up**. Spaces and dashes don't matter.
4. Mimos looks the product up in
   [Open Food Facts](https://world.openfoodfacts.org), an open database of
   packaged food, and puts it in **What** with its brand, like "Yeast
   Extract (Marmite)". Choose the meal.
5. Enter the **Amount** and **Unit**, as for an ingredient. It starts at
   one serving when the product gives one (Mimos shows "One serving is 8
   g."), otherwise 100 g or 100 ml.
6. Check the result, then choose **Log meal**.

The camera scans in any browser that lets a page use it, but only over
`https://` or `localhost`. Your browser asks for permission the first
time; if you say no, type the number. Typing always works.

If Open Food Facts doesn't know the barcode or doesn't answer, Mimos says
so and the dialog stays open: try another number, or close it and log by
hand. Open Food Facts is written by its users, so check the numbers
before you log; **From Open Food Facts** links to the product's page. The
entry is named with the amount, like "Yeast Extract (Marmite), 8 g", and
keeps the nutrition you saw.

To log something that isn't a recipe, an ingredient, or a product:

1. In **Log**, choose the day in the week's table.
2. Under **Log something else**, type what it was in **What** without
   choosing from the list, and choose the meal.
3. Fill in any of the calories, protein, carbs, and fat.
4. Choose **Log meal**.

## Fixing a mistake

Choose a day to see what's logged and **Delete** anything wrong. A dash
means nothing is logged, not zero.
