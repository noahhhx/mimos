"use client";

import { useRef, type PointerEvent, type ReactNode } from "react";

/** Below this width the inspector is a sheet over the bottom of the page (globals.css). */
const SHEET_QUERY = "(max-width: 1099px)";
/** A drag down past this many pixels closes the sheet. */
const CLOSE_DISTANCE = 80;
/** A flick faster than this many pixels per millisecond closes it, however short. */
const CLOSE_VELOCITY = 0.11;

type Drag = { pointerId: number; startY: number; startTime: number; dy: number };

/**
 * The plan inspector's frame (ADR-0040). On a wide screen it is a plain box
 * in the rail. Below 1100px it is a sheet: it rises from the bottom edge,
 * follows a drag down from its top, closes on a long drag or a flick and
 * springs back otherwise, and resists a drag up. It stays mounted while the
 * selection changes, so switching meals does not replay the rise.
 */
export function InspectorSheet({
  leaving,
  onClose,
  children,
}: {
  leaving: boolean;
  onClose: () => void;
  children: ReactNode;
}) {
  const drag = useRef<Drag | null>(null);

  const onPointerDown = (event: PointerEvent<HTMLDivElement>) => {
    const target = event.target as Element;
    if (
      drag.current !== null ||
      !event.isPrimary ||
      !window.matchMedia(SHEET_QUERY).matches ||
      !target.closest(".sheet-grab, .inspector-head") ||
      target.closest("button, a, input, select, textarea")
    ) {
      return;
    }
    drag.current = { pointerId: event.pointerId, startY: event.clientY, startTime: performance.now(), dy: 0 };
    event.currentTarget.setPointerCapture(event.pointerId);
    event.currentTarget.dataset.dragging = "";
  };

  const onPointerMove = (event: PointerEvent<HTMLDivElement>) => {
    const current = drag.current;
    if (current === null || event.pointerId !== current.pointerId) {
      return;
    }
    current.dy = event.clientY - current.startY;
    // Down follows the finger; up resists more the further it goes.
    const y = current.dy >= 0 ? current.dy : -((-current.dy * 0.55 * 300) / (300 + 0.55 * -current.dy));
    event.currentTarget.style.transform = `translateY(${y}px)`;
  };

  const onPointerEnd = (event: PointerEvent<HTMLDivElement>) => {
    const current = drag.current;
    if (current === null || event.pointerId !== current.pointerId) {
      return;
    }
    drag.current = null;
    const velocity = Math.abs(current.dy) / Math.max(1, performance.now() - current.startTime);
    const element = event.currentTarget;
    delete element.dataset.dragging;
    // Clearing the drag's transform lets the CSS transition carry the sheet
    // from where the finger left it: home, or out when closing.
    element.style.transform = "";
    if (current.dy > CLOSE_DISTANCE || (current.dy > 10 && velocity > CLOSE_VELOCITY)) {
      onClose();
    }
  };

  return (
    <div
      className="inspector-sheet"
      data-leaving={leaving || undefined}
      inert={leaving}
      onPointerDown={onPointerDown}
      onPointerMove={onPointerMove}
      onPointerUp={onPointerEnd}
      onPointerCancel={onPointerEnd}
    >
      <div className="sheet-grab" aria-hidden="true" />
      {children}
    </div>
  );
}
