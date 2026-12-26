import React from "react";
import { describe, expect, it, vi, beforeEach, afterEach } from "vitest";
import { render, screen, waitFor, cleanup } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import MovieDetails from "../pages/MovieDetails";

vi.mock("../components/CinePassVibe", () => ({
  default: ({ movieId }) => React.createElement("div", { "data-testid": "cinepass-vibe" }, `CinePass Vibe ${movieId}`),
}));
import { computeSevenDayDates } from "../lib/istCalendar";
import { LocationProvider } from "../lib/LocationContext";
import { AuthProvider } from "../context/AuthContext";

vi.mock("../lib/api", async () => {
  const actual = await vi.importActual("../lib/api");

  return {
    ...actual,
    getMovie: vi.fn(),
    getMovies: vi.fn(),
    getMovieCities: vi.fn(),
    getMovieTheatres: vi.fn(),
    getMovieShowDates: vi.fn(),
    getMovieShowTimes: vi.fn(),
    getSimilarRecommendations: vi.fn(),
    getMovieInteractionState: vi.fn(),
    recordMovieInteraction: vi.fn(),
  };
});

import {
  getMovie,
  getMovies,
  getMovieCities,
  getMovieShowDates,
  getMovieShowTimes,
  getMovieTheatres,
  getSimilarRecommendations,
  getMovieInteractionState,
  recordMovieInteraction,
} from "../lib/api";

const MOVIE = {
  id: 1,
  title: "Interstellar",
  rating: 8.7,
  description: "A team travels through a wormhole.",
  duration: 169,
  language: "English",
};

let activeClient;

