import React from "react";
import { ArrowLeft, LogOut, ShieldCheck } from "lucide-react";
import { Link, useNavigate } from "react-router-dom";

import BrandLogo from "../BrandLogo";
import ThemeToggle from "../ThemeToggle";
import { useAuth } from "../../context/AuthContext";

/**
 * Admin header. Deliberately uses the same global theme tokens and theme
 * provider as the customer site; admin pages do not render the public Navbar,
 * so this is the single theme control in the Admin area.
 */
export default function AdminNavBar() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();

  const handleLogout = () => {
    logout();
    navigate("/");
  };

  return (
    <header className="flex h-16 items-center justify-between gap-3 border-b border-[var(--border)] bg-[var(--surface)] px-4 sm:px-8">
      <Link
        to="/admin"
        className="group flex min-w-0 items-center gap-3"
        aria-label="Admin dashboard"
      >
        <BrandLogo variant="admin" />

        <span className="hidden shrink-0 rounded-full bg-[var(--brand-subtle)] px-2.5 py-1 text-[10px] font-semibold uppercase tracking-wider text-[var(--brand-text)] sm:block">
          Admin
        </span>
      </Link>

      <div className="flex shrink-0 items-center gap-2 sm:gap-4">
        <Link
          to="/"
          title="Back to Website"
          aria-label="Back to Website"
          className="inline-flex h-10 items-center gap-2 rounded-full border border-[var(--border)] bg-[var(--surface-soft)] px-3 text-xs font-medium text-[var(--text-secondary)] transition hover:border-[var(--brand)] hover:text-[var(--brand)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--focus-ring)]"
        >
          <ArrowLeft size={16} />
          <span className="hidden lg:inline">Back to Website</span>
        </Link>

        <ThemeToggle />

        <div className="hidden text-right sm:block">
          <p className="max-w-[180px] truncate text-sm font-medium text-[var(--text-primary)]">
            {user?.name || "Administrator"}
          </p>

          <p className="text-[10px] uppercase tracking-wider text-[var(--brand-text)]">
            <ShieldCheck className="mr-1 inline" size={11} />
            {user?.role || "ADMIN"}
          </p>
        </div>

        <button
          type="button"
          onClick={handleLogout}
          title="Log out"
          aria-label="Log out"
          className="grid h-10 w-10 shrink-0 place-items-center rounded-full border border-[var(--border)] text-[var(--text-secondary)] transition hover:border-[var(--error)] hover:bg-[var(--danger-soft)] hover:text-[var(--error)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--focus-ring)]"
        >
          <LogOut size={17} />
        </button>
      </div>
    </header>
  );
}
