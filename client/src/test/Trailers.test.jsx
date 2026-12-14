import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import Trailers from "../pages/Trailers";

vi.mock("../context/AuthContext", () => ({
  useAuth: () => ({ isAuthenticated: false, user: null }),
}));

vi.mock("../lib/api", async () => {
  const actual = await vi.importActual("../lib/api");

  return {
    ...actual,
    getMovies: vi.fn(),
  };
});

import { getMovies } from "../lib/api";

const CATALOGUE = [
  {
    id: 1,
    title: "Interstellar",
    trailerKey: "abc123",
    genre: "Sci-Fi, Drama",
    releaseDate: "2014-11-05",
    language: "en",
    status: "ACTIVE",
  },
  {
    id: 2,
    title: "Inception",
    trailerKey: "def456",
    genre: "Sci-Fi, Action",
    releaseDate: "2010-07-15",
    language: "en",
    status: "ACTIVE",
  },
  {
    id: 3,
    title: "Future Film",
    trailerKey: "ghi789",
    genre: "Drama",
    releaseDate: "2999-01-01",
    language: "hi",
    status: "ACTIVE",
  },
  {
    id: 4,
    title: "No Trailer Movie",
    trailerKey: null,
    genre: "Comedy",
    releaseDate: "2020-01-01",
    status: "ACTIVE",
  },
  {
    id: 5,
    title: "Retired Movie",
    trailerKey: "retired1",
    genre: "Horror",
    releaseDate: "2020-01-01",
    status: "ARCHIVED",
  },
];

