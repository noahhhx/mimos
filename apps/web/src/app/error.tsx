"use client";

import { ErrorPage } from "@/components/error-page";

/** A page that throws shows this inside the site header (Next.js error boundary). */
export default function PageError({ error, reset }: { error: Error & { digest?: string }; reset: () => void }) {
  return <ErrorPage error={error} reset={reset} />;
}
