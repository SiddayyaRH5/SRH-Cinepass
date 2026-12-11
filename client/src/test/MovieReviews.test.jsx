import React from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router-dom";

import MovieReviews from "../components/MovieReviews";

const authState = vi.hoisted(() => ({ isAuthenticated: true }));

vi.mock("../context/AuthContext", () => ({
  useAuth: () => authState,
}));

vi.mock("../lib/reviews", () => ({
  deleteMovieReview: vi.fn(),
  getMovieReviews: vi.fn(),
  getMovieReviewSummary: vi.fn(),
  getMyMovieReview: vi.fn(),
  getReviewEligibility: vi.fn(),
  reportMovieReview: vi.fn(),
  submitMovieReview: vi.fn(),
  toggleReviewHelpful: vi.fn(),
}));

import {
  deleteMovieReview,
  getMovieReviews,
  getMovieReviewSummary,
  getMyMovieReview,
  getReviewEligibility,
  reportMovieReview,
  submitMovieReview,
  toggleReviewHelpful,
} from "../lib/reviews";

function renderReviews() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <MovieReviews movieId="42" />
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("movie audience reviews", () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  beforeEach(() => {
    vi.clearAllMocks();
    authState.isAuthenticated = true;
    getMovieReviewSummary.mockResolvedValue({
      reviewCount: 1,
      averageRating: 4,
      generalReviewCount: 0,
      generalAverageRating: 0,
      verifiedReviewCount: 1,
      verifiedAverageRating: 4,
      storyRating: 4,
    });
    getMovieReviews.mockResolvedValue({
      reviews: [{
        id: 8,
        authorName: "Audience Member",
        overallRating: 4,
        reviewText: "A thoughtful film.",
        verifiedAttendance: true,
        helpfulCount: 2,
      }],
      totalElements: 1,
      totalPages: 1,
    });
    getMyMovieReview.mockResolvedValue(null);
    getReviewEligibility.mockResolvedValue([{
      bookingId: 7,
      theatreName: "CinePass Central",
      showTime: "2026-12-01T18:00:00",
    }]);
    submitMovieReview.mockResolvedValue({ id: 12, status: "PENDING" });
    deleteMovieReview.mockResolvedValue(null);
    toggleReviewHelpful.mockResolvedValue({ helpful: true });
    reportMovieReview.mockResolvedValue(null);
  });

  it("loads published reviews for logged-out visitors without private requests", async () => {
    authState.isAuthenticated = false;
    renderReviews();

    expect(await screen.findByText("A thoughtful film.")).toBeInTheDocument();
    expect(getMovieReviewSummary).toHaveBeenCalledWith("42");
    expect(getMovieReviews).toHaveBeenCalledWith("42", 0);
    expect(getMyMovieReview).not.toHaveBeenCalled();
    expect(getReviewEligibility).not.toHaveBeenCalled();
    expect(screen.getByRole("link", { name: "Sign in" })).toBeInTheDocument();
  });

  it("shows a public-access error and retries the failed request", async () => {
    const user = userEvent.setup();
    getMovieReviewSummary.mockRejectedValueOnce(
      Object.assign(new Error("Access denied"), { status: 403 })
    );
    getMovieReviews.mockRejectedValueOnce(
      Object.assign(new Error("Access denied"), { status: 403 })
    );

    renderReviews();

    expect(await screen.findAllByText(/published reviews \(HTTP 403\)/i)).toHaveLength(2);
    await user.click(screen.getByRole("button", { name: "Retry ratings" }));
    expect(await screen.findAllByText("4.0")).toHaveLength(2);
    await user.click(screen.getByRole("button", { name: "Retry reviews" }));
    expect(await screen.findByText("A thoughtful film.")).toBeInTheDocument();
    expect(getMovieReviewSummary).toHaveBeenCalledTimes(2);
    expect(getMovieReviews).toHaveBeenCalledTimes(2);
  });

  it("explains a private-review authorization failure and retries it", async () => {
    const user = userEvent.setup();
    getMyMovieReview
      .mockRejectedValueOnce(Object.assign(new Error("Access denied"), { status: 403 }))
      .mockResolvedValueOnce(null);

    renderReviews();

    expect(await screen.findByText(/Only the review's author can manage it/i)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Retry" }));
    await waitFor(() => expect(getMyMovieReview).toHaveBeenCalledTimes(2));
    expect(screen.getByRole("button", { name: "Submit review" })).toBeEnabled();
  });

  it("shows overall, general and verified ratings with their explanations", async () => {
    renderReviews();

    expect(await screen.findByText("A thoughtful film.")).toBeInTheDocument();
    expect(screen.getByText("Verified attendance")).toBeInTheDocument();
    expect(screen.getAllByText("4.0")).toHaveLength(2);
    expect(screen.getByText("Overall audience")).toBeInTheDocument();
    expect(screen.getByText("General audience")).toBeInTheDocument();
    expect(screen.getByText("Verified theatre audience")).toBeInTheDocument();
    expect(screen.getByText("Based on self-reported viewing experiences.")).toBeInTheDocument();
    expect(screen.getByText(/badges are assigned by the backend/i)).toBeInTheDocument();
  });

  it("submits a review tied to an eligible booking when selected", async () => {
    const user = userEvent.setup();
    renderReviews();

    await screen.findByText("A thoughtful film.");
    await user.selectOptions(
      screen.getByLabelText(/Choose an eligible past screening/),
      "7"
    );
    await user.selectOptions(screen.getByLabelText(/Overall rating/), "5");
    await user.type(
      screen.getByPlaceholderText("Share your thoughts about the movie."),
      "Worth watching."
    );
    await user.click(screen.getByRole("button", { name: "Submit review" }));

    await waitFor(() => {
      expect(submitMovieReview).toHaveBeenCalledWith(
        "42",
        expect.objectContaining({
          overallRating: 5,
          bookingId: 7,
          reviewText: "Worth watching.",
          spoiler: false,
        }),
        undefined
      );
    });
  });

  it("updates an existing general review with an eligible booking without a client verification flag", async () => {
    const user = userEvent.setup();
    getMyMovieReview.mockResolvedValue({
      id: 19,
      overallRating: 3,
      reviewText: "A general review.",
      spoiler: false,
      status: "PUBLISHED",
      verifiedAttendance: false,
      bookingId: null,
    });

    renderReviews();

    await screen.findByText("A thoughtful film.");
    await user.selectOptions(
      screen.getByLabelText(/Choose an eligible past screening/),
      "7"
    );
    await user.click(screen.getByRole("button", { name: "Submit update" }));

    await waitFor(() => {
      expect(submitMovieReview).toHaveBeenCalledWith(
        "42",
        expect.objectContaining({ bookingId: 7 }),
        19
      );
      expect(submitMovieReview.mock.calls[0][1]).not.toHaveProperty("verifiedAttendance");
    });
  });

  it("requires confirmation before removing the current user's review", async () => {
    const user = userEvent.setup();
    getMyMovieReview.mockResolvedValue({
      id: 19,
      overallRating: 4,
      reviewText: "My review.",
      spoiler: false,
      status: "PENDING",
      verifiedAttendance: false,
      bookingId: null,
    });
    const confirmation = vi.spyOn(window, "confirm").mockReturnValue(false);

    renderReviews();

    const removeButton = await screen.findByRole("button", { name: "Remove my review" });
    await user.click(removeButton);
    expect(confirmation).toHaveBeenCalled();
    expect(deleteMovieReview).not.toHaveBeenCalled();

    confirmation.mockReturnValue(true);
    await user.click(removeButton);
    await waitFor(() => expect(deleteMovieReview).toHaveBeenCalledWith(19));
  });

  it("reveals spoiler text only after the viewer requests it", async () => {
    const user = userEvent.setup();
    getMovieReviews.mockResolvedValue({
      reviews: [{
        id: 8,
        authorName: "Audience Member",
        overallRating: 4,
        reviewText: "A thoughtful film.",
        spoiler: true,
        verifiedAttendance: false,
        helpfulCount: 2,
      }],
      totalElements: 1,
      totalPages: 1,
    });

    renderReviews();

    expect(await screen.findByText("Spoiler marked")).toBeInTheDocument();
    expect(screen.queryByText("A thoughtful film.")).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Show spoiler review" }));
    expect(screen.getByText("A thoughtful film.")).toBeInTheDocument();
  });

  it("submits helpful votes and reports through their review actions", async () => {
    const user = userEvent.setup();
    renderReviews();

    await screen.findByText("A thoughtful film.");
    await user.click(screen.getByRole("button", { name: /Helpful/ }));
    await waitFor(() => expect(toggleReviewHelpful.mock.calls[0][0]).toBe(8));

    await user.click(screen.getByRole("button", { name: "Report" }));
    await user.click(screen.getByRole("button", { name: "Send report" }));
    await waitFor(() => {
      expect(reportMovieReview).toHaveBeenCalledWith(8, { reason: "INAPPROPRIATE" });
    });
  });
});
