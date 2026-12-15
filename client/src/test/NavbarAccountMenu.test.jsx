import React from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import Navbar from "../components/Navbar";
import { AuthProvider } from "../context/AuthContext";
import { ThemeProvider } from "../context/ThemeContext";
import { LocationProvider } from "../lib/LocationContext";

vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal();
  return {
    ...actual,
    getLocations: vi.fn().mockResolvedValue([]),
    getMovies: vi.fn().mockResolvedValue([]),
  };
});

function renderNavbar(role = "USER") {
  localStorage.setItem("cinepassToken", "test-token");
  localStorage.setItem(
    "cinepassUser",
    JSON.stringify({ id: 7, name: "Menu Tester", email: "menu@example.com", role })
  );

  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <ThemeProvider>
          <LocationProvider>
            <MemoryRouter initialEntries={["/"]}>
              <Routes>
                <Route path="/" element={<Navbar />} />
                <Route path="/ai-recommender" element={<div>AI recommender route opened</div>} />
                <Route path="/profile" element={<div>Profile route opened</div>} />
                <Route path="/My-Bookings" element={<div>Bookings route opened</div>} />
                <Route path="/my-reviews" element={<div>Reviews route opened</div>} />
              </Routes>
            </MemoryRouter>
          </LocationProvider>
        </ThemeProvider>
      </AuthProvider>
    </QueryClientProvider>
  );
}

describe("account menu navigation", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("shows AI Picks in the signed-in main navigation", async () => {
    const user = userEvent.setup();
    renderNavbar("USER");

    const aiPicksLink = screen.getByRole("link", { name: "AI Picks" });
    expect(aiPicksLink).toHaveAttribute("href", "/ai-recommender");
    await user.click(aiPicksLink);
    expect(await screen.findByText("AI recommender route opened")).toBeInTheDocument();
  });

  it("opens My Profile from the account menu for a regular user", async () => {
    const user = userEvent.setup();
    renderNavbar("USER");

    await user.click(screen.getByRole("button", { name: /account menu/i }));

    const menu = screen.getByRole("menu");
    expect(menu).toHaveTextContent("My Bookings");
    expect(menu).toHaveTextContent("My Reviews");
    expect(menu).toHaveTextContent("My Profile");
    expect(menu).toHaveTextContent("Logout");
    // Role-restricted entries stay hidden for a regular user.
    expect(menu).not.toHaveTextContent("Admin Dashboard");

    await user.click(screen.getByRole("menuitem", { name: /my profile/i }));

    await waitFor(() =>
      expect(screen.getByText("Profile route opened")).toBeInTheDocument()
    );
  });

  it("provides AI Movie Picks from the account menu as a reliable fallback", async () => {
    const user = userEvent.setup();
    renderNavbar("USER");

    expect(screen.getByRole("link", { name: "Home" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Movies" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "AI Picks" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Watchlist" })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Rewards" })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Support" })).not.toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: /account menu/i }));
    expect(screen.getByRole("menuitem", { name: /My Bookings/i })).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: /Watchlist/i })).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: /Rewards/i })).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: /Support/i })).toBeInTheDocument();
    await user.click(screen.getByRole("menuitem", { name: /AI Movie Picks/i }));

    expect(await screen.findByText("AI recommender route opened")).toBeInTheDocument();
  });

  it("keeps the admin and scanner entries while adding My Profile for an admin", async () => {
    const user = userEvent.setup();
    renderNavbar("ADMIN");

    await user.click(screen.getByRole("button", { name: /account menu/i }));

    const menu = screen.getByRole("menu");
    expect(menu).toHaveTextContent("My Profile");
    expect(menu).toHaveTextContent("Admin Dashboard");
    expect(menu).toHaveTextContent("Ticket Scanner");
    expect(menu).toHaveTextContent("Logout");
  });
});
