# Public recipe library

Anyone, signed in or not, can browse the curated recipe library at
`/recipes`, search it, and open a recipe's page at `/recipes/<slug>`. The
page shows ingredients and steps, plus a `Plan it in Mimos` link into the
app. These pages are server-rendered for search engines.

## Sub-features

- `library-list` lists every seed recipe, each as a link with its title.
- `library-search` filters with `?q=`. A miss shows `Nothing matches "<q>".`
- `library-recipe` opens a recipe page with ingredients, steps, and the back link `← Library`.
- `library-cta` links `Plan it in Mimos` to `/app`, which asks a signed-out user to sign in.

## How to get to it (user POV)

- Visit `http://localhost:3000/recipes` directly. No account is needed.
- On the home page `/`, follow the link into the library.
- Search engine results land directly on `/recipes/<slug>`.

## Driving it with the harness

Preconditions:

- Baseline from the [index](./README.md). The seed library holds 13
  recipes. `$S/doctor` prints `seed library: 13 recipes`.
- **No scenario exists yet.** Write
  `tools/harness/scenarios/public-library.spec.ts` with the `page` fixture,
  not `loggedInPage`, and keep it.

- **List.** `await page.goto("/recipes")`. The heading `Recipes` (level 1)
  is visible, and `page.locator("ul.recipe-list > li")` has 13 items,
  including the link `Shakshuka`.
- **Search hit.** Fill `getByRole("searchbox", { name: "Search the
  library" })` with `dahl`, then click `getByRole("button", { name: "Search" })`.
  The URL ends `?q=dahl`. The list shows the link `Red Lentil Dahl` and
  not the link `Shakshuka`.
- **Search miss.** Search for `volcano`. The page shows `Nothing matches
  "volcano".`
- **Open a recipe.** Click the link `Shakshuka`. The URL is
  `/recipes/shakshuka` (read the slug from the URL; don't assume it), the
  level-1 heading `Shakshuka` is visible, and so are the headings
  `Ingredients` and the steps. Take a screenshot to
  `test.info().outputPath("recipe.png")`.
- **Back.** Click the link `← Library`. The list returns.
- **Call to action.** Click the link `Plan it in Mimos`. The signed-out
  `/app` shows a `Sign in` button.
- **Run and second view.** `$S/harness ui public-library`, then
  `$S/harness api GET /api/v1/public/recipes --anon --run latest`. The
  titles in the API response match the list.

## Gotchas

- Browsing is cached and revalidated periodically, but searches stay fresh.
  A seed change can lag on the unfiltered list until revalidation. A
  restart of `web` clears it.
- 13 is the seed count from `core/core-recipes/src/main/resources/library/library-seed.json`.
  Personal recipes never appear here, so the count holds on a used database.
- Use the `page` fixture for this feature. `loggedInPage` would hide
  signed-out behavior, such as the CTA's sign-in.
