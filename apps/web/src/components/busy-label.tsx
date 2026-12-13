/**
 * A button label that changes while the button works ("Add", "Adding…").
 * Both labels share one grid cell and the hidden one keeps its space, so
 * the button stays the width of the longer and nothing beside it moves
 * (ADR-0040).
 */
export function BusyLabel({ busy, idle, working }: { busy: boolean; idle: string; working: string }) {
  return (
    <span className="busy-label">
      <span aria-hidden={busy || undefined}>{idle}</span>
      <span aria-hidden={!busy || undefined}>{working}</span>
    </span>
  );
}
