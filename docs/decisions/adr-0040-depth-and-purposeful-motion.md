# ADR-0040: Depth and purposeful motion

- Status: Accepted
- Date: 2026-12-13
- Supersedes: [ADR-0039](adr-0039-press-and-popover-motion.md)
- Amends: [ADR-0008](adr-0008-visual-direction.md) ("no soft shadows",
  "no motion")

## Context

ADR-0039 allowed a button's press and three popovers' entrance. A second
review of the web app, against Emil Kowalski's interface skills
(`emil-design-eng`, `apple-design`, `find-animation-opportunities`,
`remove-animations`, `choreograph`, `fix-layout-shift`, `interrupt-ui`),
found more places where depth or a little motion tells the user something
that a flat change cannot:

- A menu or sheet drawn with the same 1px border as the page's rules reads
  as part of the page, not as something laid over it.
- Outlined secondary buttons compete with the rules and table lines around
  them.
- The plan's inspector appears over the bottom of a phone screen from
  nowhere, and only a small × closes it.
- A menu fades in but blinks out, and a checkbox, a plugin panel, a theme
  switch and a loading picture all change in one frame.

The owner reviewed sixteen proposals as before/after mockups
(`docs/design/mockups/emil-skills/index.html`) and took thirteen. Soft
corners, hold-to-delete and a segmented week navigation were declined.
The palette, the type, light by default, and straight edges stay as
ADR-0008 set them.

## Decision

**Edges stay straight.** No `border-radius` anywhere, as before.

**Depth for what floats.** Two tokens with light and dark values:
`--shadow-raised` (a 1px ring at about 6% of `--fg` plus a soft drop) for
the profile menu, the ingredient option list, the meal picker, the plan
inspector as a phone sheet, and the barcode dialog; `--shadow-card` (the
ring and a hint of drop) for plugin suggestion cards. These surfaces lose
their border. Rules between rows, tables, inputs and flat panels keep
`--line`.

**Secondary buttons are a soft fill.** `.button.secondary` has no outline
and a fill of `--fg` at 6%, 10% on hover and 14% pressed
(`--fill-soft*`). Primary stays amber, danger stays outlined in
`--danger`.

**The header is a material.** The sticky header is `--bg` at 72% with a
blur, and its bottom rule shows only once the page has scrolled. It is
solid under `prefers-reduced-transparency`.

**Motion is allowed in exactly these cases**, each off or reduced to an
opacity change under `prefers-reduced-motion`, each a CSS transition so it
reverses from where it is when interrupted:

- **The week panel's wheel** (ADR-0017), unchanged.
- **Button press**, `scale(0.97)` over 140ms (from ADR-0039).
- **The profile menu and the meal picker** enter over 150ms (opacity, and
  scale from 0.96, from the corner nearest the trigger) and leave over
  110ms (opacity, scale to 0.97). They stay mounted while leaving and take
  no clicks then.
- **Nothing opened from the keyboard animates.** A menu opened with Enter
  or Space, or closed with Escape, changes at once. The ingredient option
  list opens as you type, so it never animates (ADR-0039 animated it).
- **The plan inspector on a phone** (below 1100px) is a sheet: it rises
  over 420ms on `--ease-drawer` when it opens from nothing and leaves over
  250ms. It follows a drag down 1:1, closes past 80px or on a flick
  (0.11px/ms), springs back otherwise, and resists a drag up.
- **Ticking something off** (ingredients, method steps, the shopping
  list): the square box fills amber over 140ms, its tick wipes in over
  200ms, and a rule draws through the text over 240ms as it turns muted.
  Unticking runs it back.
- **Plugin week panels** grow open and closed over 240ms while their body
  fades, and the + turns 45° into ×.
- **The theme toggle** crossfades the page over 260ms with the View
  Transitions API, where the browser has it.
- **A picture that has to load** fades in from a light blur over 320ms. A
  picture already loaded shows at once.

`--ease-out` (`cubic-bezier(0.23, 1, 0.32, 1)`) and `--ease-drawer`
(`cubic-bezier(0.32, 0.72, 0, 1)`) are defined once in `:root`.

**Details with no motion:**

- A button whose label changes while it works ("Add" to "Adding…") keeps
  the width of its longer label.
- Tracking follows size: serif text of 40px and up is `-0.02em`, 24 to
  39px is `-0.01em`, body text is 0, and the small uppercase labels are
  `0.08em` (from `0.12em`).
- Quantities read as cooks write them: a remainder of a quarter, a third,
  a half, two thirds or three quarters shows as ¼, ⅓, ½, ⅔ or ¾ ("1½
  cups", "½ onion"). Metric units, servings and whole recipes keep
  decimals ("1.5 kg", "1.5 servings", "1.5x"). The web and Android share
  the cases in `libraries/test-cases/recipe-text.json`, and Public Sans,
  which sets quantities, gains ⅓ and ⅔ in its subset.

`npm run check` enforces the motion list: the rule "no motion or rounded
corners in the web app" allows transitions and animations only in the
selectors of `MOTION_ALLOWED`. A new case needs an ADR and an entry there.

## Consequences

- The docs site and the Keycloak theme keep ADR-0008's flat look: they
  have no menus, sheets or checklists, and their buttons are few.
- The profile menu and meal picker stay in the DOM a moment after closing,
  hidden from assistive tech and pointers.
- Rejected, and not to be added without a new ADR: motion on the app nav,
  recipe tabs and page changes (used too often), staggered list entrances,
  hover lift or scale, counting-up numbers, loading shimmer, toasts, and
  bounce on anything not thrown by a gesture.
