import React from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router-dom";

import CinePassVibe from "../components/CinePassVibe";

const authState = vi.hoisted(() => ({ isAuthenticated: true, user: { id: 11 } }));
vi.mock("../context/AuthContext", () => ({ useAuth: () => authState }));
vi.mock("../lib/reviews", () => ({
  getMovieVibe: vi.fn(),
  getReviewEligibility: vi.fn(),
  submitMovieVibe: vi.fn(),
}));
import { getMovieVibe, getReviewEligibility, submitMovieVibe } from "../lib/reviews";

function renderVibe() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter><CinePassVibe movieId="42" /></MemoryRouter>
    </QueryClientProvider>
  );
}

const emptySummary = {
  movieId: 42,
  totalVotes: 0,
  myVerdict: null,
  breakdown: [
    { verdict: "SKIP", votes: 0, percentage: 0 },
    { verdict: "TIMEPASS", votes: 0, percentage: 0 },
    { verdict: "GO_FOR_IT", votes: 0, percentage: 0 },
    { verdict: "PERFECTION", votes: 0, percentage: 0 },
  ],
};

describe("CinePass Vibe", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    authState.isAuthenticated = true;
    authState.user = { id: 11 };
    getMovieVibe.mockResolvedValue(emptySummary);
    getReviewEligibility.mockResolvedValue([{
      bookingId: 7,
      theatreName: "CinePass Central",
      showTime: "2026-12-01T18:00:00",
    }]);
    submitMovieVibe.mockResolvedValue({
      ...emptySummary,
      totalVotes: 1,
      myVerdict: "GO_FOR_IT",
      breakdown: [
        { verdict: "SKIP", votes: 0, percentage: 0 },
        { verdict: "TIMEPASS", votes: 0, percentage: 0 },
        { verdict: "GO_FOR_IT", votes: 1, percentage: 100 },
        { verdict: "PERFECTION", votes: 0, percentage: 0 },
      ],
    });
  });

  afterEach(() => vi.restoreAllMocks());

  it("shows public audience verdict distribution to signed-out visitors", async () => {
    authState.isAuthenticated = false;
    renderVibe();

    expect(await screen.findByText("CinePass Vibe")).toBeInTheDocument();
    expect(await screen.findByText("Audience Vibe Distribution")).toBeInTheDocument();
    expect(screen.getByText("0", { selector: "p" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Sign in to vote" })).toBeInTheDocument();
    expect(getMovieVibe).toHaveBeenCalledWith("42");
    expect(getReviewEligibility).not.toHaveBeenCalled();
  });

  it("lets an eligible customer submit a verdict", async () => {
    const user = userEvent.setup();
    const updatedSummary = {
      ...emptySummary,
      totalVotes: 1,
      myVerdict: "GO_FOR_IT",
      breakdown: [
        { verdict: "SKIP", votes: 0, percentage: 0 },
        { verdict: "TIMEPASS", votes: 0, percentage: 0 },
        { verdict: "GO_FOR_IT", votes: 1, percentage: 100 },
        { verdict: "PERFECTION", votes: 0, percentage: 0 },
      ],
    };
    getMovieVibe.mockResolvedValueOnce(emptySummary).mockResolvedValue(updatedSummary);
    submitMovieVibe.mockResolvedValue(updatedSummary);
    renderVibe();

    await user.click(await screen.findByRole("button", { name: /Go for it/i }));
    const reviewBox = await screen.findByRole("textbox", { name: /Your review \(optional\)/i });
    await user.type(reviewBox, "Worth watching on the big screen.");
    await user.click(screen.getByRole("button", { name: /Submit verdict & review/i }));
    await waitFor(() => expect(submitMovieVibe).toHaveBeenCalledWith("42", {
      verdict: "GO_FOR_IT",
      bookingId: 7,
      reviewText: "Worth watching on the big screen.",
    }));
    expect(await screen.findByText("100%")).toBeInTheDocument();
  });

  it("allows an eligible customer to submit a verdict without writing a review", async () => {
    const user = userEvent.setup();
    renderVibe();

    await user.click(await screen.findByRole("button", { name: /Timepass/i }));
    expect(await screen.findByText(/Writing a review is optional/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Submit verdict" })).toBeEnabled();
    await user.click(screen.getByRole("button", { name: "Submit verdict" }));

    await waitFor(() => expect(submitMovieVibe).toHaveBeenCalledWith("42", {
      verdict: "TIMEPASS",
      bookingId: 7,
      reviewText: "",
    }));
  });

  it("does not offer voting when no completed eligible booking exists", async () => {
    getReviewEligibility.mockResolvedValue([]);
    renderVibe();

    const goForIt = await screen.findByRole("button", { name: /Go for it/i });
    expect(goForIt).toBeEnabled();
    await userEvent.setup().click(goForIt);
    expect(await screen.findByText(/You haven’t booked a ticket for this movie yet, or your show hasn’t ended/i)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Save verdict & review/i })).not.toBeInTheDocument();
    expect(submitMovieVibe).not.toHaveBeenCalled();
  });
});
