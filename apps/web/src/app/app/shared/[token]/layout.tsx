import type { Metadata } from "next";
import type { ReactNode } from "react";

/** The token is in this page's URL, so keep it out of search and out of the Referer header (ADR-0037). */
export const metadata: Metadata = {
  robots: { index: false, follow: false },
  referrer: "no-referrer",
};

export default function ImportSharedRecipeLayout({ children }: { children: ReactNode }) {
  return children;
}
