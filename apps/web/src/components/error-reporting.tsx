"use client";

import { useEffect } from "react";

import { startErrorReporting } from "@/lib/report-error";

/** Starts error reporting in the browser when the operator set a SENTRY_DSN; otherwise it does nothing. */
export function ErrorReporting() {
  useEffect(() => {
    startErrorReporting();
  }, []);
  return null;
}
