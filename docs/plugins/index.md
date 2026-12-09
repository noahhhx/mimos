# Writing a Mimos plugin

A Mimos plugin is an HTTP sidecar service the server owner runs next to
`mimos-api`. Mimos calls out; the plugin never calls back, holds no
tokens, and cannot change anything in Mimos. It may keep its own data
about a household, under a pseudonym Mimos gives it. The wire format is
specified as OpenAPI in
[`contracts/plugins/v1/`](https://github.com/noahhhx/mimos/tree/main/contracts/plugins/v1),
and TypeScript plugins can compile against the generated types in
[`@mimos/plugin-sdk`](https://github.com/noahhhx/mimos/tree/main/libraries/plugin-sdk).
The design behind it, with the reasoning, is
[ADR-0006](https://github.com/noahhhx/mimos/blob/main/docs/decisions/adr-0006-plugin-system.md),
extended by
[ADR-0017](https://github.com/noahhhx/mimos/blob/main/docs/decisions/adr-0017-plugin-week-panels.md)
for week panels and pseudonyms.

Any language that serves JSON over HTTP works. The reference plugin,
[Country of the Week](https://github.com/noahhhx/mimos/tree/main/plugins/country-week),
is plain TypeScript on `node:http` with no runtime dependencies. It runs
straight from source. [Country of the Week](country-week.md) walks through
it and is the quickest way to start your own.

## What your plugin serves

A manifest, and one endpoint per capability you declare:

- `GET /manifest` — identity and capabilities. The `schema` is
  `mimos.plugin.manifest/v1`; declare API version `1` and the
  capabilities you serve, `plan-suggestions`, `week-panel`, or both.
  Mimos validates the manifest at startup.
- `POST /v1/plan-suggestions` — Mimos sends a context snapshot and you
  respond with suggestion cards. Respond within the server's timeout
  (default 2s); a failure means you contribute nothing for that request,
  never an error for the user.
- `POST /v1/week-panel` — Mimos asks for your panel for one week, shown
  on the plan page. See [Week panels](#week-panels).

## What data your plugin receives

Mimos calls your plugin only for households that turned it on in the
Plugins page (see [Plugins](../guide/plugins.md)). For those households,
these fields are the entire data surface in v1:

- `subject` — the household, as a pseudonym: a UUID that stays the same
  for one household and your plugin, is different for every other
  plugin, and is unrelated to any member's account or name. A user on
  their own is a household of one. Members come and go, and someone who
  leaves gets a new `subject`, so treat it as the household, never a
  person. Keep what your plugin remembers against it, in your own storage.
  Mimos never shares or exports that data, and losing it only makes your
  plugin forget.
- `weekStartDate` — the Monday of the week being planned.
- `plannedSlots` — meals already in the plan: date, meal type, servings,
  not who eats them. A `recipeId` appears only for **library** recipes;
  personal recipes contribute their shape, never their identity or
  content.
- `libraryRecipes` — the library catalog: id, title, tags, servings. This
  is the only recipe data a plugin sees. Profiles, identities, personal
  recipes, and logs never cross the plugin boundary.

## What a card may contain

Mimos validates cards before a user sees them: title (required, ≤ 80
characters), blurb (≤ 200), icon (≤ 8, a short glyph), and up to 7
entries per card, 5 cards per response. Each entry must fall inside the
plan week, use a valid meal type, reference a library recipe from the
context, and carry servings in (0, 100]. Invalid entries are dropped, and
so is a card left with none.

Cards are advisory. Applying one is the user acting through the existing
plan-entry endpoint; your plugin has no write path into Mimos. Cards carry
your manifest name.

## Week panels

A plugin with the `week-panel` capability gets a section on the plan
page, collapsed until opened. Mimos sends `{subject, weekStartDate}` when
the page loads, and adds `action: {id, value}` when the user presses one
of your buttons. Without an action, render the week and change nothing.
With one, act, then render.

You answer with a panel:

- `summary` (optional): an icon (≤ 8 characters, such as a flag emoji)
  and a label (≤ 60) shown while the panel is collapsed.
- `blocks` (at most 8), drawn in order as plain text:
  - `text`: a paragraph (≤ 280).
  - `highlight`: one thing shown large, an icon, a title (≤ 80) and a
    line of text (≤ 200).
  - `wheel`: 2 to 60 segments, each a label (≤ 60) and an icon. Set
    `landing` to a segment's index and the wheel spins to it; the blocks
    after it appear once it stops. The result is yours to choose, the web
    app only animates it.
  - `actions`: 1 to 4 buttons, each an `id` (`^[a-z0-9][a-z0-9-]{0,39}$`),
    a label (≤ 40), an optional `value` (≤ 100), and `primary` for the
    main one.

Mimos drops a block it doesn't know or that breaks a limit, and keeps the
rest. A button's `id` and `value` come back through the user's browser,
so check them before acting; the only data a forged press can reach is
that household's own. If your plugin fails while rendering, the panel is
hidden; if it fails on a press, the user is told it did nothing.

## How a server enables your plugin

The owner runs your plugin next to Mimos and registers it with
environment variables on the API (see
[Adding a plugin](../self-hosting.md#adding-a-plugin)), or the equivalent
Spring configuration:

```yaml
mimos:
  plugins:
    - id: my-plugin        # optional; must match the manifest when set
      url: http://my-plugin:8080
      shared-secret: ...   # optional, for plugins off the local network
      timeout: 2s
```

With a shared secret set, Mimos sends it as a bearer token on every call,
so your plugin can refuse anyone else.

Registering makes the plugin available; each household then turns it on
in the Plugins page, which lists it by manifest name and links to its
`homepageUrl` (an absolute http(s) URL; anything else is dropped).
Changes take effect on restart. A misconfigured plugin (a duplicate id, an
id that doesn't match the manifest) fails startup; an unreachable or slow
one only logs and contributes nothing. It can never take the server
down.

## Not yet available

Designed but not built until a plugin needs them: calling back into Mimos
(service accounts), iframe UI slots, persisted or dismissible cards, and a
plugin directory. Panels have the four block types above. If your plugin
needs one of these or another block type, open an issue.
