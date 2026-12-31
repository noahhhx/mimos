# Visual design

The web app's look is **Evening Kitchen**: warm paper, cream and espresso,
one amber accent, a book serif for headings, large readable type, and a
left rail that keeps context in view. The decisions and their reasons are
in [ADR-0008](../decisions/adr-0008-visual-direction.md); this page is the
working reference for building pages in that style. The code is the
source of truth: tokens in `apps/web/src/app/globals.css`, layout in
`apps/web/src/components/`.

The original mockup, [`evening-kitchen.html`](evening-kitchen.html), is
kept as the record ADR-0008 cites. It predates the build (it loads fonts
from Google and uses older token names), so where it and the app differ,
the app wins.

## Rules

- **Light by default.** Light values live in `:root`, dark ones in
  `:root[data-theme="dark"]`, applied only when the user picks dark with
  the header toggle. The OS setting is not followed. The browser bar's
  `theme-color` follows `--bg`, set by the same script.
- **Colors only through tokens.** No literal colors in components. A new
  color is a new token with light and dark values and a contrast check
  (4.5:1 for normal text).
- **Errors use `--danger`**, never `--accent`, so an error never looks like
  a highlight.
- **Straight edges.** No `border-radius` anywhere.
- **Shadows only for what floats** (ADR-0040). Menus, the option list, the
  meal picker, the phone sheet and the barcode dialog use `--shadow-raised`
  instead of a border; plugin suggestion cards use `--shadow-card`. Rules,
  tables, inputs and flat panels keep `--line`.
- **Motion with a job, and nothing else** (ADR-0040). The wheel's spin, a
  button's press, the profile menu and meal picker entering and leaving,
  the plan inspector as a phone sheet, ticking things off, the admin mode
  switch ([ADR-0046](../decisions/adr-0046-switch.md)), plugin panels
  opening, the theme crossfade, and a loading picture's fade. Nothing
  opened or closed from the keyboard animates. Every case is a transition,
  is off or reduced to a fade under `prefers-reduced-motion`, and uses
  `--ease-out` or `--ease-drawer`. `npm run check` fails on any other
  transition or animation. Hover changes color only.
- **Hover is for a mouse.** Every `:hover` rule sits in
  `@media (hover: hover) and (pointer: fine)`, so a tap never leaves a
  hover state on. A press shows at once through `:active`.
- **Tap targets are 44px.** On a touch screen `.button.small` grows its hit
  area to 44px with an invisible `::before`. Controls are not selectable and
  have no tap flash or double-tap zoom; content stays selectable.
- **Numbers and times read as people say them.** Calories and macros go
  through `formatNumber` (thousands separators for the locale), and number
  columns are right-aligned with tabular figures. A past time goes through
  `whenText`: "today at 3:14 PM", "yesterday at …", a weekday within a week,
  a date after that.
- **No italics** anywhere.
- **Fonts are committed files** in `apps/web/src/fonts/`, loaded with
  `next/font/local`. Never a font host or a font npm package. Its README
  says how to rebuild them.

## Tokens

Contrast is measured against `--bg`.

| Token | Light | Dark | Role |
| ----- | ----- | ---- | ---- |
| `--bg` | `#f4eee5` | `#191512` | Page ground. |
| `--surface` | `#fbf7f1` | `#221c18` | Panels (the Tonight panel, cards), inputs. |
| `--hover` | `#efe6da` | `#2b241f` | Raised and hover fills, selected table rows. |
| `--fg` | `#2b221c` | `#f1e7d9` | Text. 13.5:1 / 14.8:1. |
| `--muted` | `#76685c` | `#a8998b` | Secondary text and labels. 4.7:1 / 6.6:1. |
| `--line` | `#ddd2c3` | `#3a312a` | Every rule and border. Low contrast by design. |
| `--accent` | `#94560f` | `#e9aa50` | Amber, the one accent: rules, the active nav item, primary buttons, link hover, the focus ring. 5.1:1 / 8.9:1. |
| `--on-accent` | `#fbf7f1` | `#191512` | Text on amber buttons. 5.5:1 / 8.9:1. |
| `--danger` | `#a84a25` | `#d97a4f` | Errors and destructive buttons. 5.0:1 / 5.9:1. |

## Type

- `--serif` is **Newsreader** (upright, 400–500): `h1`, recipe and meal
  titles, ledes, method steps, big numbers. `h1` is weight 400 at
  `clamp(40px, 7vw, 68px)`.
- `--sans` is **Public Sans** (400–600): body text, UI and labels. Body
  text is 17px with `line-height: 1.6`.
- Section labels (`h2`, `.eyebrow`, `dt`, form labels) are 13px Public
  Sans, weight 600, uppercase, `letter-spacing: 0.08em`, in `--muted`.
- `--mono` is only for `pre` and `code`.
- Method steps are serif at about 23px, readable from the counter, on a line of
  at most 34em.
