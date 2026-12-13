import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import Home from "../pages/Home";
import { AuthProvider } from "../context/AuthContext";
import { LocationProvider } from "../lib/LocationContext";

vi.mock("../lib/api", async () => {
  const actual = await vi.importActual("../lib/api");

  return {
    ...actual,
    getMovies: vi.fn(),
    getShows: vi.fn(),
    getRecommendationHome: vi.fn(),
    updateRecommendationPreferences: vi.fn(),
  };
});

import {
  getMovies,
  getShows,
  getRecommendationHome,
  updateRecommendationPreferences,
} from "../lib/api";

const CATALOGUE_MOVIE = {
  id: 1,
  title: "Interstellar",
  posterUrl: "/interstellar.jpg",
  backdropUrl: "/interstellar-backdrop.jpg",
  rating: 8.7,
  description: "A team travels through a wormhole.",
  duration: 169,
  language: "English",
  genre: "Sci-Fi, Drama",
};

const RECOMMENDED_MOVIE = {
  id: 2,
  title: "Action Pick",
  posterUrl: "/action.jpg",
  rating: 8.1,
  releaseDate: "2025-10-01",
  genre: "Action",
  language: "Telugu",
  reason: "Matches your favourite genre: Action",
  reasonType: "GENRE",
};

const TRENDING_MOVIE = {
  id: 3,
  title: "Trending Pick",
  posterUrl: "/trending.jpg",
  rating: 7.9,
  releaseDate: "2025-09-01",
  genre: "Drama",
  language: "Hindi",
  reason: "Trending across SRH CinePass this week",
  reasonType: "TRENDING",
};

function recommendationPayload() {
  return {
    personalized: true,
    hasHistory: true,
    hasPreferences: false,
    preferences: {
      genres: [],
      languages: [],
      options: {
        genres: [
          { name: "Action", count: 2 },
          { name: "Comedy", count: 1 },
        ],
        languages: ["Telugu", "Hindi"],
      },
    },
    sections: [
      {
        key: "for-you",
        title: "Recommended For You",
        subtitle: "Built from your views, likes, watchlist and bookings.",
        items: [RECOMMENDED_MOVIE],
      },
      {
        key: "because-you-watched",
        title: "Because You Watched",
        subtitle: "Watch a movie to unlock this row.",
        items: [],
      },
      {
        key: "trending",
        title: "Trending For You",
        subtitle: "What SRH CinePass viewers are engaging with right now.",
        items: [TRENDING_MOVIE],
      },
    ],
  };
}

