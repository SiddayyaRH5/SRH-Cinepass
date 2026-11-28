import React from "react";

import { Moon, Sun } from "lucide-react";

import { useTheme } from "../context/ThemeContext";

/**
 * Single shared light/dark control. Used in the main Navbar and on
 * authentication pages, which do not render the global Navbar.
 */
export default function ThemeToggle({ className = "" }) {
  const { theme, isDark, toggleTheme } = useTheme();

  return (
    <button
      type="button"
      onClick={toggleTheme}
      aria-label={isDark ? "Switch to light theme" : "Switch to dark theme"}
      aria-pressed={isDark}
      title={isDark ? "Switch to light theme" : "Switch to dark theme"}
      className={`group inline-flex h-10 min-w-10 items-center justify-center gap-2 rounded-full border border-[var(--border)] bg-[var(--surface-soft)] px-3 text-[var(--text-secondary)] transition hover:border-[var(--brand)] hover:text-[var(--brand)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--focus-ring)] ${className}`}
    >
      {isDark ? <Sun size={16} /> : <Moon size={16} />}
      <span className="hidden text-[11px] font-medium sm:inline">
        {theme === "dark" ? "Light" : "Dark"}
      </span>
    </button>
  );
}
