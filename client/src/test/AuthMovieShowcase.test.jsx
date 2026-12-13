import React from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import AuthMovieShowcase from "../components/AuthMovieShowcase";
import AuthExperience from "../components/AuthExperience";
import { AuthProvider } from "../context/AuthContext";
import { getAuthShowcase } from "../lib/api";

vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal();
  return { ...actual, getAuthShowcase: vi.fn() };
});

const MOVIES = [
  {
    id: 1,
    title: "Neon Horizon",
    backdropUrl: "https://image.test/backdrop-1.jpg",
    posterUrl: "https://image.test/poster-1.jpg",
    genres: ["Action", "Thriller"],
    releaseDate: "2026-12-01",
    rating: 8.4,
    overview: "A courier races across a flooded neon city to deliver one last package.",
  },
  {
    id: 2,
    title: "Silent Tide",
    backdropUrl: "https://image.test/backdrop-2.jpg",
    posterUrl: "https://image.test/poster-2.jpg",
    genres: ["Drama"],
    releaseDate: "2026-11-14",
    rating: 7.9,
    overview: "Two estranged sisters return to the coast for one final summer.",
  },
  {
    id: 3,
    title: "Poster Only",
    backdropUrl: null,
    posterUrl: "https://image.test/poster-3.jpg",
    genres: ["Comedy"],
    releaseDate: "2025-08-02",
    rating: 7.1,
    overview: "A small-town troupe accidentally books the wrong theatre.",
  },
];

function respond(movies) {
  getAuthShowcase.mockResolvedValue({ movies });
}

function renderShowcase() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <AuthMovieShowcase />
      </MemoryRouter>
    </QueryClientProvider>
  );
}

function renderExperience(variant) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <MemoryRouter>
          <AuthExperience slides={["Welcome."]} variant={variant}>
            <form aria-label="test form">
              <button type="submit">Submit</button>
            </form>
          </AuthExperience>
        </MemoryRouter>
      </AuthProvider>
    </QueryClientProvider>
  );
}

beforeEach(() => {
  vi.clearAllMocks();
  respond(MOVIES);
});

describe("auth movie showcase", () => {
  it("renders the featured movie with artwork, genres and rating", async () => {
    renderShowcase();

    expect(await screen.findByText("Neon Horizon")).toBeInTheDocument();
    expect(screen.getByText("Action · Thriller · 2026")).toBeInTheDocument();
    expect(screen.getByText("8.4")).toBeInTheDocument();
    expect(screen.getByText(/flooded neon city/)).toBeInTheDocument();

    const frame = screen.getByTestId("auth-showcase-frame");
    const image = frame.querySelector("img");

    expect(image).toHaveAttribute("src", "https://image.test/backdrop-1.jpg");
    expect(image).toHaveAttribute("loading", "eager");
    expect(image).toHaveAttribute("fetchpriority", "high");
  });

  it("switches the feature when a thumbnail is chosen", async () => {
    renderShowcase();

    await screen.findByText("Neon Horizon");
    fireEvent.click(screen.getByRole("button", { name: "Show Silent Tide" }));

    expect(screen.getByText("Silent Tide")).toBeInTheDocument();
    expect(
      screen.getByRole("button", { name: "Show Silent Tide" })
    ).toHaveAttribute("aria-pressed", "true");
  });

  it("auto-rotates through the featured movies", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });

    try {
      renderShowcase();
      await screen.findByText("Neon Horizon");

      act(() => {
        vi.advanceTimersByTime(7000);
      });

      expect(screen.getByText("Silent Tide")).toBeInTheDocument();
    } finally {
      vi.useRealTimers();
    }
  });

  it("pauses auto-rotation after a manual thumbnail choice", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });

    try {
      renderShowcase();
      await screen.findByText("Neon Horizon");

      fireEvent.click(screen.getByRole("button", { name: "Show Silent Tide" }));
      expect(screen.getByText("Silent Tide")).toBeInTheDocument();

      act(() => {
        vi.advanceTimersByTime(30000);
      });

      expect(screen.getByText("Silent Tide")).toBeInTheDocument();
      expect(screen.queryByText("Neon Horizon")).not.toBeInTheDocument();
    } finally {
      vi.useRealTimers();
    }
  });

  it("supports previous and next controls", async () => {
    renderShowcase();

    await screen.findByText("Neon Horizon");

    fireEvent.click(screen.getByRole("button", { name: "Next featured movie" }));
    expect(screen.getByText("Silent Tide")).toBeInTheDocument();

    fireEvent.click(
      screen.getByRole("button", { name: "Previous featured movie" })
    );
    expect(screen.getByText("Neon Horizon")).toBeInTheDocument();
  });

  it("shows a graceful empty state when no movie is available", async () => {
    respond([]);
    renderShowcase();

    expect(
      await screen.findByText("The big screen is waiting")
    ).toBeInTheDocument();
    expect(
      screen.queryByRole("group", { name: "Featured movies" })
    ).not.toBeInTheDocument();
  });

  it("uses the poster when a backdrop is missing", async () => {
    respond([MOVIES[2]]);
    renderShowcase();

    await screen.findByText("Poster Only");

    const image = screen
      .getByTestId("auth-showcase-frame")
      .querySelector("img");

    expect(image).toHaveAttribute("src", "https://image.test/poster-3.jpg");
  });

  it("swaps a broken backdrop for the poster and then for art", async () => {
    renderShowcase();

    await screen.findByText("Neon Horizon");

    const frame = screen.getByTestId("auth-showcase-frame");
    const activeImage = () =>
      frame.querySelector(".cine-screen__slide.is-active img");

    expect(activeImage()).toHaveAttribute(
      "src",
      "https://image.test/backdrop-1.jpg"
    );

    fireEvent.error(activeImage());

    expect(activeImage()).toHaveAttribute(
      "src",
      "https://image.test/poster-1.jpg"
    );

    fireEvent.error(activeImage());

    expect(activeImage()).toBeNull();
    expect(
      frame.querySelector(".cine-screen__slide.is-active .cine-screen__empty-art")
    ).not.toBeNull();
  });

  it("lazy-loads the thumbnails", async () => {
    renderShowcase();

    await screen.findByText("Neon Horizon");

    const thumbs = screen
      .getByRole("group", { name: "Featured movies" })
      .querySelectorAll("img");

    expect(thumbs.length).toBe(3);
    thumbs.forEach((thumb) => {
      expect(thumb).toHaveAttribute("loading", "lazy");
    });
  });

  it("keeps a consistent 16:9 frame", async () => {
    renderShowcase();

    await screen.findByText("Neon Horizon");

    expect(screen.getByTestId("auth-showcase-frame")).toHaveStyle({
      aspectRatio: "16 / 9",
    });
  });

  it("does not break when the request fails", async () => {
    getAuthShowcase.mockRejectedValue(new Error("offline"));

    renderShowcase();

    await waitFor(
      () => {
        expect(
          screen.getByText("The big screen is waiting")
        ).toBeInTheDocument();
      },
      { timeout: 5000 }
    );
  });

  it.each(["login", "signup"])(
    "renders the shared showcase on the %s panel",
    async (variant) => {
      renderExperience(variant);

      expect(
        await screen.findByTestId("auth-cinema-screen")
      ).toBeInTheDocument();
      expect(await screen.findByText("Neon Horizon")).toBeInTheDocument();
      expect(screen.getAllByRole("button", { name: /Show / })).toHaveLength(3);
    }
  );
});
