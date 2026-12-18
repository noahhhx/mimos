"use client";

import { useEffect } from "react";

import { PageHeader } from "@/components/page-header";
import { reportError } from "@/lib/report-error";

/**
 * What a page shows when it throws: the app's error notice with a way to
 * retry. A `digest` means the server threw and has already reported it, so
 * the browser reports only its own errors.
 */
export function ErrorPage({ error, reset }: { error: Error & { digest?: string }; reset: () => void }) {
  useEffect(() => {
    if (!error.digest) reportError(error);
  }, [error]);
  return (
    <div role="alert">
      <PageHeader title="Could not load the page." />
      {error.digest && (
        <div className="card error">
          <p className="muted">
            Error ID <code>{error.digest}</code>
          </p>
        </div>
      )}
      <p className="cta">
        <button type="button" className="button" onClick={reset}>
          Try again
        </button>
        <a href="/" className="button secondary">
          Go home
        </a>
      </p>
    </div>
  );
}
