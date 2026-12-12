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
    delete document.documentElement.dataset.theme;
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

  it("renders the theme-aware Reviews hierarchy in light mode", async () => {
    document.documentElement.dataset.theme = "light";
    const { container } = renderReviews();

    await screen.findByText("A thoughtful film.");

    expect(container.querySelector("#audience-reviews.cine-reviews")).not.toBeNull();
    expect(container.querySelector(".cine-reviews__panel")).not.toBeNull();

    // No legacy hardcoded dark surfaces may survive inside Reviews.
    expect(container.innerHTML).not.toContain("bg-[#0b1017]");
    expect(container.innerHTML).not.toContain("bg-[#111720]");

    expect(screen.getByText("What audiences think")).toBeInTheDocument();
    expect(screen.getByText("Overall audience")).toBeInTheDocument();
    expect(screen.getByText("General audience")).toBeInTheDocument();
    expect(screen.getByText("Verified theatre audience")).toBeInTheDocument();
  });

  it("keeps the same theme-aware Reviews hierarchy in dark mode", async () => {
    document.documentElement.dataset.theme = "dark";
    const { container } = renderReviews();

    await screen.findByText("A thoughtful film.");

    expect(container.querySelector("#audience-reviews.cine-reviews")).not.toBeNull();
    expect(container.innerHTML).not.toContain("bg-[#0b1017]");
    expect(container.innerHTML).not.toContain("bg-[#111720]");
    expect(screen.getByText("What audiences think")).toBeInTheDocument();
  });

  it("switches theme live without remounting the Reviews section", async () => {
    document.documentElement.dataset.theme = "dark";
    renderReviews();

    await screen.findByText("A thoughtful film.");
    const panel = document.querySelector(".cine-reviews__panel");

    document.documentElement.dataset.theme = "light";

    expect(document.querySelector(".cine-reviews__panel")).toBe(panel);
    expect(screen.getByText("A thoughtful film.")).toBeInTheDocument();
    expect(screen.getByText("What audiences think")).toBeInTheDocument();
  });

  it("shows exactly one session-expired message with a sign in action", async () => {
    const expired = () =>
      Object.assign(new Error("Authentication required"), { status: 401 });

    getMovieReviewSummary.mockRejectedValue(expired());
    getMovieReviews.mockRejectedValue(expired());
    getMyMovieReview.mockRejectedValue(expired());
    getReviewEligibility.mockRejectedValue(expired());

    renderReviews();

    expect(await screen.findByText("Your session has expired")).toBeInTheDocument();
    expect(screen.getAllByText(/session has expired/i)).toHaveLength(1);
    expect(screen.queryByText(/Authentication required/)).not.toBeInTheDocument();

    // Retrying cannot succeed until the user signs in again.
    expect(screen.queryByRole("button", { name: /retry/i })).not.toBeInTheDocument();

    expect(screen.getByRole("link", { name: "Sign in" })).toHaveAttribute("href", "/login");
  });

  it("shows a loading state for reviews", async () => {
    getMovieReviews.mockReturnValue(new Promise(() => {}));

    renderReviews();

    expect(await screen.findByText("Loading reviews...")).toBeInTheDocument();
  });

  it("shows an empty state when there are no published reviews", async () => {
    getMovieReviews.mockResolvedValue({ reviews: [], totalElements: 0, totalPages: 0 });

    renderReviews();

    expect(await screen.findByText("No published reviews yet.")).toBeInTheDocument();
  });

  it("keeps long review text intact inside a wrapping review card", async () => {
    const longText = "word ".repeat(120).trim();
    getMovieReviews.mockResolvedValue({
      reviews: [{
        id: 31,
        authorName: "Long Form Critic",
        overallRating: 3,
        reviewText: longText,
        verifiedAttendance: false,
        helpfulCount: 0,
      }],
      totalElements: 1,
      totalPages: 1,
    });

    const { container } = renderReviews();

    const body = await screen.findByText(longText);
    expect(body).toHaveClass("cr-review__text");
    expect(body.textContent).toBe(longText);
    expect(container.querySelector(".cr-review")).not.toBeNull();
  });

  it("shows one consolidated permission message when private review requests are denied", async () => {
    const denied = () => Object.assign(new Error("Forbidden"), { status: 403 });
    getMyMovieReview.mockRejectedValue(denied());
    getReviewEligibility.mockRejectedValue(denied());

    renderReviews();

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent(/permission to perform this review action \(HTTP 403\)/i);
    expect(alert).toHaveTextContent(/Only the review's author can manage it/i);
    expect(alert).toHaveTextContent(/Attendance eligibility could not be checked/i);

    // One alert and one retry for the same underlying permission problem.
    expect(screen.getAllByRole("alert")).toHaveLength(1);
    expect(screen.getAllByRole("button", { name: "Retry" })).toHaveLength(1);
  });

  it("never shows 0.0 ratings when the summary API is unavailable", async () => {
    getMovieReviewSummary.mockRejectedValue(
      Object.assign(new Error("Server error"), { status: 500 })
    );

    renderReviews();

    await screen.findByText("A thoughtful film.");
    expect(screen.getAllByText("Ratings unavailable")).toHaveLength(3);
    expect(screen.queryByText("0.0")).not.toBeInTheDocument();
  });

  it("distinguishes zero published reviews from an unavailable summary", async () => {
    getMovieReviewSummary.mockResolvedValue({
      reviewCount: 0,
      averageRating: 0,
      generalReviewCount: 0,
      generalAverageRating: 0,
      verifiedReviewCount: 0,
      verifiedAverageRating: 0,
    });
    getMovieReviews.mockResolvedValue({ reviews: [], totalElements: 0, totalPages: 0 });

    renderReviews();

    expect(await screen.findByText("No published reviews yet.")).toBeInTheDocument();
    expect(screen.getAllByText("No ratings")).toHaveLength(3);
    expect(screen.queryByText("0.0")).not.toBeInTheDocument();
  });

  it("keeps the review form usable after a transient my-review failure", async () => {
    getMyMovieReview.mockRejectedValue(new TypeError("Failed to fetch"));

    renderReviews();

    await waitFor(() =>
      expect(screen.getByRole("button", { name: "Submit review" })).toBeEnabled()
    );
    expect(
      await screen.findByText(/Could not reach the review service/i)
    ).toBeInTheDocument();
  });

  it("retries a recoverable reviews failure", async () => {
    const user = userEvent.setup();
    getMovieReviews
      .mockRejectedValueOnce(new TypeError("Failed to fetch"))
      .mockResolvedValueOnce({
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

    renderReviews();

    await user.click(await screen.findByRole("button", { name: "Retry reviews" }));

    expect(await screen.findByText("A thoughtful film.")).toBeInTheDocument();
    expect(getMovieReviews).toHaveBeenCalledTimes(2);
  });
});
