import React from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router-dom";

import MyReviews from "../pages/MyReviews";

vi.mock("../context/AuthContext", () => ({
  useAuth: () => ({ isAuthenticated: true }),
}));

vi.mock("../lib/api", async () => {
  const actual = await vi.importActual("../lib/api");
  return { ...actual, getMovie: vi.fn() };
});

vi.mock("../lib/reviews", () => ({
  deleteMovieReview: vi.fn(),
  getMyReviews: vi.fn(),
  getMyVibeReviews: vi.fn(),
}));

import { getMovie } from "../lib/api";
import { deleteMovieReview, getMyReviews, getMyVibeReviews } from "../lib/reviews";

const REVIEW = {
  id: 21,
  movieId: 42,
  bookingId: 829,
  overallRating: 5,
  storyRating: 4,
  actingRating: null,
  directionRating: 5,
  visualsRating: null,
  musicRating: 4,
  reviewText: "An atmospheric story.",
  spoiler: true,
  verifiedAttendance: true,
  status: "PUBLISHED",
  createdAt: "2026-12-01T10:00:00",
  updatedAt: "2026-12-02T11:30:00",
};

function renderMyReviews() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <MyReviews />
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("My Reviews page", () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  beforeEach(() => {
    getMyVibeReviews.mockResolvedValue([]);
    getMyReviews.mockResolvedValue({
      reviews: [REVIEW],
      page: 0,
      size: 10,
      totalElements: 1,
      totalPages: 1,
    });
    getMovie.mockResolvedValue({
      id: 42,
      title: "Arrival",
      posterUrl: "https://example.test/arrival.jpg",
      releaseDate: "2016-11-11",
      language: "en",
      duration: 116,
    });
    deleteMovieReview.mockResolvedValue(null);
  });

  it("shows movie and review details without rendering private booking identifiers", async () => {
    renderMyReviews();

    await waitFor(() => expect(getMyReviews).toHaveBeenCalledWith(0, 10));
    await waitFor(() => expect(getMovie).toHaveBeenCalledWith(42));
    expect(await screen.findByRole("heading", { name: "Arrival" })).toBeInTheDocument();
    expect(screen.getByAltText("Arrival poster")).toHaveAttribute(
      "src",
      "https://example.test/arrival.jpg"
    );
    expect(screen.getByText("Verified theatre review")).toBeInTheDocument();
    expect(screen.getByText("Published")).toBeInTheDocument();
    expect(screen.getByText("Contains spoilers")).toBeInTheDocument();
    expect(screen.queryByText("Overall rating: 5/5")).not.toBeInTheDocument();
    expect(screen.queryByText("Story: 4/5")).not.toBeInTheDocument();
    expect(screen.getByText("An atmospheric story.")).toBeInTheDocument();
    expect(screen.getByText(/Created/)).toBeInTheDocument();
    expect(screen.getByText(/Updated/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "View CinePass Vibe" })).toHaveAttribute(
      "href",
      "/movie/42#reviews"
    );
    expect(screen.queryByText("829")).not.toBeInTheDocument();
  });

  it("shows loading and empty states", async () => {
    let resolveReviews;
    getMyReviews.mockReturnValue(new Promise((resolve) => {
      resolveReviews = resolve;
    }));

    renderMyReviews();

    expect(screen.getByRole("status")).toHaveTextContent("Loading your reviews");
    resolveReviews({
      reviews: [],
      page: 0,
      size: 10,
      totalElements: 0,
      totalPages: 0,
    });
    expect(await screen.findByText("No reviews yet")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Explore movies" })).toHaveAttribute("href", "/movies");
  });

  it("shows backend errors and offers a retry", async () => {
    getMyReviews.mockRejectedValue(new Error("Session expired"));

    renderMyReviews();

    expect(await screen.findByRole("alert")).toHaveTextContent("Session expired");
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
  });

  it("confirms removals and refreshes the current user's list", async () => {
    const user = userEvent.setup();
    vi.spyOn(window, "confirm").mockReturnValue(true);

    renderMyReviews();

    const removeButton = await screen.findByRole("button", { name: "Remove review" });
    await user.click(removeButton);

    await waitFor(() => {
      expect(window.confirm).toHaveBeenCalled();
      expect(deleteMovieReview).toHaveBeenCalledWith(21);
      expect(getMyReviews).toHaveBeenCalledWith(0, 10);
    });
  });
});
