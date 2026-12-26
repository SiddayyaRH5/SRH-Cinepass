import React from "react";
import { describe, expect, it, vi, beforeEach, afterEach } from "vitest";
import { render, screen, waitFor, within } from "@testing-library/react";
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

describe("Home Now Showing reliability and IST calendar handling", () => {
  beforeEach(() => {
    localStorage.clear();
    getRecommendationHome.mockResolvedValue({
      personalized: false,
      hasHistory: false,
      sections: [],
    });
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it("shows an error alert with retry instead of an empty state when getShows fails", async () => {
    const user = userEvent.setup();

    const released = {
      id: 10,
      title: "Released Hit",
      posterUrl: "/released.jpg",
      releaseDate: "2026-01-01",
      genre: "Action",
    };
    const upcoming = {
      id: 11,
      title: "Future Release",
      posterUrl: "/future.jpg",
      releaseDate: "2099-05-01",
      genre: "Drama",
    };

    getMovies.mockResolvedValue([released, upcoming]);
    getShows
      .mockRejectedValueOnce(new Error("Service unavailable"))
      .mockResolvedValueOnce([
        { movie: { id: 10 }, status: "SCHEDULED", showDate: "2099-01-01" },
      ]);

    renderHome();

    expect(
      await screen.findByText("Unable to load live showtimes right now.")
    ).toBeInTheDocument();
    expect(
      screen.queryByText("No movies are available right now.")
    ).not.toBeInTheDocument();
    // Coming Soon still renders from the successful movies response.
    expect(
      screen.getByRole("heading", { name: "Coming Soon" })
    ).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Retry" }));

    await waitFor(() => {
      expect(getShows).toHaveBeenCalledTimes(2);
    });
    const nowShowingSection = screen
      .getByRole("heading", { name: "Now Showing" })
      .closest("section");
    expect(
      await within(nowShowingSection).findByText("Released Hit")
    ).toBeInTheDocument();
  });

  it("shows the empty state when both APIs succeed with no eligible shows", async () => {
    getMovies.mockResolvedValue([
      {
        id: 20,
        title: "Upcoming Only",
        posterUrl: "/upcoming.jpg",
        releaseDate: "2099-06-01",
        genre: "Drama",
      },
    ]);
    getShows.mockResolvedValue([]);

    renderHome();

    expect(
      await screen.findByText("No movies are available right now.")
    ).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("classifies movies releasing today in IST (00:00–05:29 IST) as Now Showing and excludes archived/expired/cancelled entries", async () => {
    // 2026-12-25T20:00:00Z === 2026-12-26 01:30:00 IST
    vi.useFakeTimers({ toFake: ["Date"] });
    vi.setSystemTime(new Date("2026-12-25T20:00:00Z"));

    getMovies.mockResolvedValue([
      {
        id: 30,
        title: "IST Today Release",
        posterUrl: "/ist.jpg",
        releaseDate: "2026-12-26T00:00:00",
        status: "ACTIVE",
        genre: "Thriller",
      },
      {
        id: 31,
        title: "Archived Release",
        posterUrl: "/archived.jpg",
        releaseDate: "2026-12-20",
        status: "ARCHIVED",
        genre: "Drama",
      },
      {
        id: 32,
        title: "Cancelled Only",
        posterUrl: "/cancelled.jpg",
        releaseDate: "2026-12-20",
        status: "ACTIVE",
        genre: "Action",
      },
    ]);
    getShows.mockResolvedValue([
      { movie: { id: 30 }, status: "SCHEDULED", showDate: "2026-12-26T10:00:00" },
      { movie: { id: 31 }, status: "SCHEDULED", showDate: "2026-12-26" },
      { movie: { id: 32 }, status: "cancelled", showDate: "2026-12-26" },
    ]);

    renderHome();

    const nowShowingHeading = await screen.findByRole("heading", {
      name: "Now Showing",
    });
    const nowShowingSection = nowShowingHeading.closest("section");

    expect(
      await within(nowShowingSection).findByText("IST Today Release")
    ).toBeInTheDocument();
    expect(
      screen.queryByRole("heading", { name: "Coming Soon" })
    ).not.toBeInTheDocument();
    expect(
      within(nowShowingSection).queryByText("Archived Release")
    ).not.toBeInTheDocument();
    expect(
      within(nowShowingSection).queryByText("Cancelled Only")
    ).not.toBeInTheDocument();
  });

  it("filters Now Showing by selected city and offers a Show all cities fallback", async () => {
    const user = userEvent.setup();
    localStorage.setItem(
      "cinepassLocation",
      JSON.stringify({ id: 2, city: "Mumbai" })
    );

    getMovies.mockResolvedValue([
      {
        id: 40,
        title: "Hyderabad Only Hit",
        posterUrl: "/hyd.jpg",
        releaseDate: "2026-01-01",
        status: "ACTIVE",
        genre: "Action",
      },
    ]);
    getShows.mockResolvedValue([
      {
        id: 401,
        movie: { id: 40 },
        status: "SCHEDULED",
        showDate: "2099-01-01",
        showTime: "18:30:00",
        theatre: { name: "AMB", location: { id: 1, city: "Hyderabad" } },
      },
    ]);

    renderHome();

    expect(
      await screen.findByText("No shows are scheduled in Mumbai right now.")
    ).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Show all cities" }));

    const nowShowingSection = screen
      .getByRole("heading", { name: "Now Showing" })
      .closest("section");
    expect(
      await within(nowShowingSection).findByText("Hyderabad Only Hit")
    ).toBeInTheDocument();
    expect(
      screen.getByRole("button", { name: "Filter to Mumbai" })
    ).toBeInTheDocument();
  });

  it("renders up to three deduplicated quick showtime links on Now Showing movie cards", async () => {
    getMovies.mockResolvedValue([
      {
        id: 50,
        title: "Quick Book Feature",
        posterUrl: "/quick.jpg",
        releaseDate: "2026-01-01",
        status: "ACTIVE",
        genre: "Drama",
      },
    ]);
    getShows.mockResolvedValue([
      {
        id: 501,
        movie: { id: 50 },
        status: "SCHEDULED",
        showDate: "2099-01-01",
        showTime: "10:00:00",
        theatre: { name: "PVR", location: { id: 1, city: "Hyderabad" } },
      },
      {
        id: 502,
        movie: { id: 50 },
        status: "SCHEDULED",
        showDate: "2099-01-01",
        showTime: "10:00:00",
        theatre: { name: "INOX", location: { id: 1, city: "Hyderabad" } },
      },
      {
        id: 503,
        movie: { id: 50 },
        status: "SCHEDULED",
        showDate: "2099-01-01",
        showTime: "14:15:00",
        theatre: { name: "PVR", location: { id: 1, city: "Hyderabad" } },
      },
      {
        id: 504,
        movie: { id: 50 },
        status: "SCHEDULED",
        showDate: "2099-01-01",
        showTime: "18:30:00",
        theatre: { name: "PVR", location: { id: 1, city: "Hyderabad" } },
      },
      {
        id: 505,
        movie: { id: 50 },
        status: "SCHEDULED",
        showDate: "2099-01-01",
        showTime: "21:45:00",
        theatre: { name: "PVR", location: { id: 1, city: "Hyderabad" } },
      },
    ]);

    renderHome();

    const quickGroup = await screen.findByLabelText(
      "Quick showtimes for Quick Book Feature"
    );
    const links = within(quickGroup).getAllByRole("link");
    expect(links).toHaveLength(3);
    expect(links[0]).toHaveAttribute("href", "/show/501");
    expect(links[0]).toHaveTextContent("10:00 AM");
    expect(links[1]).toHaveAttribute("href", "/show/503");
    expect(links[1]).toHaveTextContent("2:15 PM");
    expect(links[2]).toHaveAttribute("href", "/show/504");
    expect(links[2]).toHaveTextContent("6:30 PM");
  });
});


