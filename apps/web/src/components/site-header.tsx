"use client";

import Image from "next/image";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useState } from "react";

import duckIcon from "@/app/icon.png";
import { ProfileMenu } from "@/components/profile-menu";

/**
 * The site-wide header: brand, the two top-level areas, the theme toggle
 * (its click handler lives in the root layout's pre-paint script) and,
 * when signed in, the profile menu. Its rule shows once the page has
 * scrolled under it (ADR-0040).
 */
export function SiteHeader() {
  const pathname = usePathname();
  const current = (prefix: string) => (pathname.startsWith(prefix) ? "page" : undefined);
  const [scrolled, setScrolled] = useState(false);
  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 0);
    onScroll();
    window.addEventListener("scroll", onScroll, { passive: true });
    return () => window.removeEventListener("scroll", onScroll);
  }, []);
  return (
    <header className="site-header" data-scrolled={scrolled || undefined}>
      <div className="wrap site-header-inner">
        <Link href="/" className="brand">
          <Image className="brand-mark" src={duckIcon} alt="" width={40} height={40} aria-hidden="true" />
          Mimos
        </Link>
        <nav className="site-nav" aria-label="Site">
          <Link href="/recipes" aria-current={current("/recipes")}>
            Library
          </Link>
          <Link href="/app" aria-current={current("/app")}>
            Kitchen
          </Link>
          <div className="site-tools">
            <button className="theme-toggle" type="button" data-theme-toggle aria-label="Toggle theme">
              <span aria-hidden="true" />
            </button>
            <ProfileMenu />
          </div>
        </nav>
      </div>
    </header>
  );
}
