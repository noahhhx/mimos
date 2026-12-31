"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect } from "react";

import { useAuth } from "@/components/auth-provider";
import { RecipeSearch } from "@/components/recipe-search";
import { useAdminMode } from "@/lib/admin-mode";

/**
 * The app shell navigation. Mobile-first: a wrapping row of links under
 * the header instead of a sidebar.
 */
const LINKS = [
  { href: "/app", label: "Kitchen" },
  { href: "/app/recipes", label: "Recipes" },
  { href: "/app/ingredients", label: "Ingredients" },
  { href: "/app/plan", label: "Plan" },
  { href: "/app/shopping-list", label: "Shopping" },
  { href: "/app/log", label: "Log" },
];

export function AppNav() {
  const pathname = usePathname();
  const adminMode = useAdminMode();
  const { user } = useAuth();
  // The pre-paint mark (app/layout.tsx) only covers the time before hydration.
  useEffect(() => {
    delete document.documentElement.dataset.adminMode;
  }, []);
  return (
    <div className="app-nav-row">
      <nav className="app-nav" aria-label="App">
        {LINKS.filter((link) => adminMode || link.href !== "/app/ingredients").map((link) => {
          const active = link.href === "/app" ? pathname === "/app" : pathname.startsWith(link.href);
          return (
            <Link key={link.href} href={link.href} className={active ? "active" : undefined}>
              {link.label}
            </Link>
          );
        })}
      </nav>
      {user && <RecipeSearch />}
    </div>
  );
}
