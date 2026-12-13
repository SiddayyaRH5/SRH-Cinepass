import React from "react";
import { NavLink, useLocation } from "react-router-dom";
import { Clapperboard, Heart, House, Ticket, UserRound } from "lucide-react";
import { useAuth } from "../context/AuthContext";

const items = [
  { to: "/", label: "Home", icon: House, end: true },
  { to: "/movies", label: "Movies", icon: Clapperboard },
  { to: "/My-Bookings", label: "Bookings", icon: Ticket, authOnly: true },
  { to: "/favorite", label: "Watchlist", icon: Heart, authOnly: true },
];

export default function MobileBottomNav() {
  const { isAuthenticated } = useAuth();
  const location = useLocation();
  const pathname = location.pathname;

  // Hide on immersive booking/ticket/admin/auth flows where fixed CTAs exist.
  const hidden =
    pathname.startsWith("/show/") ||
    pathname.startsWith("/ticket/") ||
    pathname.startsWith("/admin") ||
    pathname.startsWith("/owner") ||
    pathname.startsWith("/staff") ||
    pathname.startsWith("/login") ||
    pathname.startsWith("/signup") ||
    pathname.startsWith("/forgot-password") ||
    pathname.startsWith("/oauth2");

  if (hidden) return null;

  const profileTo = isAuthenticated ? "/profile" : "/login";
  const navItems = [
    ...items.filter((item) => !item.authOnly || isAuthenticated),
    { to: profileTo, label: "Profile", icon: UserRound, authOnly: false },
  ];

  // Derive the column count from the *rendered* items so a logged-out visitor
  // (Home, Movies, Profile) gets three equal columns instead of a reserved
  // fourth slot that leaves dead space on the right.
  const gridTemplateColumns = `repeat(${navItems.length}, minmax(0, 1fr))`;

  return (
    <nav
      aria-label="Mobile primary navigation"
      className="fixed inset-x-0 bottom-0 z-[90] border-t border-[var(--border)] bg-[color-mix(in_srgb,var(--elevated)_92%,transparent)] backdrop-blur-xl md:hidden"
      style={{ paddingBottom: "max(env(safe-area-inset-bottom), 0px)" }}
    >
      <div
        className="grid w-full gap-1 px-2 pb-2 pt-2"
        style={{ gridTemplateColumns }}
        data-testid="mobile-bottom-nav-grid"
        data-nav-count={navItems.length}
      >
        {navItems.map(({ to, label, icon: Icon, end }) => (
          <NavLink
            key={`${to}-${label}`}
            to={to}
            end={end}
            className={({ isActive }) =>
              `flex min-h-[56px] min-w-0 flex-col items-center justify-center gap-1 rounded-xl px-1 text-[10px] font-medium transition-colors duration-200 focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--focus-ring)] ${
                isActive
                  ? "bg-[var(--brand-subtle)] text-[var(--brand-text)]"
                  : "text-[var(--text-muted)] hover:text-[var(--text-primary)]"
              }`
            }
          >
            {({ isActive }) => (
              <>
                <Icon size={20} strokeWidth={isActive ? 2.1 : 1.8} aria-hidden="true" />
                <span className="truncate">{label}</span>
              </>
            )}
          </NavLink>
        ))}
      </div>
    </nav>
  );
}
