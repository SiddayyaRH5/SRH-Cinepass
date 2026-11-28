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
 * Shared two-part authentication shell: one in-flow navigation bar,
 * the cinematic background, centred page content and a compact footer.
 */
export default function AuthLayout({ children, mode = "login" }) {
  const isSignup = mode === "signup";

  return (
    <div className="cine-auth-shell relative flex flex-col overflow-hidden bg-[#030507] text-white">
      <div
        className="absolute inset-0 bg-cover bg-center"
        style={{
          backgroundImage:
            "linear-gradient(90deg, rgba(3,5,7,0.96) 0%, rgba(3,5,7,0.86) 38%, rgba(3,5,7,0.55) 65%, rgba(3,5,7,0.82) 100%), url('/images/cinema-bg.jpg')",
        }}
        aria-hidden="true"
      />
      <div
        className="absolute inset-0 bg-[radial-gradient(circle_at_70%_45%,rgba(34,211,238,0.08),transparent_32%)]"
        aria-hidden="true"
      />

      <header className="relative z-20 px-2 pt-2 sm:px-3">
        <nav
          data-testid="auth-navbar"
          className="mx-auto flex h-16 max-w-[1560px] items-center justify-between gap-2 rounded-2xl border border-white/[.08] bg-[#080b0f]/90 px-3 shadow-2xl backdrop-blur-xl sm:h-[64px] sm:px-7"
        >
          <Link to="/" className="group flex shrink-0 items-center gap-3">
            <BrandLogo variant="navbar" />
          </Link>

          <div className="hidden items-center gap-8 lg:flex">
            {LINKS.map(({ to, label, icon: Icon }) => (
              <Link
                key={to}
                to={to}
                className="inline-flex items-center gap-1.5 text-sm text-white/65 transition hover:text-white"
              >
                <Icon size={15} /> {label}
              </Link>
            ))}
          </div>

          <div className="flex items-center gap-2 sm:gap-3">
            <ThemeToggle />

            {isSignup ? (
              <Link
                to="/login"
                className="rounded-full border border-white/10 bg-white/[.04] px-3 py-2.5 text-xs font-medium text-white transition hover:bg-white/[.08] sm:px-4 sm:text-sm"
              >
                Sign in
              </Link>
            ) : (
              <Link
                to="/login"
                className="hidden rounded-full border border-white/10 bg-white/[.04] px-3 py-2.5 text-xs font-medium text-white transition hover:bg-white/[.08] sm:block sm:px-4 sm:text-sm"
              >
                Login
              </Link>
            )}
            <Link
              to="/signup"
              className="shrink-0 rounded-full bg-cyan-400 px-3 py-2.5 text-xs font-semibold text-[#031015] transition hover:bg-cyan-300 sm:px-5 sm:text-sm"
              aria-current={isSignup ? "page" : undefined}
            >
              {isSignup ? "Sign Up" : "Create account"}
            </Link>
          </div>
        </nav>
      </header>

      <div className="relative z-10 flex-1">{children}</div>

      <AuthFooter />
    </div>
  );
}