function renderMovie() {
  activeClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, refetchOnWindowFocus: false },
      mutations: { retry: false },
    },
  });
  return render(
    <QueryClientProvider client={activeClient}>
      <MemoryRouter initialEntries={["/movies/1"]}>
        <AuthProvider>
          <LocationProvider>
            <Routes>
              <Route path="/movies/:id" element={<MovieDetails />} />
              <Route path="/show/:id" element={<div>Seat layout route</div>} />
            </Routes>
          </LocationProvider>
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("Movie details booking flow", () => {
  afterEach(() => {
    activeClient?.clear();
    activeClient = undefined;
    cleanup();
  });

  beforeEach(() => {
    vi.resetAllMocks();
    localStorage.clear();

    getMovie.mockResolvedValue(MOVIE);
    getMovies.mockResolvedValue([]);
    getMovieCities.mockResolvedValue([
      { id: 10, city: "Hyderabad", state: "Telangana", country: "India" },
    ]);
    getMovieTheatres.mockResolvedValue([
      { id: 20, name: "PVR Nexus", city: "Hyderabad", totalSeats: 120 },
    ]);
    getMovieShowDates.mockResolvedValue([{ date: "2026-11-20" }]);
    getMovieShowTimes.mockResolvedValue([
      {
        id: 99,
        showDate: "2026-11-20",
        showTime: "19:30:00",
        ticketPrice: 250,
        totalSeats: 120,
        availableSeats: 42,
      },
    ]);
    getSimilarRecommendations.mockResolvedValue([]);
    getMovieInteractionState.mockResolvedValue({
      movieId: 1,
      liked: false,
      disliked: false,
      inWatchlist: false,
      viewCount: 0,
    });
    recordMovieInteraction.mockResolvedValue({
      movieId: 1,
      liked: true,
      disliked: false,
      inWatchlist: false,
      viewCount: 1,
    });
  });

  it("shows CinePass Vibe and keeps the legacy numerical review interface disabled", async () => {
    renderMovie();

    expect(await screen.findByTestId("cinepass-vibe")).toHaveTextContent("CinePass Vibe 1");
    expect(screen.getByRole("button", { name: "CinePass Vibe" })).toBeInTheDocument();
    expect(screen.queryByText("What audiences think")).not.toBeInTheDocument();
    expect(screen.queryByText("Overall audience")).not.toBeInTheDocument();
  });

  it("walks city -> theatre -> date -> showtime and opens the seat map", async () => {
    const user = userEvent.setup();

    renderMovie();

    expect(
      await screen.findByRole("button", { name: "Hyderabad" })
    ).toBeInTheDocument();

    expect(await screen.findByText("PVR Nexus")).toBeInTheDocument();

    const [firstDay] = computeSevenDayDates();

    // Seven-day calendar displays day number and month derived from IST clock.
    expect(
      await screen.findByText(new RegExp(firstDay.dayNumber))
    ).toBeInTheDocument();

    // Click the first date to fetch showtimes.
    // Select the date button from the seven-day date selector region.
    const dateSelector = await screen.findByRole("region", {
      name: /Seven day date selector/,
    });
    const dateButtons = dateSelector.querySelectorAll("button");
    const firstDateButton = Array.from(dateButtons).find(
      (btn) => (btn.textContent || "").includes(firstDay.dayNumber)
    );
    await user.click(firstDateButton);

    const showtime = await screen.findByRole("button", {
      name: /7:30 PM/,
    });

    expect(showtime).toHaveTextContent("42 left");
    expect(showtime).toHaveTextContent("₹250");

    await user.click(showtime);

    expect(await screen.findByText("Seat layout route")).toBeInTheDocument();
  });

  it("shows an empty state when the movie has no bookable shows", async () => {
    getMovieCities.mockResolvedValue([]);

    renderMovie();

    expect(
      await screen.findByText(/No shows are scheduled for this movie yet/i)
    ).toBeInTheDocument();
  });

  it("shows an error state with a retry action when cities fail to load", async () => {
    getMovieCities.mockRejectedValue(new Error("Unable to reach the server"));

    renderMovie();

    expect(
      await screen.findByText("Unable to reach the server")
    ).toBeInTheDocument();

    expect(
      screen.getByRole("button", { name: /retry/i })
    ).toBeInTheDocument();
  });

  it("renders an embedded YouTube trailer player", async () => {
    getMovie.mockResolvedValue({
      ...MOVIE,
      trailerKey: "abc123",
    });

    renderMovie();

    const playButton = await screen.findByRole("button", {
      name: /play interstellar trailer/i,
    });

    expect(playButton).toBeInTheDocument();

    // Thumbnail image is shown before playback
    expect(
      screen.getByAltText(/interstellar trailer thumbnail/i)
    ).toBeInTheDocument();

    // Clicking play switches to the embedded iframe
    const user = userEvent.setup();
    await user.click(playButton);

    const iframe = await screen.findByTitle(/interstellar trailer/i);
    expect(iframe).toBeInTheDocument();
    expect(iframe.getAttribute("src")).toContain(
      "youtube-nocookie.com/embed/abc123"
    );
  });

  it("shows a YouTube fallback link for the trailer", async () => {
    getMovie.mockResolvedValue({
      ...MOVIE,
      trailerKey: "abc123",
    });

    renderMovie();

    expect(
      await screen.findByRole("link", { name: /open on youtube/i })
    ).toHaveAttribute("href", "https://www.youtube.com/watch?v=abc123");
  });

  it("does not render a trailer section when no trailer exists", async () => {
    getMovie.mockResolvedValue({
      ...MOVIE,
      trailerKey: null,
    });

    renderMovie();

    await screen.findByRole("heading", { name: "Interstellar" });

    expect(
      screen.queryByRole("button", { name: /play.*trailer/i })
    ).not.toBeInTheDocument();

    expect(
      screen.queryByText(/watch trailer/i)
    ).not.toBeInTheDocument();
  });

  it("renders cast cards with actor names and characters", async () => {
    getMovie.mockResolvedValue({
      ...MOVIE,
      castJson: JSON.stringify([
        { name: "Actor One", character: "Hero", profilePath: "/p1.jpg" },
        { name: "Actor Two", character: "Villain", profilePath: "" },
      ]),
    });

    renderMovie();

    expect(await screen.findByText("Actor One")).toBeInTheDocument();
    expect(screen.getByText("Hero")).toBeInTheDocument();
    expect(screen.getByText("Actor Two")).toBeInTheDocument();
    expect(screen.getByText("Villain")).toBeInTheDocument();
    expect(screen.getByAltText("Actor One")).toBeInTheDocument();
  });

  it("shows a no-photo placeholder for cast without profile images", async () => {
    getMovie.mockResolvedValue({
      ...MOVIE,
      castJson: JSON.stringify([
        { name: "No Photo Actor", character: "Extra", profilePath: "" },
      ]),
    });

    renderMovie();

    expect(
      await screen.findByText("No Photo Actor")
    ).toBeInTheDocument();
    expect(screen.getByText("No photo")).toBeInTheDocument();
  });

  it("handles malformed cast JSON gracefully", async () => {
    getMovie.mockResolvedValue({
      ...MOVIE,
      castJson: "not valid json",
    });

    renderMovie();

    expect(
      await screen.findByRole("heading", { name: "Interstellar" })
    ).toBeInTheDocument();

    // No cast section rendered
    expect(screen.queryByText("Top billed cast")).not.toBeInTheDocument();
  });

  it("shows a show all toggle when cast exceeds 8 members", async () => {
    const cast = Array.from({ length: 12 }, (_, i) => ({
      name: `Actor ${i}`,
      character: `Role ${i}`,
      profilePath: "",
    }));

    getMovie.mockResolvedValue({
      ...MOVIE,
      castJson: JSON.stringify(cast),
    });

    renderMovie();

    expect(
      await screen.findByText(/show all \(12\)/i)
    ).toBeInTheDocument();
  });

  it("marks a sold-out showtime as disabled instead of bookable", async () => {
    const user = userEvent.setup();

    getMovieShowTimes.mockResolvedValue([
      {
        id: 100,
        showDate: "2026-11-20",
        showTime: "22:00:00",
        ticketPrice: 250,
        totalSeats: 120,
        availableSeats: 0,
      },
    ]);

    renderMovie();

    // Select a date first so showtimes are fetched.
    // Select the date button from the seven-day date selector region.
    const [firstDay] = computeSevenDayDates();
    const dateSelector = await screen.findByRole("region", {
      name: /Seven day date selector/,
    });
    const dateButtons = dateSelector.querySelectorAll("button");
    const firstDateButton = Array.from(dateButtons).find(
      (btn) => (btn.textContent || "").includes(firstDay.dayNumber)
    );
    await user.click(firstDateButton);

    const showtime = await screen.findByRole("button", {
      name: /10:00 PM/,
    }, { timeout: 5000 });

    expect(showtime).toBeDisabled();
    expect(showtime).toHaveTextContent("Sold out");
  });

  it("offers every date of the rolling seven day window", async () => {
    const dates = [
      "2026-11-16",
      "2026-11-17",
      "2026-11-18",
      "2026-11-19",
      "2026-11-20",
      "2026-11-21",
      "2026-11-22",
    ];

    getMovieShowDates.mockResolvedValue(
      dates.map((date) => ({ date }))
    );

    renderMovie();

    // Seven-day calendar renders 7 date buttons.
    const dateSelector = await screen.findByRole("region", {
      name: /Seven day date selector/,
    });

    // Check that there are 7 date buttons in the selector.
    const dateButtons = dateSelector.querySelectorAll("button");
    expect(dateButtons).toHaveLength(7);
  });

  it("shows an archived notice and no booking flow for a retired movie", async () => {
    getMovie.mockResolvedValue({ ...MOVIE, status: "ARCHIVED" });
    getMovies.mockResolvedValue([]);
    getMovieShowDates.mockResolvedValue([]);
    getMovieShowTimes.mockResolvedValue([]);

    renderMovie();

    expect(
      await screen.findByText(/This movie is no longer in theatres/i)
    ).toBeInTheDocument();

    expect(screen.getByText(/No longer bookable/i)).toBeInTheDocument();

    // The booking steps are not offered for a retired movie.
    expect(screen.queryByText("Book tickets")).not.toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: "Hyderabad" })
    ).not.toBeInTheDocument();

    // A retired movie never triggers a discovery request.
    expect(getMovieTheatres).not.toHaveBeenCalled();
  });

  it("still shows the metadata of a retired movie", async () => {
    getMovie.mockResolvedValue({ ...MOVIE, status: "ARCHIVED" });
    getMovies.mockResolvedValue([]);
    getMovieShowDates.mockResolvedValue([]);
    getMovieShowTimes.mockResolvedValue([]);

    renderMovie();

    expect(
      await screen.findByRole("heading", { name: "Interstellar" })
    ).toBeInTheDocument();

    expect(screen.getByText(/A team travels through a wormhole/i)).toBeInTheDocument();
  });

  it("renders explained similar movies from the recommendation API", async () => {
    getSimilarRecommendations.mockResolvedValue([
      {
        id: 2,
        title: "Inception",
        posterUrl: "/inception.jpg",
        rating: 8.8,
        releaseDate: "2010-07-15",
        genre: "Action, Sci-Fi",
        language: "English",
        reason: "Similar to Interstellar",
        reasonType: "SIMILAR",
      },
    ]);

    renderMovie();

    expect(
      await screen.findByRole("heading", { name: "You May Also Like" })
    ).toBeInTheDocument();

    expect(
      await screen.findByText("Similar to Interstellar")
    ).toBeInTheDocument();

    expect(
      screen.getByRole("link", { name: /inception/i })
    ).toHaveAttribute("href", "/movie/2");
  });

  it("lets a signed-in customer like a movie and reflects the new state", async () => {
    localStorage.setItem("cinepassToken", "test-token");
    localStorage.setItem(
      "cinepassUser",
      JSON.stringify({
        id: 7,
        name: "Test Viewer",
        email: "viewer@example.com",
        role: "USER",
      })
    );

    const state = {
      movieId: 1,
      liked: false,
      disliked: false,
      inWatchlist: false,
      viewCount: 2,
    };

    getMovieInteractionState.mockImplementation(async () => ({ ...state }));

    recordMovieInteraction.mockImplementation(async (payload) => {
      if (payload.type === "VIEW") {
        state.viewCount = Math.max(state.viewCount, 2);
      } else if (payload.type === "LIKE") {
        state.liked = !!payload.active;
        if (state.liked) state.disliked = false;
      } else if (payload.type === "DISLIKE") {
        state.disliked = !!payload.active;
        if (state.disliked) state.liked = false;
      } else if (payload.type === "WATCHLIST") {
        state.inWatchlist = !!payload.active;
      }

      return { ...state };
    });

    const user = userEvent.setup();

    renderMovie();

    await screen.findByText(/Viewed 2 times/i);

    await user.click(
      screen.getByRole("button", { name: "Like Interstellar" })
    );

    expect(recordMovieInteraction).toHaveBeenCalledWith({
      movieId: 1,
      type: "LIKE",
      active: true,
    });

    await waitFor(() => {
      expect(
        screen.getByRole("button", {
          name: "Remove like from Interstellar",
        })
      ).toBeInTheDocument();
    });
  });

  it("optimistically toggles like immediately and rolls back if the request fails", async () => {
    localStorage.setItem("cinepassToken", "test-token");
    localStorage.setItem(
      "cinepassUser",
      JSON.stringify({
        id: 11,
        name: "Optimistic Viewer",
        email: "opt@example.com",
        role: "USER",
      })
    );

    getMovieInteractionState.mockResolvedValue({
      movieId: 1,
      liked: false,
      disliked: false,
      inWatchlist: false,
      viewCount: 1,
    });

    let rejectLike;
    recordMovieInteraction.mockImplementation((payload) => {
      if (payload.type === "LIKE") {
        return new Promise((_resolve, reject) => {
          rejectLike = reject;
        });
      }
      return Promise.resolve({
        movieId: 1,
        liked: false,
        disliked: false,
        inWatchlist: false,
        viewCount: 1,
      });
    });

    const user = userEvent.setup();
    renderMovie();

    await screen.findByText(/Viewed 1 time/i);
    await user.click(screen.getByRole("button", { name: "Like Interstellar" }));

    // Immediately flips before the network request settles.
    expect(
      await screen.findByRole("button", { name: "Remove like from Interstellar" })
    ).toBeInTheDocument();

    // Server rejects: rolls back cleanly to unliked state.
    rejectLike(new Error("Network error"));
    await waitFor(() => {
      expect(
        screen.getByRole("button", { name: "Like Interstellar" })
      ).toBeInTheDocument();
    });
  });

  it("tracks a detail view once for a signed-in customer", async () => {
    localStorage.setItem("cinepassToken", "test-token");
    localStorage.setItem(
      "cinepassUser",
      JSON.stringify({
        id: 8,
        name: "View Tracker",
        email: "tracker@example.com",
        role: "USER",
      })
    );

    const callsBefore = recordMovieInteraction.mock.calls.length;

    renderMovie();

    await screen.findByRole("heading", { name: "Interstellar" });

    await waitFor(() => {
      const viewCalls = recordMovieInteraction.mock.calls
        .slice(callsBefore)
        .filter(([payload]) => payload.type === "VIEW");

      expect(viewCalls).toHaveLength(1);
      expect(viewCalls[0][0]).toEqual({
        movieId: 1,
        type: "VIEW",
        active: true,
      });
    });
  });

  it("offers a sign-in prompt to anonymous visitors", async () => {
    renderMovie();

    expect(
      await screen.findByRole("link", {
        name: /sign in to like, save and personalise/i,
      })
    ).toHaveAttribute("href", "/login");
  });

  it("offers only dates with showtimes and prefers one with bookable seats", async () => {
    const [, soldOutDay, bookableDay] = computeSevenDayDates();

    getMovieShowTimes.mockImplementation(async (_movieId, _theatreId, date) => {
      if (date === bookableDay.dateStr) {
        return [{
          id: 71,
          showDate: date,
          showTime: "18:00:00",
          ticketPrice: 200,
          totalSeats: 50,
          availableSeats: 10,
        }];
      }
      if (date === soldOutDay.dateStr) {
        return [{
          id: 72,
          showDate: date,
          showTime: "12:00:00",
          ticketPrice: 200,
          totalSeats: 50,
          availableSeats: 0,
        }];
      }
      return [];
    });

    renderMovie();

    const selector = await screen.findByRole("region", {
      name: /Seven day date selector/i,
    });
    const labels = [...selector.querySelectorAll("button")].map((button) =>
      button.getAttribute("aria-label")
    );

    expect(labels).toHaveLength(2);
    expect(labels[0]).toContain(soldOutDay.dayNumber);
    expect(labels[0]).toContain("0 bookable showtimes");
    expect(labels[1]).toContain(bookableDay.dayNumber);
    expect(labels[1]).toContain("1 bookable showtime");

    expect(
      selector.querySelector('[aria-pressed="true"]').getAttribute("aria-label")
    ).toContain(bookableDay.dayNumber);
  });

  it("shows an empty state when no date has showtimes", async () => {
    getMovieShowTimes.mockResolvedValue([]);

    renderMovie();

    expect(
      await screen.findByText(/No showtimes are available for the next seven days/i)
    ).toBeInTheDocument();
    expect(
      screen.queryByRole("region", { name: /Seven day date selector/i })
    ).not.toBeInTheDocument();
  });

  it("recalculates dates when the theatre changes", async () => {
    const user = userEvent.setup();

    getMovieTheatres.mockResolvedValue([
      { id: 20, name: "PVR Nexus", city: "Hyderabad", totalSeats: 120 },
      { id: 21, name: "INOX City", city: "Hyderabad", totalSeats: 80 },
    ]);
    getMovieShowTimes.mockImplementation(async (_movieId, theatreId) =>
      String(theatreId) === "20"
        ? [{
            id: 73,
            showDate: "2026-12-01",
            showTime: "10:00:00",
            ticketPrice: 100,
            totalSeats: 10,
            availableSeats: 5,
          }]
        : []
    );

    renderMovie();

    expect(
      await screen.findByRole("region", { name: /Seven day date selector/i })
    ).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: /INOX City/ }));

    expect(
      await screen.findByText(/No showtimes are available for the next seven days/i)
    ).toBeInTheDocument();
  });

  it("drops a date that disappears after an availability refresh", async () => {
    const [firstDay, secondDay] = computeSevenDayDates();
    let openDates = [firstDay.dateStr, secondDay.dateStr];

    getMovieShowTimes.mockImplementation(async (_movieId, _theatreId, date) =>
      openDates.includes(date)
        ? [{
            id: 74,
            showDate: date,
            showTime: "11:00:00",
            ticketPrice: 100,
            totalSeats: 10,
            availableSeats: 3,
          }]
        : []
    );

    renderMovie();

    const selector = await screen.findByRole("region", {
      name: /Seven day date selector/i,
    });
    expect(selector.querySelectorAll("button")).toHaveLength(2);

    openDates = [secondDay.dateStr];
    activeClient.invalidateQueries({ queryKey: ["movie-showtimes"] });

    await waitFor(() => {
      expect(
        screen
          .getByRole("region", { name: /Seven day date selector/i })
          .querySelectorAll("button")
      ).toHaveLength(1);
    });
  });

  it("keeps the IST calendar day across the midnight boundary", () => {
    vi.useFakeTimers();
    try {
      // 23:59 IST on 13 December.
      vi.setSystemTime(new Date("2026-12-13T18:29:00Z"));
      expect(computeSevenDayDates()[0]).toMatchObject({
        dateStr: "2026-12-13",
        isToday: true,
        isPast: false,
      });

      // 00:01 IST on 14 December.
      vi.setSystemTime(new Date("2026-12-13T18:31:00Z"));
      expect(computeSevenDayDates()[0]).toMatchObject({
        dateStr: "2026-12-14",
        isToday: true,
        isPast: false,
      });
    } finally {
      vi.useRealTimers();
    }
  });

  it("clears the previous theatre and availability when the city changes", async () => {
    const user = userEvent.setup();

    getMovieCities.mockResolvedValue([
      { id: 10, city: "Hyderabad", state: "Telangana", country: "India" },
      { id: 11, city: "Bengaluru", state: "Karnataka", country: "India" },
    ]);
    getMovieTheatres.mockImplementation(async (_movieId, cityId) =>
      String(cityId) === "10"
        ? [{ id: 20, name: "PVR Nexus", city: "Hyderabad", totalSeats: 120 }]
        : [{ id: 21, name: "INOX Bengaluru", city: "Bengaluru", totalSeats: 90 }]
    );
    getMovieShowTimes.mockImplementation(async (_movieId, theatreId) =>
      String(theatreId) === "20"
        ? [{
            id: 90,
            showDate: "2026-12-01",
            showTime: "10:00:00",
            ticketPrice: 100,
            totalSeats: 10,
            availableSeats: 5,
          }]
        : []
    );

    renderMovie();

    expect(
      await screen.findByRole("region", { name: /Seven day date selector/i })
    ).toBeInTheDocument();
    expect(await screen.findByText("PVR Nexus")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Bengaluru" }));

    expect(await screen.findByText("INOX Bengaluru")).toBeInTheDocument();
    expect(screen.queryByText("PVR Nexus")).not.toBeInTheDocument();
    expect(
      await screen.findByText(/No showtimes are available for the next seven days/i)
    ).toBeInTheDocument();
    expect(
      screen.queryByRole("region", { name: /Seven day date selector/i })
    ).not.toBeInTheDocument();
  });
});