- Tracking follows size: serif at 40px and up is `-0.02em`, 24 to 39px
  `-0.01em`, body text 0, uppercase labels `0.08em`.
- Quantities use fractions where a cook would (½, ¼, ¾, ⅓, ⅔); metric
  units, servings and whole recipes keep decimals (`formatQuantity`, shared with
  Android).
- Paragraphs and list text use `text-wrap: pretty`, and titles `balance`, so no word is left
  alone on a last line. Nothing is smaller than 11px.

## Words

Text is part of the design, and the shortest text that keeps its meaning
wins.

- **Cut first.** Drop a lede, hint, or label the heading, the controls, or
  the layout already says. Keep what a user needs to decide: what a
  destructive action loses, who can see shared data.
- **One name per thing**, the same on web, Android, the guide, and API
  errors: recipe, library, tab, plan, shopping list, log, fuel, household,
  plugin, server, account, sign in, sign out.
- **Errors** read "Could not save the recipe." and add what to do only when
  there is something to do.
- **Buttons** are a verb, with an object only when the verb alone is
  ambiguous. In-progress labels end in `…` ("Saving…").
- Sentence case, straight quotes, no exclamation marks, no "please" or
  "successfully". No em dashes.
- `npm run check` fails on curly quotes, em dashes, "The API rejected",
  filler ("You need to", "please", "whoever runs it", "this Mimos"), and
  "instance" in the user docs. The rest is judgment.

## Layout and components

- **`PageHeader`** (`page-header.tsx`): an optional eyebrow, the serif
  `h1` and the short amber rule (64×2px), with actions such as week
  navigation beside the title on wide screens and under it on phones.
  Every page starts with it or with `SplitPage`.
- **`SplitPage`** (`split-page.tsx`): the rail layout. A rail of about
  300px holds the page's identity and context; the main column holds the
  work. Below 880px the rail stacks above the main column. The main column
  is a CSS container, so rows inside it respond to its width, not the
  viewport's. Pages that don't suit a rail (forms, the plan grid) use a
  single column with `PageHeader`.
- **Recipe search** (`recipe-search.tsx`): a `Combobox` right of the
  app nav's links, signed in only, drawn as a looking glass and an
  underline: no box, no placeholder. Its accessible name is "Find a
  recipe". Below 880px it is not shown. It lives beside the `nav`, not in
  it, because `.app-nav` scrolls and would clip the list.
- **Profile menu** (`profile-menu.tsx`): signed in, the header's right
  holds a user icon in a square beside the theme toggle. It opens
  a `--surface` panel with their name, member-since date, "Your data",
  an "Admin mode" switch (a slider at the right edge; clicking the row keeps
  the menu open) and "Sign out"; Escape or a click outside closes it.
  Signed out, it is not shown.
- **`RecipeList`** (`recipe-list.tsx`): recipes as rows (serif title,
  muted description, small tags, minutes and kcal on the right), the
  whole row being the link.
- **Recipe options** ([ADR-0045](../decisions/adr-0045-recipe-options.md)).
  The rules are `src/lib/recipe-options.ts`, tested from
  `libraries/test-cases/recipe-options.json`; screens only ask it.
  `RecipeChoices` (`recipe-choices.tsx`) draws the choices. Versions are
  tabs (`.versions`, "Original" first, the picked one under an amber rule),
  or a select named Version in the plan inspector, the meal picker, and the
  Log. Every other group is tiles (`.tile`: the name in serif, "+165 kcal"
  under it) below the group's name and its rule, "Pick one" or "Pick any".
  Each is a button with `aria-pressed` and a 44px tap, and keeps its place
  as picks change, so focus stays. On a recipe page the choices come in
  the rail before the ingredients on a phone, and above the method from
  880px; the page holds two copies and CSS hides one. What an option adds
  is marked in `.from`, small amber capitals: in the ingredient list, one
  heading, the version's name or "Extras" for every other pick; in the
  method, the option's name above each of its steps, which get a 3px amber
  rule. There is no sticky summary: the nutrition is already on the page.
  The recipe form's Options section is a radio choice (None, Versions,
  Build your own); a version, group, or option is a bordered block, and
  its ingredient rows are `IngredientRows`, the same rows the recipe's own
  list uses.
- **Buttons**: `.button` is filled amber, `.button.secondary` is a soft
  fill of `--fg` (`--fill-soft`, deeper on hover and press), `.button.danger`
  is outlined in `--danger`. A label that changes while the button works
  ("Add", "Adding…") goes through `BusyLabel`, so the button keeps its
  width.
- **Header**: sticky, `--bg` at 72% with a blur; its rule shows once the
  page scrolls. Solid under `prefers-reduced-transparency`.
- **Notices**: `.card.error` (with `role="alert"`) and `.card.ok` (with
  `role="status"`) have a 3px left border in `--danger` or `--accent`.
- Pages must work at 390px with no horizontal scroll, in both themes.

## Sign-in pages

