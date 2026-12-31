# Recipes

Open **Recipes** for your recipe book. It has two tabs, plus any
[tabs you add](#tabs):

- **My recipes**: recipes you and your [household](household.md) wrote.
  Only your household sees them. A recipe someone else added says **Added
  by** them.
- **Library**: free recipes for everyone on this server, signed in or not.

The buttons that add, change, or share recipes and tabs show only while
[Admin mode](index.md#find-your-way-around) is on, as it is at first.

Search looks through titles, descriptions, tags, and ingredient names in
the current tab, so "beef" also finds a chili made with beef mince.
**Sort by** orders by title (the default), date added, or date edited.
On a wide screen, the looking glass beside the links searches from any page.

Tag buttons show every tag in the current tab. Press one to show only
recipes with that tag; press more to narrow further, since a recipe must
have every chosen tag. Press a tag again, or **Clear tags**, to widen the
list. Tab counts stay totals. A tab can offer only some of its tags; see
[Making a tab](#making-a-tab).

![The recipe book, showing the Library tab](../assets/screenshots/recipes.png)

## Tabs

Add tabs to sort recipes the way you cook, like "Weekend brunch" or
"Soups and stews". A tab holds:

- recipes you pick for it, from yours and the library, and
- every recipe with any of the tab's tags, including ones you tag later.

A recipe can be in several tabs. Tabs belong to your
[household](household.md): everyone in it sees and edits the same tabs.

### Making a tab

1. In **Recipes**, choose **+ New tab**.
2. Give it a name. Two tabs in a household can't share a name.
3. Optional: under **Picture**, choose **Choose picture** for a gallery
   cover. Mimos shrinks it like [recipe pictures](#pictures).
4. Under **Tags**, press the tags the tab gathers by. To use a tag no
   recipe has yet, type it in **New tag** and choose **Add tag**.
5. Optional: under **Filters**, press the tags this tab offers as tag
   buttons. Choose none to show every tag. A chosen tag that no recipe in
   the tab has isn't shown.
6. Under **Recipes**, tick recipes to keep in the tab whatever their tags.
   Search to find one.
7. Optional: tick **Open Recipes on this tab**.
8. Choose **Create tab**.

![The tab form, with a cover, a tag, and two picked recipes](../assets/screenshots/recipe-tabs-form.png)

A tab can start empty and be filled later.

### The gallery

With tabs, Recipes opens on a gallery of them, and the tab bar gains
**Tabs** to bring it back. Each tile shows the tab's cover, name, and
recipe count. The last tile, **New tab**, makes another.

![The gallery of tabs, one marked Default](../assets/screenshots/recipe-tabs-gallery.png)

Choose a tile or the tab's name to open it. Its recipes are listed like
**My recipes**, with the same search, sort, and tags.

![A tab open, listing its recipes](../assets/screenshots/recipe-tab.png)

### Opening Recipes on a tab

To skip the gallery, open a tab and choose **Open by default**, or tick
**Open Recipes on this tab** in its form. The gallery marks that tile
**Default**. Choose **Open by default** again to undo it. The default is
yours: others in your household can pick a different one.

### Editing and deleting a tab

Open the tab and choose **Edit tab**, change what you like, and choose
**Save**. For the cover, choose **Replace picture** or **Remove
picture**. If something can't be saved, the form stays open and says why.

**Delete tab** in its form leaves its recipes alone. With no tabs left,
Recipes opens on **My recipes** again.

Tabs travel with your recipes in [your export](your-data.md).

### Tabs in the Android app

Tap **+ New tab** beside **+ New recipe**, name the tab, and pick a cover
from your photos or the camera. The tab bar scrolls sideways past **My
recipes** and **Library**.

![The app's Recipes tab, showing the gallery of two tabs with covers](../assets/screenshots/android-recipe-tabs.png)

### Hiding a tab

Open a tab and press **Hide tab** to drop it from the tab bar, even
**Library**. The bar then ends with **Show hidden**, which lists hidden tabs
again, dimmed; **Hide again** puts them away. To bring a tab back, open
it and press **Hide tab** again. Hiding is per browser, and **Tabs** can't
be hidden. If **My recipes** is hidden, Recipes opens on **Library**.

## Cooking from a recipe

Open a recipe to cook from it: ingredients on the left, method on the
right, and servings, times, tags, and nutrition per serving at the top.

![A recipe open for cooking, with ingredients beside the method](../assets/screenshots/recipe.png)

Each ingredient shows its calories when Mimos can work them out.

Tap an ingredient or step to tick it off. Ticks last until you close the
browser tab.

A recipe with [options](#options) shows them to pick from: above the
ingredients on a phone, above the method on a wide screen. See
[Cooking with options](#cooking-with-options).

To cook for more or fewer people, use **−** and **+** above the
ingredients. A recipe for 4 shows half the amounts at 2 servings.
Ingredient calories scale with the amounts. Ingredients without an
amount stay as they are, and nutrition stays per serving. **Reset** goes
back to the recipe's servings. Scaling changes only this view. The
Android app has the same control on the Ingredients tab.

![A recipe for 4 scaled to 5 servings, with the amounts raised to match](../assets/screenshots/recipe-scaled.png)

[Pictures](#pictures) show in a row above the description. Scroll it
sideways.

![A recipe with three pictures above its description](../assets/screenshots/recipe-pictures.png)

## Writing your own recipe

1. In **Recipes**, choose **+ New recipe**.
2. Give it a title, a short description, and servings. Prep and cook
   minutes and tags are optional; separate tags with commas.
3. Add ingredients, one per line. Type a name and pick it from the list;
   put how it's prepared, like "minced", in **Note**. Give an amount and
   pick a unit. Leave the amount blank for things you don't measure, like
   "salt, to taste", and use **pieces** for things you count, like "2
   eggs".
4. If an ingredient isn't listed, choose **+ Add "…" as a new
   ingredient** and copy its calories, protein, carbs, and fat from the
   label. Only your household sees it, and any of your recipes can use it.
   Mimos says what each ingredient matched; choose **Don't count it** if
   the match is wrong. **Up**, **Down**, and **Remove** reorder or delete a
   line.
5. Under **Nutrition per serving**, keep **Calculate from ingredients**
   or choose **Enter it myself** to type it. Your [food log](log.md) uses
   it.
6. Add the steps in order, then choose **Create recipe**.

![The new recipe form](../assets/screenshots/recipe-new.png)

### How nutrition is calculated

Mimos keeps a shared list of common ingredients with their calories,
protein, carbs, and fat, next to the ones you add. An ingredient counts
when it matches one and uses a unit that ingredient allows:

| The ingredient is measured by | Use these units |
| ----------------------------- | --------------- |
| Weight                        | `g`, `kg`       |
| Volume                        | `ml`, `l`, `tsp` (5 ml), `tbsp` (15 ml) |
| Count                         | `pieces`, like "2 eggs" |

Units are metric only: write "250 g flour", not "2 cups flour". A recipe
written earlier keeps its old unit, and that line doesn't count until you
change it. The form says which lines don't count, which units would, and
how many ingredients are counted. Ingredients without an amount add
nothing.

Nutrition is calculated each time the recipe is shown, so better
ingredient data improves your recipes. Meals you already logged keep their
nutrition. Library recipes work the same way.

Your recipes can be planned, shopped for, and logged like library
recipes.

### Your ingredients

Open **Ingredients** to see the ingredients you added, beyond the shared
ones. Choose **Add ingredient**, then give its name, what its nutrition is
for (100 g, 100 ml, or one piece), and the four values from its label. Use
**Edit** to change one and **Delete** to remove it. Recipe lines that use a
deleted ingredient stay, but stop counting toward nutrition. Type in the
search field to find one by name. Your household shares these ingredients.

You can also add one from a recipe's ingredient search.

### Using one of your recipes as an ingredient

A recipe can use another of yours, like a sandwich made with your
focaccia. Type the recipe's name in an ingredient line. Your recipes
appear marked **Your recipe**, with calories per serving. Pick one, then
give the amount in **servings** ("2 servings focaccia") or **recipe**,
all of it: "1 recipe" of a focaccia that makes 6 servings is 6 servings.
The recipe page shows a whole-recipe line as "1x Focaccia".

![A sandwich recipe using the whole focaccia recipe](../assets/screenshots/recipe-uses-recipe.png)

The line counts the other recipe's current nutrition per serving, so
changing the focaccia changes the sandwich. A line doesn't count when:

- its unit is anything but servings or recipe, or
- the other recipe's nutrition isn't known yet, because you left some of
  it blank or none of its ingredients count.

The ingredient links to the recipe it uses, and a trail above the recipe
shows the way you came, like "Recipes › Sandwich › Focaccia". Choose a
recipe in the trail to go back, with its ticks as you left them. If you
delete the used recipe, the line stays but no longer counts. A recipe
can't use itself, or one that already uses it. Your shopping list shows
the line as written ("2 servings focaccia"), not the focaccia's
ingredients.

## Options

Some recipes are a base with choices: a margherita with toppings, a
sandwich with or without chicken. Give the recipe options instead of
writing a recipe for each mix.

In the recipe form, under **Options**, choose one style:

- **None**: the recipe as written.
- **Versions**: named variants shown as tabs, with **Original** first. Choose
  **+ Version**, name it, and add its ingredients and steps.
- **Build your own**: groups you name, like "Toppings". Each group is
  **Pick one** or **Pick any**, and holds options you name.

An option only adds. Its ingredients follow the recipe's and its steps go
in with the recipe's method. Each step says which of the recipe's steps
it comes after; 0 puts it before the first. An option can't take a line
away, so a version without the mozzarella needs a base without it. It needs
a name and at least one ingredient or step.

An option's ingredients are written like the recipe's own, including
[your recipes as ingredients](#using-one-of-your-recipes-as-an-ingredient).
Under each option, Mimos shows the calories it adds per serving. They are
always calculated from its ingredients, even when you typed the recipe's
own nutrition.

Switching style keeps what you typed. Versions become one **Pick one**
group and back when they can, and anything else waits under its own style.
Only the style you choose when you save is saved.

When you edit a recipe, the options you keep stay the same options, so
planned meals keep their picks. An option you remove drops out of the
meals that picked it.

### Cooking with options

Choose a version's tab, or press the options you want in each group. A
**Pick one** group takes one at a time, and pressing the picked one again
clears it. **Original** is nothing picked.

Picking changes three things:

- Ingredients: a version's go under its name, below the recipe's. In
  **Build your own**, everything you pick goes under **Extras**.
- Method: its steps appear in place, marked with its name.
- Nutrition per serving: it adds the option's.

Ticks stay when you change picks. Picks last until you close the browser
tab, like ticks. A link to the recipe can carry them, so a planned meal
opens with its picks. A recipe you use as an ingredient counts as written,
with nothing picked.

## Pictures

Your recipes can have up to 8 pictures. Library recipes have none.

1. Open the recipe and choose **Edit**, or start a new recipe.
2. Under **Pictures**, choose **Add pictures** and pick JPEG, PNG, or
   WebP files.
3. Choose **Save**, or **Create recipe** for a new one.

![The Pictures section of the recipe form](../assets/screenshots/recipe-pictures-form.png)

Mimos shrinks each picture to at most 1600 pixels on its longest side and
saves it as a JPEG. That also strips what the camera wrote into the file,
like where the photo was taken. A new picture says **Not saved yet** until
you save the recipe. A file the browser can't open, like an iPhone HEIC
photo on Windows or Linux, is refused; save it as a JPEG first.

Choose **Remove** under a picture, then save, to take it out. Pictures
keep the order you added them. Nothing changes until you save; **Cancel**
keeps them as they were. If one can't be saved, the form stays open and
says why.

Your [household](household.md) sees the pictures, and they travel with the
recipe in [your export](your-data.md).

## Rating a recipe

Open one of your recipes and choose a star, one to five. Choose another
to change it, or the same one to clear it. Library recipes can't be
rated.

![A recipe rated four stars out of five](../assets/screenshots/recipe-rating.png)

A rating belongs to your [household](household.md): everyone sees the same
stars, and the last rating wins. Stars show in your recipe list. Editing a
recipe keeps its rating, and the rating travels in
[your export](your-data.md).

## Editing and deleting

Open one of your recipes and choose **Edit** to change it, or **Delete** to
remove it. Library recipes are read-only.

## Duplicating a recipe

Open a recipe and choose **Duplicate** to get a copy you can edit. The
copy is titled with a number: "Bread" becomes "Bread (1)", then "Bread (2)".
It is an ordinary recipe of yours, so a library recipe you duplicate is one
you can change.

The copy has the description, servings, times, tags, nutrition,
ingredients, steps, options, and pictures. It uses the same ingredients
and recipes as the original, and has no rating or share link of its own.

## Sharing a recipe

Open one of your recipes, choose **Share by link**, then **Copy link**. In
the Android app, choose **Share** for your phone's share sheet.

Anyone with the link can read the recipe without an account, including
the recipes it uses from your [household](household.md), which they can
follow. They see nothing else of your household, and not your rating.

Edits show the next time someone opens the link. **Stop sharing** ends it
at once, as does deleting the recipe; sharing again makes a new link.
Anyone in your household can share or stop. Library recipes are already
public.

A signed-in friend can choose **Add it to your recipes** on the shared
page; others are asked to sign in or create an account first. Mimos
copies the recipe, the household recipes it uses, and the ingredients you
added, with steps, tags, nutrition, and pictures. Your rating and tabs stay
with you. The copy is theirs and doesn't follow your later changes.
Adding again makes another copy.

The Android app shares links but doesn't open them. Your friend adds the
recipe in a browser, and it shows up in their app.

## Sharing the library

Every library recipe has a public page, found through **Library** at the
top of any page. Send the link to anyone. Your own recipes are never
public unless you [share one by link](#sharing-a-recipe).

![The public library](../assets/screenshots/library.png)
