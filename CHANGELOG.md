# Changelog

Versions follow [Semantic Versioning](https://semver.org).

## Unreleased

- Web: find a recipe from any page with the looking glass beside the links,
  on wide screens. Read
  [Find your way around](guide/index.md#find-your-way-around).
- Web: add **Admin mode** to the profile menu. Turn it off to hide the
  controls that manage your recipe book. Read
  [Find your way around](guide/index.md#find-your-way-around).
- Web and Android: give a recipe options, either **Versions** or
  **Build your own**, and pick them when you cook, plan, and log it. The
  plan, shopping list, and log follow your picks. Read
  [Options](guide/recipes.md#options).

## [0.1.6] - 2026-12-30

- Duplicate a recipe, yours or one from the library, on the web and Android,
  then edit the copy. Read
  [Duplicating a recipe](guide/recipes.md#duplicating-a-recipe).
- Web: see calories per serving when you pick a meal and in a planned
  meal's details, and calories for each ingredient on a recipe.
- Self-hosting: send metrics, traces, errors, and logs to your own tools
  (Prometheus, any OTLP collector, Sentry or GlitchTip), all off until you
  set `OTEL_EXPORTER_OTLP_ENDPOINT` or `SENTRY_DSN`. Read
  [Monitoring](monitoring.md).
- Self-hosting: the API's Prometheus metrics are on port 8082, which the
  stack doesn't publish. Health stays at `/actuator/health` on the API's
  port.
- Self-hosting: the stack logs one JSON object per line, with trace IDs.
- The web app shows a short error page, with a way to try again, when a
  page fails.
- Android: when your server's admin set up error reports, the app sends
  crashes to their tracker.
- Search your ingredients by name on the web app's Ingredients page.
- See when you last ate a recipe while you plan, on the web and Android:
  list recipes in the meal picker by **Longest ago**, **Most often**, or
  **Not logged**, or select a planned recipe. Read
  [What you've eaten lately](guide/planning.md#what-youve-eaten-lately).

## [0.1.5] - 2026-12-18

- Change and remove items on the shopping list, including the ones Mimos
  generated from your plan. The web app marks items you added with a tag.
- The shopping list says in words when it was generated.
- The web shopping list gathers ticked items in one basket at the bottom, as
  the Android app does.
- The web app asks for an amount when you plan a single food.
- Quantities show as fractions where a cook would write them, such as 1/2 cup.
- Android: show and edit plan notes.
- The web app's back link on a recipe returns to the recipe list with your
  tab, tags, and search, and shows the trail of recipes you followed.
- The web app groups thousands in calorie and macro figures and right-aligns
  the numbers in the log.
- Buttons and menus in the web app respond to touch and press, and the browser
  bar matches the theme.
- Fix: an ingredient's note shows as you wrote it, without an added comma.
- Fix: the Tonight panel keeps its shape while it loads.
- Fix: saving a recipe with many ingredients no longer slows down.
- Security: update `semver` to 7.8.6 (GHSA-rfgr-cjwv-66j6).
- Docs: a security policy with a private form to report a vulnerability.

## [0.1.4] - 2026-12-10

- Share a recipe by link (#44). Anyone with the link can read it, with its
  sub-recipes, without an account. Someone with an account can import their own
  copy. Stop sharing at any time to end the link. Android shares through the
  system share sheet.
- Plan notes (#51): write a note on one day or on a run of days, such as a
  holiday. Notes show in every week they cover. Web app only.
- Add a "This week" button to the shopping list (#45).
- Add an Ingredients tab for your own ingredients (#53). Web app only.
- Hide recipe tabs you don't use (#54). Web app only.
- Choose which tags a recipe tab filters by (#55). Web app only.
- Suggest existing tags in the recipe form (#57). Web app only.
- Shorter wording across the web app, the Android app, and the guide (#46).
- Fix: the plan, recipe, and log pickers rank food the same way. A name that
  starts with what you typed comes first (#50).
- Security: update `cross-spawn` to 7.1.2 (GHSA-w3gc-668g-rf8f) (#42).

## [0.1.3] - 2026-12-03

- Scale a recipe's ingredients to another number of servings (#31). The web app
  and the Android app both add a stepper. The change is not saved.
- Fix: a recipe's stars sit under its servings and calories in the list, so
  they no longer run past the row (#25).
- Fix: Android keeps a ticked shopping item when an older list loads after the
  tick (#26).
- Fix: Android shows "Signing out" until sign-out finishes, so a tap on
  Sign in during that time no longer does nothing (#34).
- Security: pin `cross-spawn` to 7.1.0 (GHSA-ghv9-86vm-4v8m) (#32).

## [0.1.2] - 2026-11-24

- Recipe tabs (#23). Make your own tabs, each with a cover picture and the
  recipes or tags it shows. Recipes opens on a gallery of your tabs, or on the
  tab you mark **Open by default**. Without tabs, Recipes looks as before. Web
  and Android.
- Your data export includes tabs, their covers, and your default tab.

## [0.1.1] - 2026-11-23

- Rate your household's recipes from 1 to 5 stars (#7). Tap a star to set the
  rating, tap the current star to clear it. Library recipes can't be rated.
  Web and Android. Your data export includes the ratings.
- Android: tighter shopping, log, and recipe screens (#22).
- Security: patch dependencies with open security alerts (#5, #6).

## [0.1.0] - 2026-11-20

First release. Mimos plans meals, builds the shopping list, and logs what
you eat.

- Recipes: keep your own and browse a public library, no account needed.
- Plan: lay out the week's meals, and plan single foods without a recipe (#1).
- Shopping list: generated from the week's plan.
- Log: record what you ate, with calories and macros.
- Fuel: set daily targets and see how the day compares.
- Household: share recipes, plans, and lists with other people.
- Plugins: turn add-ons on and off.
- Your data: download or restore everything you've added.
- The Android app (#2): sign in to your server and use Mimos on your phone.
- Self-host Mimos with its own sign-in server.

[0.1.6]: https://github.com/noahhhx/mimos/releases/tag/v0.1.6
[0.1.5]: https://github.com/noahhhx/mimos/releases/tag/v0.1.5
[0.1.4]: https://github.com/noahhhx/mimos/releases/tag/v0.1.4
[0.1.3]: https://github.com/noahhhx/mimos/releases/tag/v0.1.3
[0.1.2]: https://github.com/noahhhx/mimos/releases/tag/v0.1.2
[0.1.1]: https://github.com/noahhhx/mimos/releases/tag/v0.1.1
[0.1.0]: https://github.com/noahhhx/mimos/releases/tag/v0.1.0