function renderHome() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <AuthProvider>
          <LocationProvider>
            <Home />
          </LocationProvider>
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("Home recommendations", () => {
  beforeEach(() => {
    localStorage.clear();
    localStorage.setItem("cinepassToken", "test-token");
    localStorage.setItem(
      "cinepassUser",
      JSON.stringify({
        id: 5,
        name: "Home Viewer",
        email: "home@example.com",
        role: "USER",
      })
    );

    getMovies.mockResolvedValue([CATALOGUE_MOVIE]);
    getShows.mockResolvedValue([]);
    getRecommendationHome.mockResolvedValue(recommendationPayload());
    updateRecommendationPreferences.mockResolvedValue({
      genres: ["Action"],
      languages: [],
      options: recommendationPayload().preferences.options,
    });
  });

  it("shows populated rows and hides empty recommendation rows", async () => {
    renderHome();

    expect(
      await screen.findByRole("heading", { name: "Recommended For You" })
    ).toBeInTheDocument();

    expect(
      screen.getByText("Matches your favourite genre: Action")
    ).toBeInTheDocument();

    expect(
      screen.getByRole("heading", { name: "Trending For You" })
    ).toBeInTheDocument();

    expect(
      screen.queryByRole("heading", { name: "Because You Watched" })
    ).not.toBeInTheDocument();

    expect(screen.getByText("Your movie taste")).toBeInTheDocument();
  });

  it("saves explicit genre preferences", async () => {
    const user = userEvent.setup();

    renderHome();

    await screen.findByText("Your movie taste");

    await user.click(
      screen.getByRole("button", { name: /Action/ })
    );

    await user.click(
      screen.getByRole("button", { name: "Save preferences" })
    );

    await waitFor(() => {
      expect(updateRecommendationPreferences).toHaveBeenCalledWith({
        genres: ["Action"],
        languages: [],
      });
    });
  });

  it("shows public recommendation rows without asking anonymous visitors to sign in", async () => {
    localStorage.clear();

    getRecommendationHome.mockResolvedValue({
      ...recommendationPayload(),
      personalized: false,
      hasHistory: false,
      sections: [
        {
          key: "for-you",
          title: "Recommended For You",
          subtitle: "A strong starting point while we learn your taste.",
          items: [],
        },
        {
          key: "trending",
          title: "Trending For You",
          subtitle: "What SRH CinePass viewers are engaging with right now.",
          items: [TRENDING_MOVIE],
        },
      ],
    });

    renderHome();

    expect(
      await screen.findByRole("heading", { name: "Trending For You" })
    ).toBeInTheDocument();

    expect(screen.queryByText("Your movie taste")).not.toBeInTheDocument();
    expect(
      screen.queryByRole("heading", { name: "Recommended For You" })
    ).not.toBeInTheDocument();
  });

  it("displays full language names for ISO codes in the preference picker", async () => {
    const codes = ["te", "hi", "ta", "ml", "kn", "bn", "en", "pa", "gu", "zh"];
    const names = [
      "Telugu",
      "Hindi",
      "Tamil",
      "Malayalam",
      "Kannada",
      "Bengali",
      "English",
      "Punjabi",
      "Gujarati",
      "Chinese",
    ];

    getRecommendationHome.mockResolvedValue({
      ...recommendationPayload(),
      preferences: {
        genres: [],
        languages: [],
        options: {
          genres: [],
          languages: codes,
        },
      },
    });

    renderHome();

    await screen.findByText("Your movie taste");

    for (const name of names) {
      expect(screen.getByText(name)).toBeInTheDocument();
    }

    for (const code of codes) {
      expect(screen.queryByText(code)).not.toBeInTheDocument();
    }
  });

  it("loads previously saved language preferences and shows full names", async () => {
    const user = userEvent.setup();

    getRecommendationHome.mockResolvedValue({
      ...recommendationPayload(),
      hasPreferences: true,
      preferences: {
        genres: [],
        languages: ["te"],
        options: {
          genres: [],
          languages: ["te", "hi"],
        },
      },
    });

    renderHome();

    const editButton = await screen.findByRole("button", { name: /Edit/i });
    await user.click(editButton);

    expect(await screen.findByText("Telugu")).toBeInTheDocument();
  });

  it("sends language codes, not display names, when saving preferences", async () => {
    const user = userEvent.setup();

    getRecommendationHome.mockResolvedValue({
      ...recommendationPayload(),
      preferences: {
        genres: [],
        languages: [],
        options: {
          genres: [],
          languages: ["te", "hi"],
        },
      },
    });

    updateRecommendationPreferences.mockResolvedValue({
      genres: [],
      languages: ["te"],
      options: {
        genres: [],
        languages: ["te", "hi"],
      },
    });

    renderHome();

    await screen.findByText("Your movie taste");

    await user.click(screen.getByRole("button", { name: /Telugu/i }));
    await user.click(screen.getByRole("button", { name: "Save preferences" }));

    await waitFor(() => {
      expect(updateRecommendationPreferences).toHaveBeenCalledWith({
        genres: [],
        languages: ["te"],
      });
    });
  });

  it("features up to five real movies ranked by bookable shows then rating", async () => {
    localStorage.clear();
    getRecommendationHome.mockResolvedValue({ ...recommendationPayload(), personalized: false, hasHistory: false, sections: [] });

    const movies = [
      { id: 1, title: "Bookable Low Rated", posterUrl: "/1.jpg", rating: 6.0, releaseDate: "2026-01-01", genre: "Action" },
      { id: 2, title: "Bookable High Rated", posterUrl: "/2.jpg", rating: 9.1, releaseDate: "2026-01-01", genre: "Drama" },
      { id: 3, title: "No Shows High Rated", posterUrl: "/3.jpg", rating: 9.5, releaseDate: "2026-01-01", genre: "Thriller" },
      { id: 4, title: "Bookable Mid Rated", posterUrl: "/4.jpg", rating: 7.5, releaseDate: "2026-01-01", genre: "Comedy" },
      { id: 5, title: "Bookable Second", posterUrl: "/5.jpg", rating: 8.2, releaseDate: "2026-01-01", genre: "Romance" },
      { id: 6, title: "Extra Sixth", posterUrl: "/6.jpg", rating: 9.9, releaseDate: "2026-01-01", genre: "Sci-Fi" },
    ];

    getMovies.mockResolvedValue(movies);
    getShows.mockResolvedValue([
      { movie: { id: 1 }, status: "ACTIVE", showDate: "2099-01-01" },
      { movie: { id: 2 }, status: "ACTIVE", showDate: "2099-01-01" },
      { movie: { id: 2 }, status: "ACTIVE", showDate: "2099-01-02" },
      { movie: { id: 4 }, status: "ACTIVE", showDate: "2099-01-01" },
      { movie: { id: 5 }, status: "ACTIVE", showDate: "2099-01-01" },
      { movie: { id: 6 }, status: "EXPIRED", showDate: "2000-01-01" },
    ]);

    renderHome();

    const carousel = await screen.findByRole("group", { name: "Featured movies" });
    expect(carousel).toBeInTheDocument();

    // 5 dots => 5 featured movies selected.
    const tabs = Array.from(carousel.querySelectorAll('[role="tab"]'));
    expect(tabs).toHaveLength(5);

    // Top ranked by bookable+show-count+rating should be Bookable High Rated (center card default).
    expect(screen.getAllByText("Bookable High Rated").length).toBeGreaterThan(0);

    // All four real bookable titles must be present; remaining slot is filled by best real fallback.
    expect(screen.getByRole("tab", { name: /Bookable High Rated/ })).toBeInTheDocument();
    expect(screen.getByRole("tab", { name: /Bookable Second/ })).toBeInTheDocument();
    expect(screen.getByRole("tab", { name: /Bookable Mid Rated/ })).toBeInTheDocument();
    expect(screen.getByRole("tab", { name: /Bookable Low Rated/ })).toBeInTheDocument();
    // No duplicate tabs.
    const labels = tabs.map((t) => t.getAttribute("aria-label"));
    expect(new Set(labels).size).toBe(labels.length);
  });
});
