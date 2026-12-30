import type { Metadata } from "next";
import localFont from "next/font/local";
import Script from "next/script";

import { AuthProvider } from "@/components/auth-provider";
import { ErrorReporting } from "@/components/error-reporting";
import { SiteHeader } from "@/components/site-header";

import "./globals.css";

// Self-hosted, committed font files (src/fonts/README.md): no font host is
// contacted at build or run time.
const newsreader = localFont({
  src: "../fonts/newsreader/Newsreader.woff2",
  weight: "400 500",
  style: "normal",
  display: "swap",
  variable: "--font-serif",
});

const publicSans = localFont({
  src: "../fonts/public-sans/PublicSans.woff2",
  weight: "400 600",
  style: "normal",
  display: "swap",
  variable: "--font-sans",
});

// Country flags only (ADR-0017): the unicode-range keeps it off every other
// character, and without a preload a page fetches it only to draw a flag.
const twemojiFlags = localFont({
  src: "../fonts/twemoji-flags/TwemojiFlags.woff2",
  display: "swap",
  preload: false,
  adjustFontFallback: false,
  declarations: [{ prop: "unicode-range", value: "U+1F1E6-1F1FF" }],
  variable: "--font-flags",
});

export const metadata: Metadata = {
  title: "Mimos",
  description: "A free recipe library, your own recipes, meal plans, shopping lists, and a log of what you eat.",
};

/**
 * Applies the saved theme before first paint (no flash) and handles the
 * header's theme toggle through a delegated click listener. Light is the
 * default; dark applies only once chosen. It also keeps the browser bar's
 * theme-color at the page's --bg, so the bar follows the chosen theme
 * (a tag in the markup would need a literal color, which only globals.css
 * may hold). The toggle crossfades the page where the browser can
 * (ADR-0040).
 *
 * It marks admin mode off on the root too (lib/admin-mode.ts), so the
 * server-drawn nav never flashes the Ingredients link; AppNav clears the
 * mark once React knows the choice.
 *
 * It also marks the last input on the root, data-input="keyboard" or
 * "pointer", so nothing opened from the keyboard animates (ADR-0040).
 */
const THEME_SCRIPT = `(function () {
  var root = document.documentElement;
  function paintBar() {
    var bg = getComputedStyle(root).getPropertyValue("--bg").trim();
    if (!bg) return false;
    var meta = document.querySelector('meta[name="theme-color"]');
    if (!meta) { meta = document.createElement("meta"); meta.name = "theme-color"; document.head.appendChild(meta); }
    meta.content = bg;
    return true;
  }
  try { var saved = localStorage.getItem("theme"); if (saved) root.dataset.theme = saved; } catch (e) {}
  try { if (localStorage.getItem("mimos.admin-mode") === "off") root.dataset.adminMode = "off"; } catch (e) {}
  if (!paintBar()) document.addEventListener("DOMContentLoaded", paintBar);
  document.addEventListener("keydown", function () { root.dataset.input = "keyboard"; }, true);
  document.addEventListener("pointerdown", function () { root.dataset.input = "pointer"; }, true);
  document.addEventListener("click", function (e) {
    if (!(e.target instanceof Element) || !e.target.closest("[data-theme-toggle]")) return;
    function flip() {
      var next = root.dataset.theme === "dark" ? "light" : "dark";
      root.dataset.theme = next;
      try { localStorage.setItem("theme", next); } catch (e) {}
      paintBar();
    }
    var still = root.dataset.input === "keyboard" || matchMedia("(prefers-reduced-motion: reduce)").matches;
    if (document.startViewTransition && !still) document.startViewTransition(flip);
    else flip();
  });
})();`;

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    // The theme script sets data-theme before hydration.
    <html
      lang="en"
      className={`${newsreader.variable} ${publicSans.variable} ${twemojiFlags.variable}`}
      suppressHydrationWarning
    >
      <head>
        {/* biome-ignore lint/security/noDangerouslySetInnerHtml: a constant inline script, so the saved theme applies before first paint. */}
        <script dangerouslySetInnerHTML={{ __html: THEME_SCRIPT }} />
        {/* Public URLs from the container's env (ADR-0012), set before any app code runs. */}
        <Script src="/runtime-config.js" strategy="beforeInteractive" />
      </head>
      <body>
        {/* Site-wide so the header's profile menu sees who is signed in. */}
        <ErrorReporting />
        <AuthProvider>
          <SiteHeader />
          <main className="wrap">{children}</main>
        </AuthProvider>
      </body>
    </html>
  );
}
