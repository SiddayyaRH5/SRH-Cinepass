import React from "react";
import { describe, expect, it, beforeEach } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";

import { ThemeProvider, useTheme } from "../context/ThemeContext";
import { STORAGE_KEY } from "../lib/themeConstants";
import ThemeToggle from "../components/ThemeToggle";
import AuthLayout from "../components/AuthLayout";

function Probe() {
  const { theme } = useTheme();
  return <span data-testid="theme-value">{theme}</span>;
}

function renderWithTheme(children) {
  return render(
    <MemoryRouter>
      <ThemeProvider>{children}</ThemeProvider>
    </MemoryRouter>
  );
}

describe("theme system", () => {
  beforeEach(() => {
    localStorage.clear();
    document.documentElement.setAttribute("data-theme", "dark");
  });

  it("defaults to dark and applies the root attribute", () => {
    renderWithTheme(<Probe />);
    expect(screen.getByTestId("theme-value").textContent).toBe("dark");
    expect(document.documentElement.getAttribute("data-theme")).toBe("dark");
    expect(localStorage.getItem(STORAGE_KEY)).toBe("dark");
  });

  it("toggles, persists and updates the root attribute", async () => {
    renderWithTheme(<><Probe /><ThemeToggle /></>);

    await userEvent.click(screen.getByRole("button", { name: "Switch to light theme" }));

    expect(screen.getByTestId("theme-value").textContent).toBe("light");
    expect(document.documentElement.getAttribute("data-theme")).toBe("light");
    expect(localStorage.getItem(STORAGE_KEY)).toBe("light");
  });

  it("restores a stored light preference", () => {
    localStorage.setItem(STORAGE_KEY, "light");
    document.documentElement.setAttribute("data-theme", "light");
    renderWithTheme(<Probe />);
    expect(screen.getByTestId("theme-value").textContent).toBe("light");
  });

  it("provides a theme toggle on authentication pages", () => {
    renderWithTheme(<AuthLayout mode="login"><div>form</div></AuthLayout>);
    expect(screen.getByTestId("auth-navbar")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /theme/i })).toBeInTheDocument();
  });
});
