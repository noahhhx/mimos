import type { ReactNode } from "react";

/**
 * Something to tick off: an ingredient while cooking, or a shopping list
 * item. The browser's checkbox sits invisible over a square box that fills
 * amber, its tick wipes in, and a rule draws through the text (ADR-0040).
 */
export function Tick({
  checked,
  onChange,
  children,
}: {
  checked: boolean;
  onChange: (checked: boolean) => void;
  children: ReactNode;
}) {
  return (
    <label className="tick">
      <input type="checkbox" checked={checked} onChange={(event) => onChange(event.target.checked)} />
      <span className="tick-box">
        <svg aria-hidden="true" viewBox="0 0 12 12">
          <path d="M2.5 6.4l2.3 2.3 4.7-5" />
        </svg>
      </span>
      <span className="tick-text">{children}</span>
    </label>
  );
}
