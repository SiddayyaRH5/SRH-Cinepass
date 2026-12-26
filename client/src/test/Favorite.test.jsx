import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import Favorite from "../pages/Favorite";
import { AuthProvider } from "../context/AuthContext";

vi.mock("../lib/api", async () => {
  const actual = await vi.importActual("../lib/api");

  return {
    ...actual,
    getWatchlist: vi.fn(),
    recordMovieInteraction: vi.fn(),
  };
});

import { getWatchlist, recordMovieInteraction } from "../lib/api";

const MOVIE = {
  id: 2,
  title: "Watchlist Movie",
  posterUrl: "/watchlist.jpg",
  rating: 8.4,
  releaseDate: "2025-06-01",
  genre: "Action, Drama",
  language: "Telugu",
  reason: "In your watchlist",
};

function renderFavorite() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <AuthProvider>
          <Favorite />
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("Watchlist page", () => {
  beforeEach(() => {
    localStorage.clear();
    localStorage.setItem("cinepassToken", "test-token");
    localStorage.setItem(
      "cinepassUser",
      JSON.stringify({
        id: 11,
        name: "Watchlist Viewer",
        email: "watchlist@example.com",
        role: "USER",
      })
    );

    getWatchlist.mockResolvedValue([MOVIE]);
    recordMovieInteraction.mockResolvedValue({
      movieId: 2,
      liked: false,
      disliked: false,
      inWatchlist: false,
      viewCount: 0,
    });
  });

  it("renders the customer's saved movies", async () => {
    renderFavorite();

    expect(
      await screen.findByRole("heading", { name: "Watchlist" })
    ).toBeInTheDocument();

    expect(
      await screen.findByRole("heading", { name: "Watchlist Movie" })
    ).toBeInTheDocument();

    expect(screen.getByText("In your watchlist")).toBeInTheDocument();
    expect(screen.getByText("1 saved.")).toBeInTheDocument();
  });

  it("removes a movie from the watchlist", async () => {
    getWatchlist
      .mockResolvedValueOnce([MOVIE])
      .mockResolvedValue([]);

    const user = userEvent.setup();

    renderFavorite();

    await screen.findByRole("heading", { name: "Watchlist Movie" });

    await user.click(
      screen.getByRole("button", {
        name: "Remove Watchlist Movie from watchlist",
      })
    );

    expect(recordMovieInteraction).toHaveBeenCalledWith({
      movieId: 2,
      type: "WATCHLIST",
      active: false,
    });

    expect(
      await screen.findByText("Your watchlist is empty")
    ).toBeInTheDocument();
  });

  it("shows a helpful empty state", async () => {
    getWatchlist.mockResolvedValue([]);

    renderFavorite();

    expect(
      await screen.findByText("Your watchlist is empty")
    ).toBeInTheDocument();

    expect(
      screen.getByRole("link", { name: "Explore movies" })
    ).toHaveAttribute("href", "/movies");
  });

  it("shows an error alert with retry instead of empty state when loading fails", async () => {
    const user = userEvent.setup();
    getWatchlist
      .mockRejectedValueOnce(new Error("Network offline"))
      .mockResolvedValueOnce([MOVIE]);

    renderFavorite();

    expect(
      await screen.findByText("Unable to load your watchlist")
    ).toBeInTheDocument();
    expect(
      screen.queryByText("Your watchlist is empty")
    ).not.toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Retry" }));

    expect(
      await screen.findByRole("heading", { name: "Watchlist Movie" })
    ).toBeInTheDocument();
  });

  it("rolls back optimistic removal if the backend rejects the request", async () => {
    let rejectMutation;
    recordMovieInteraction.mockImplementationOnce(
      () => new Promise((_resolve, reject) => { rejectMutation = reject; })
    );
    getWatchlist.mockResolvedValue([MOVIE]);

    const user = userEvent.setup();
    renderFavorite();

    await screen.findByRole("heading", { name: "Watchlist Movie" });

    await user.click(
      screen.getByRole("button", {
        name: "Remove Watchlist Movie from watchlist",
      })
    );

    // Removed optimistically before the server responds.
    expect(
      await screen.findByText("Your watchlist is empty")
    ).toBeInTheDocument();

    // Server rejects -> UI restores the saved movie.
    rejectMutation(new Error("Could not update"));

    expect(
      await screen.findByRole("heading", { name: "Watchlist Movie" })
    ).toBeInTheDocument();
  });
});
