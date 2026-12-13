# ADR-0039: Press and popover motion

- Status: Superseded by [ADR-0040](adr-0040-depth-and-purposeful-motion.md)
- Date: 2026-12-13
- Amends: [ADR-0008](adr-0008-visual-direction.md) ("no motion"; ADR-0017
  already added the wheel)

## Context

ADR-0008 rules out animations and transitions, and ADR-0017 made one
exception, the week panel's wheel. A review of the web app against
interface-motion guidance found two places where a little motion tells the
user something that color cannot. A tapped button looks the same until the
next page renders, so a slow request feels like a missed tap. A menu that
appears all at once gives no sign of the button that opened it.

Both are small, fast, and shown only after the user acts. Nothing else in
the review needed motion, and the rest of ADR-0008 (straight edges, no
shadows) is not in question.

## Decision

Motion in the web app is allowed in exactly these cases, and nowhere else:

- **The week panel's wheel** (ADR-0017), unchanged.
- **Button press.** `.button` shrinks to `scale(0.97)` while `:active`, with
  `transition: transform 140ms var(--ease-out)`. Only `transform`
  transitions; fills change at once (the `:active` fills are not motion).
- **Popover panels.** The profile menu's panel (`.profile-panel`), the
  ingredient picker's option list (`.picker-options`) and the plan's meal
  picker (`.picker`) enter over 150ms with `opacity` 0 to 1 and `scale`
  0.96 to 1, set with `@starting-style`. Each scales from the corner nearest
  its trigger: top right for the profile menu, top for the option list,
  bottom for the meal picker that sticks to the bottom edge. They never
  start from `scale(0)`, and they close at once.

Every one is off under `prefers-reduced-motion`. `--ease-out`
(`cubic-bezier(0.23, 1, 0.32, 1)`) is defined once in `:root`.

`npm run check` enforces this: the repository rule "no motion or rounded
corners in the web app" allows transitions and animations only in a short
list of selectors (`.wheel`, `.button`, `.profile-panel`, `.picker-options`,
`.picker`). A new case needs an ADR and an addition to that list.

## Consequences

- `docs/design/index.md` lists the exceptions beside the rule.
- Hover rules apply only to a mouse (`@media (hover: hover) and (pointer:
  fine)`), so a tap does not leave a hover state on; the press fill and
  scale are the touch feedback.
- Keyboard-opened menus animate like pointer-opened ones. Exits are not
  animated, which keeps the markup unchanged.