function renderTrailers(entry = "/trailers") {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[entry]}>
        <Trailers />
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("All movie trailers", () => {
  beforeEach(() => {
    localStorage.clear();
    getMovies.mockResolvedValue(CATALOGUE);
  });

  it("lists one card per movie that has a real trailer key", async () => {
    renderTrailers();

    expect(
      await screen.findByRole("heading", { name: "Interstellar" })
    ).toBeInTheDocument();

    expect(screen.getByRole("heading", { name: "Inception" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Future Film" })).toBeInTheDocument();

    // Movies without a trailer key, and retired movies, are never listed.
    expect(
      screen.queryByRole("heading", { name: "No Trailer Movie" })
    ).not.toBeInTheDocument();
    expect(
      screen.queryByRole("heading", { name: "Retired Movie" })
    ).not.toBeInTheDocument();

    expect(
      screen.getByRole("heading", { name: "3 trailers" })
    ).toBeInTheDocument();
  }, 15000);

  it("filters trailers by movie name", async () => {
    const user = userEvent.setup();
    renderTrailers();

    await screen.findByRole("heading", { name: "Interstellar" });

    await user.type(
      screen.getByPlaceholderText(/search trailers by movie name/i),
      "Inception"
    );

    await waitFor(() =>
      expect(
        screen.queryByRole("heading", { name: "Interstellar" })
      ).not.toBeInTheDocument()
    );

    expect(screen.getByRole("heading", { name: "Inception" })).toBeInTheDocument();
  }, 15000);

  it("matches search terms against genres as well as titles", async () => {
    const user = userEvent.setup();
    renderTrailers();

    await screen.findByRole("heading", { name: "Interstellar" });

    await user.type(
      screen.getByPlaceholderText(/search trailers by movie name/i),
      "drama"
    );

    await waitFor(() =>
      expect(
        screen.queryByRole("heading", { name: "Inception" })
      ).not.toBeInTheDocument()
    );

    expect(screen.getByRole("heading", { name: "Interstellar" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Future Film" })).toBeInTheDocument();
  }, 15000);

  it("combines the release-window filter with the search term", async () => {
    const user = userEvent.setup();
    renderTrailers();

    await screen.findByRole("heading", { name: "Interstellar" });

    await user.click(screen.getByRole("button", { name: "Coming Soon" }));

    await waitFor(() =>
      expect(
        screen.queryByRole("heading", { name: "Interstellar" })
      ).not.toBeInTheDocument()
    );

    expect(screen.getByRole("heading", { name: "Future Film" })).toBeInTheDocument();

    await user.type(
      screen.getByPlaceholderText(/search trailers by movie name/i),
      "interstellar"
    );

    expect(
      await screen.findByRole("heading", { name: "No trailers match your search" })
    ).toBeInTheDocument();
  }, 15000);

  it("filters trailers by genre", async () => {
    const user = userEvent.setup();
    renderTrailers();

    await screen.findByRole("heading", { name: "Interstellar" });

    await user.selectOptions(
      screen.getByLabelText(/filter trailers by genre/i),
      "Action"
    );

    await waitFor(() =>
      expect(
        screen.queryByRole("heading", { name: "Interstellar" })
      ).not.toBeInTheDocument()
    );

    expect(screen.getByRole("heading", { name: "Inception" })).toBeInTheDocument();
    expect(
      screen.queryByRole("heading", { name: "Future Film" })
    ).not.toBeInTheDocument();
  }, 15000);

  it("plays a trailer in an accessible modal and stops it when closed", async () => {
    const user = userEvent.setup();
    renderTrailers();

    await user.click(
      await screen.findByRole("button", { name: "Play Interstellar trailer" })
    );

    const dialog = await screen.findByRole("dialog", {
      name: /interstellar trailer player/i,
    });

    const iframe = within(dialog).getByTitle("Interstellar trailer");
    expect(iframe.getAttribute("src")).toContain(
      "youtube-nocookie.com/embed/abc123"
    );

    await user.click(within(dialog).getByRole("button", { name: "Close trailer" }));

    expect(
      screen.queryByRole("dialog", { name: /interstellar trailer player/i })
    ).not.toBeInTheDocument();

    // Unmounting the iframe stops playback.
    expect(
      screen.queryByTitle("Interstellar trailer")
    ).not.toBeInTheDocument();
  }, 15000);

  it("closes the trailer modal with the Escape key", async () => {
    const user = userEvent.setup();
    renderTrailers();

    await user.click(
      await screen.findByRole("button", { name: "Play Inception trailer" })
    );

    expect(
      await screen.findByRole("dialog", { name: /inception trailer player/i })
    ).toBeInTheDocument();

    await user.keyboard("{Escape}");

    await waitFor(() =>
      expect(
        screen.queryByRole("dialog", { name: /inception trailer player/i })
      ).not.toBeInTheDocument()
    );
  }, 15000);

  it("keeps only one trailer playing at a time", async () => {
    const user = userEvent.setup();
    renderTrailers();

    await user.click(
      await screen.findByRole("button", { name: "Play Interstellar trailer" })
    );

    expect(
      await screen.findByTitle("Interstellar trailer")
    ).toBeInTheDocument();

    // Because the modal is single-video, opening another replaces the player.
    await user.click(screen.getByRole("button", { name: "Close trailer" }));
    await user.click(
      screen.getByRole("button", { name: "Play Inception trailer" })
    );

    expect(await screen.findByTitle("Inception trailer")).toBeInTheDocument();
    expect(screen.queryByTitle("Interstellar trailer")).not.toBeInTheDocument();
  }, 15000);

  it("shows an empty state when the catalogue has no trailers", async () => {
    getMovies.mockResolvedValue([]);

    renderTrailers();

    expect(
      await screen.findByRole("heading", { name: "No trailers are available yet" })
    ).toBeInTheDocument();
  }, 15000);

  it("shows a no-results state with a way to clear the filters", async () => {
    const user = userEvent.setup();
    renderTrailers();

    await screen.findByRole("heading", { name: "Interstellar" });

    await user.type(
      screen.getByPlaceholderText(/search trailers by movie name/i),
      "zzz-no-match"
    );

    expect(
      await screen.findByRole("heading", { name: "No trailers match your search" })
    ).toBeInTheDocument();

    await user.click(screen.getAllByRole("button", { name: "Clear filters" })[0]);

    expect(
      await screen.findByRole("heading", { name: "Interstellar" })
    ).toBeInTheDocument();
  }, 15000);

  it("shows an API error with a working retry action", async () => {
    const user = userEvent.setup();

    getMovies.mockRejectedValueOnce(new Error("Unable to reach the server"));

    renderTrailers();

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent(/could not load the trailer catalogue/i);
    expect(alert).toHaveTextContent(/Unable to reach the server/i);

    getMovies.mockResolvedValue(CATALOGUE);

    await user.click(screen.getByRole("button", { name: /try again/i }));

    expect(
      await screen.findByRole("heading", { name: "Interstellar" })
    ).toBeInTheDocument();
  }, 15000);

  it("surfaces the trailer opened from a movie page first", async () => {
    renderTrailers("/trailers?movie=3");

    expect(
      await screen.findByText(/opening from future film/i)
    ).toBeInTheDocument();

    expect(
      screen.getAllByRole("button", { name: "Play Future Film trailer" }).length
    ).toBeGreaterThan(0);
  }, 15000);
});
