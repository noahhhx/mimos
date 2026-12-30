# ADR-0046: Switch

- Status: Accepted
- Date: 2026-12-30
- Amends: [ADR-0040](adr-0040-depth-and-purposeful-motion.md) (adds one
  motion case)

## Context

The profile menu's "Admin mode" row showed its state as muted "On" or "Off"
text. The owner reviewed the screenshots and asked for a slider.

## Decision

**A switch for a setting that applies at once.** The row's `role="switch"`
button holds a 36x20px track and a 12px thumb. Things ticked off (ingredients,
steps, the shopping list) keep their checkbox (ADR-0040).

**Square, and drawn from the palette.** No `border-radius`. Off, the track is
a `--muted` outline and the thumb a `--muted` square. On, the track fills
`--accent` and the thumb is `--on-accent`, the colors of a ticked box.

**Motion.** On a change the thumb slides 16px over 160ms on `--ease-out`
while the track's fill and the colors fade over 160ms. A press scales the
track to 0.95 over 140ms. Each is a CSS transition, so it reverses from where
it is when interrupted.

**Keyboard is instant.** Switched from the keyboard, nothing animates, as for
every case in ADR-0040.

**Reduced motion keeps the color fade.** The thumb changes sides at
once and the press does not scale. The colors still fade.

**The thumb is a border, not a background.** Forced-colors mode drops
backgrounds but keeps borders, so the thumb stays visible there.

## Consequences

- `.switch` joins `MOTION_ALLOWED`, so `npm run check` allows transitions on
  it and still fails on a neighbor such as `.switch-row`.
- A new switch elsewhere reuses `.switch`. It does not get its own motion.
