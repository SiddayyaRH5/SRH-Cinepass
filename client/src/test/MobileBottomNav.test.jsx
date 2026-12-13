import React from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";

import MobileBottomNav from "../components/MobileBottomNav";

const authState = vi.hoisted(() => ({ isAuthenticated: false }));

vi.mock("../context/AuthContext", () => ({
  useAuth: () => authState,
}));

function renderNav(path = "/") {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <MobileBottomNav />
    </MemoryRouter>
  );
}

describe("mobile bottom navigation", () => {
  beforeEach(() => {
    authState.isAuthenticated = false;
  });

  it("renders exactly Home, Movies and Profile in three equal columns when logged out", () => {
    renderNav("/");

    const nav = screen.getByRole("navigation", { name: /mobile primary navigation/i });
    const links = within(nav).getAllByRole("link");
    expect(links.map((link) => link.textContent.trim())).toEqual(["Home", "Movies", "Profile"]);
    expect(within(nav).queryByRole("link", { name: "Bookings" })).not.toBeInTheDocument();
    expect(within(nav).queryByRole("link", { name: "Watchlist" })).not.toBeInTheDocument();

    const grid = screen.getByTestId("mobile-bottom-nav-grid");
    expect(grid.style.gridTemplateColumns).toBe("repeat(3, minmax(0, 1fr))");
    expect(grid).toHaveAttribute("data-nav-count", "3");
    // No reserved fourth column: the layout is a true three-track grid.
    expect(grid.className).not.toContain("grid-cols-4");
    expect(grid.className).not.toContain("grid-cols-5");
    expect(grid.className).toContain("w-full");
  });

  it("renders all five customer destinations in five equal columns when signed in", () => {
    authState.isAuthenticated = true;
    renderNav("/");

    const nav = screen.getByRole("navigation", { name: /mobile primary navigation/i });
    const links = within(nav).getAllByRole("link");
    expect(links.map((link) => link.textContent.trim())).toEqual([
      "Home",
      "Movies",
      "Bookings",
      "Watchlist",
      "Profile",
    ]);

    const grid = screen.getByTestId("mobile-bottom-nav-grid");
    expect(grid.style.gridTemplateColumns).toBe("repeat(5, minmax(0, 1fr))");
    expect(grid).toHaveAttribute("data-nav-count", "5");
    expect(within(nav).getByRole("link", { name: "Bookings" })).toHaveAttribute(
      "href",
      "/My-Bookings"
    );
    expect(within(nav).getByRole("link", { name: "Profile" })).toHaveAttribute("href", "/profile");
  });

  it("sends logged-out visitors to login from the Profile tab", () => {
    renderNav("/movies");

    const nav = screen.getByRole("navigation", { name: /mobile primary navigation/i });
    expect(within(nav).getByRole("link", { name: "Profile" })).toHaveAttribute("href", "/login");
  });

  it("highlights the active route and keeps accessible focus styling", () => {
    renderNav("/");

    const nav = screen.getByRole("navigation", { name: /mobile primary navigation/i });
    const home = within(nav).getByRole("link", { name: "Home" });
    const movies = within(nav).getByRole("link", { name: "Movies" });

    expect(home).toHaveClass("bg-[var(--brand-subtle)]");
    expect(movies).not.toHaveClass("bg-[var(--brand-subtle)]");
    expect(home.className).toContain("focus-visible:outline");
    expect(home).toHaveClass("min-h-[56px]");
  });

  it("stays hidden on immersive ticket, show, admin and auth routes", () => {
    ["/ticket/42", "/show/9", "/admin", "/login"].forEach((path) => {
      const { unmount } = renderNav(path);
      expect(
        screen.queryByRole("navigation", { name: /mobile primary navigation/i })
      ).not.toBeInTheDocument();
      unmount();
    });
  });
});
