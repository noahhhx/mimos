import { useEffect, useState } from "react";

/**
 * Keeps the last value shown for `ms` after `value` turns null, so a panel
 * can play its exit (ADR-0040). `leaving` is true over that time; the caller
 * marks the element `inert` and `data-leaving` then. A value that returns
 * while leaving cancels the exit, and the transition turns around.
 */
export function useLeaving<T>(value: T | null, ms: number): { shown: T | null; leaving: boolean } {
  const [last, setLast] = useState<T | null>(value);
  if (value !== null && value !== last) {
    setLast(value);
  }
  useEffect(() => {
    if (value !== null) {
      return;
    }
    const timer = window.setTimeout(() => setLast(null), ms);
    return () => window.clearTimeout(timer);
  }, [value, ms]);
  return { shown: value ?? last, leaving: value === null && last !== null };
}
