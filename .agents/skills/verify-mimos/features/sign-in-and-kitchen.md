# Sign-in and Kitchen home

A visitor signs in or creates an account through Keycloak's Mimos-themed
pages and lands on the Kitchen home (`/app`), with tonight's meal and the
week rail (`This week`). The profile menu shows who is signed in and links
to `Your data`, where the user exports and imports their account. Sessions
survive reloads and expire cleanly.

## Sub-features

- `auth-sign-in`: `Sign in` leads to the Keycloak form (`#username`, `#password`, `#kc-login`), then `/app`.
- `auth-register`: `Create account` on `/` leads to Keycloak's `Register`, then `/app`.
- `auth-theme`: the Keycloak pages wear the Mimos theme and follow light or dark.
- `auth-session`: stay signed in across reloads, and expire cleanly.
- `profile-menu`: the banner's `Profile` button (`aria-expanded`), the user's name, `Member since …`, and Escape to close.
- `admin-mode`: the profile menu's `Admin mode` switch hides the recipe book controls and the `Ingredients` link; on by default.
- `kitchen-home`: Tonight, the week rail, and the plugin's suggestion.
- `kitchen-options`: tonight's dinner names its picks, counts them in `kcal each`, and `Start cooking` carries `?options=`.
- `account-data`: `Your data` exports and imports the account.
- `app-pages`: every signed-in page loads without errors, and the nav does not overflow.

## How to get to it (user POV)

- On the home page `/`, click `Sign in` or `Create account`.
- Visiting any `/app` page while signed out shows `Sign in`.
- Once signed in, open the banner's `Profile` menu and follow the link
  `Your data` (`/app/account`).

## Driving it with the harness

Preconditions:

- Baseline from the [index](./README.md). Doctor's `user test can sign in`
  passes.

- **Sign in and profile.** `$S/harness ui login`. Through the real
  Keycloak form, it lands on `/app` with the heading `This week`. The
  `Profile` menu shows `test` and `Member since`, and Escape returns
  focus. `Your data` opens the level-1 heading `Your data`. Back on `/`,
  the link `Open the app` shows and `Create account` does not.
- **As another user.** `$S/harness ui login --as test2 --run latest`
  shows `test2`.
- **Register.** `$S/harness ui account-data --run latest` registers 2
  accounts through `Create account`. Then run `$S/harness sql "select
  count(*) from user_profile" --run latest`. The count grows by 2.
- **Theme.** `$S/harness ui keycloak-theme --run latest`. It takes
  screenshots at phone and desktop width, in light and dark.
- **Session.** `$S/harness ui stay-signed-in --run latest` and
  `$S/harness ui session-expiry --run latest`.
- **Kitchen.** `$S/harness ui kitchen-home --run latest`.
- **Kitchen with options.** `$S/harness ui recipe-options --run latest`, its
  second test. A recipe with an option is planned for today through the
  API; Tonight shows `.tonight-options` (`Extra oil`), `.facts` counts its
  calories in `kcal each`, and `Start cooking` opens
  `/app/recipes/<uuid>?options=<uuid>` with the option pressed.
- **Admin mode.** `$S/harness ui admin-mode --run latest`. The `Admin mode`
  switch in the `Profile` menu turns `Edit`, `+ New recipe`, `Hide tab` and
  the `Ingredients` link off and on; the choice survives a reload.
- **Every page.** `$S/harness ui app-pages --run latest` and
  `$S/harness ui app-nav --run latest`.

## Gotchas

- The Kitchen's h1 is a greeting that changes with the hour. Wait for the
  heading `This week` instead.
- `harness token` and `harness api` use a password grant. They prove the
  realm works, not the browser sign-in. Only `ui` proves `auth-sign-in`.
- Keycloak's realm users are imported on start. Doctor's token check is
  what proves the import finished, not the container's health.
- Every sign-in lands on the Kitchen, which asks for this week's shopping
  list. With no list yet, `summary.md` shows `GET
  /api/v1/plans/<monday>/shopping-list → 404` under failed requests, plus
  one console error. That is expected and not a failure of the journey.
- Next.js's route announcer is an alert too. Scope `role=alert` to `main`
  or `header, main`.
