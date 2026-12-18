"use client";

import "./globals.css";

import { ErrorPage } from "@/components/error-page";

/** The last resort when the root layout itself throws: it replaces the whole page, header included. */
export default function GlobalError({ error, reset }: { error: Error & { digest?: string }; reset: () => void }) {
  return (
    <html lang="en">
      <body>
        <main className="wrap">
          <ErrorPage error={error} reset={reset} />
        </main>
      </body>
    </html>
  );
}
