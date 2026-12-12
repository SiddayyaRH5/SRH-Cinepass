import React from "react";
import { Link } from "react-router-dom";
import { House, Clapperboard, Building2, LifeBuoy } from "lucide-react";

import BrandLogo from "./BrandLogo";
import AuthFooter from "./AuthFooter";
import ThemeToggle from "./ThemeToggle";

const LINKS = [
  { to: "/", label: "Home", icon: House },
  { to: "/movies", label: "Movies", icon: Clapperboard },
  { to: "/theatres", label: "Theatres", icon: Building2 },
  { to: "/support", label: "Support", icon: LifeBuoy },
];

/**
 * Shared authentication shell: a compact in-flow navigation bar, the
 * cinematic theatre backdrop, the centred two-column experience and the
 * compact footer. The shell is theme-aware so both panels switch together.
 */
export default function AuthLayout({ children, mode = "login" }) {
  const isSignup = mode === "signup";

  return (
    <div className="cine-auth-shell relative flex flex-col overflow-hidden bg-[#050b18] text-white">
      <div className="cine-auth-backdrop absolute inset-0" aria-hidden="true" />
      <div
        className="absolute inset-0 bg-[radial-gradient(circle_at_74%_18%,rgba(8,185,245,0.16),transparent_34%)]"
        aria-hidden="true"
      />
      <div
        className="absolute inset-x-0 bottom-0 h-2/3 bg-[radial-gradient(ellipse_at_50%_100%,rgba(37,99,235,0.12),transparent_62%)]"
        aria-hidden="true"
      />

      <header className="relative z-20 px-2 pt-2 sm:px-3">
        <nav
          data-testid="auth-navbar"
          className="cine-auth-nav mx-auto flex h-14 max-w-[1560px] items-center justify-between gap-2 rounded-2xl border border-white/[.08] bg-[#080b0f]/90 px-3 shadow-2xl backdrop-blur-xl sm:h-16 sm:px-6"
        >
          <Link to="/" className="group flex shrink-0 items-center gap-3">
            <BrandLogo variant="navbar" />
          </Link>

          <div className="hidden items-center gap-7 lg:flex">
            {LINKS.map(({ to, label, icon: Icon }) => (
              <Link
                key={to}
                to={to}
                className="inline-flex items-center gap-1.5 text-sm text-white/65 transition hover:text-cyan-200"
              >
                <Icon size={15} /> {label}
              </Link>
            ))}
          </div>

          <div className="flex items-center gap-2 sm:gap-3">
            <ThemeToggle />

            <Link
              to={isSignup ? "/login" : "/signup"}
              aria-current={isSignup ? "page" : undefined}
              className="cine-auth-nav-cta inline-flex shrink-0 items-center justify-center whitespace-nowrap rounded-full px-3.5 py-2.5 text-xs font-semibold transition sm:px-5 sm:text-sm"
            >
              {isSignup ? "Sign In" : "Sign Up"}
            </Link>
          </div>
        </nav>
      </header>

      <div className="relative z-10 flex-1">{children}</div>

      <AuthFooter />
    </div>
  );
}