Keycloak's pages (sign in, register, errors) use the `mimos` login theme
in `deploy/keycloak/themes/mimos/` ([ADR-0010](../decisions/adr-0010-keycloak-login-theme.md)):
the brand above a `--surface` card holding a `PageHeader`-style title and
rule, the app's labels, inputs, and buttons, and errors in `--danger`. It
restyles Keycloak's `keycloak.v2` templates with CSS and one script,
`js/theme.js`, which applies the app's light or dark choice and adds
the theme toggle beside the brand
([ADR-0021](../decisions/adr-0021-keycloak-follows-app-theme.md)).

- Its tokens in `resources/css/mimos.css` mirror the light and dark
  values in `globals.css`; change both together.
- The app sends its theme as `mimos_theme` on every sign-in and sign-up
  request; the script stores it on Keycloak's origin for the pages that
  follow. A toggle on Keycloak's pages lasts there only.
- The fonts are the app's own files, copied in by
  `deploy/keycloak/Dockerfile`.
- After a change, rebuild the Keycloak image (`harness up` does) and run
  `harness ui keycloak-theme`; its screenshots show each page at phone
  and desktop width, light and dark.

## Documentation site

The docs site (the user guide; this page is repo-only) wears Evening
Kitchen too: `docs/assets/stylesheets/mimos.css` over Material for MkDocs'
stock templates (`extra_css` in `mkdocs.yml`).

- **Tokens mirror `globals.css`**, light and dark, mapped onto Material's
  `--md-*` variables. Change them with the app's. Two docs-only tokens,
  `--code-string` and `--code-number`, color syntax highlighting beside the
  amber keywords (5:1 or better on `--surface`).
- **Fonts** are the app's files: `docs/assets/fonts/` holds symlinks into
  `apps/web/src/fonts/` (with the OFL texts), and `theme.font: false`
  keeps Material from loading Google Fonts.
- **Same rules:** light by default (the palette toggle has no `media`
  query, so the OS setting is not followed), straight edges, no shadows or
  motion, no italics, errors and warnings in `--danger`.
- **Type:** `h1` is the serif with `PageHeader`'s amber rule; `h2` is a
  serif section heading over a `--line` rule (long-form pages need the
  hierarchy the app's small `h2` labels don't give); `h3` is the serif at
  22px; `h4` and smaller, table headers, nav sections and "Table of
  contents" are the uppercase labels.
- **Components:** admonitions are notices (a `--surface` panel with a 3px
  left rule), `.md-button--primary` is the amber button, and
  `<div class="grid cards" markdown>` gives the home page's bordered cards.
  Content images get a 1px `--line` frame, since the app screenshots in
  `docs/assets/screenshots/` share the page's background.
- **CSS only**, no `custom_dir` template overrides or hooks, so the site
  builds the same under Zensical's classic variant if we move to it.

Preview with `mkdocs serve` in the devenv shell; check a change in both
themes and at phone width.

## Kitchen home

The signed-in home (`app/app/page.tsx`) answers "what am I cooking
tonight?". Its choices are pure functions in `src/lib/kitchen.ts`, unit
tested in `test/kitchen.test.ts` from `libraries/test-cases/kitchen.json`,
which the Android app's Kitchen tab runs too; the `kitchen-home` harness scenario
covers the page end to end.

- **Rail:** the date in the user's locale, a greeting by local hour
  ("Good morning." 05:00–11:59, "Good afternoon." 12:00–17:59, "Good
  evening." otherwise) as the `h1`, then **This week**: Monday to Sunday,
  each day's first dinner as a link or "Nothing yet", today marked in
  amber.
- **Tonight:** today's first dinner, with its description, total minutes,
  planned servings and kcal per serving, "Start cooking" and "Swap meal".
  A recipe planned with options names them in amber under the title, counts
  them in the kcal, and "Start cooking" opens it with them picked.
  With no dinner today it shows the latest main meal under "Today" (lunch,
  then breakfast, then a snack); with nothing planned, "Nothing planned"
  and "Plan tonight". "Today" is the local date
  (`todayIso()`), never the UTC one.
- **Still to buy · N of M:** at most five rows of the week's shopping list,
  unchecked items first. A list that was never generated shows "No list
  yet" and a link to the shopping page; the home page never generates
  one.
- **A thought for {day}:** the first plugin card with a dinner on an open
  evening from today on, showing that card's title, blurb, proposed recipe
  and plugin attribution. "Add to {day}" adds that one entry through the
  plan-entry endpoint (`applySuggestionEntries`, shared with the plan
  page; ADR-0006). No such card, or no plugins, hides the block. With the
  current plugin contract this block rarely appears mid-week;
  [ADR-0009](../decisions/adr-0009-plugin-context-today.md) proposes a
  fix.
- The profile lives in the header's profile menu, not on this page.

The page only reads data. Each block loads and fails on its own, with an
inline alert in the block that failed.
