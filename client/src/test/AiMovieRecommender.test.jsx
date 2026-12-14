import React from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import AiMovieRecommender from "../pages/AiMovieRecommender";
import { AuthProvider } from "../context/AuthContext";

vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal();
  return {
    ...actual,
    getRecommendationHome: vi.fn(),
    updateRecommendationPreferences: vi.fn(),
  };
});

import { getRecommendationHome, updateRecommendationPreferences } from "../lib/api";

const payload = () => ({
  personalized: true,
  hasHistory: true,
  hasPreferences: false,
  preferences: {
    genres: [],
    languages: [],
    options: {
      genres: [{ name: "Action", count: 3 }, { name: "Comedy", count: 2 }],
      languages: ["te", "en"],
    },
  },
  sections: [
    {
      key: "for-you",
      title: "Recommended For You",
      subtitle: "Built from your viewing activity.",
      items: [{
        id: 42,
        title: "The Action Pick",
        posterUrl: "/action.jpg",
        rating: 8.1,
        genre: "Action",
        language: "te",
        reason: "Matches your favourite genre: Action",
      }],
    },
    {
      key: "trending",
      title: "Trending For You",
      subtitle: "Popular with CinePass viewers.",
      items: [],
    },
  ],
});

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <AuthProvider>
          <AiMovieRecommender />
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("AI Movie Recommender page", () => {
  beforeEach(() => {
    localStorage.clear();
    localStorage.setItem("cinepassToken", "test-token");
    localStorage.setItem("cinepassUser", JSON.stringify({
      id: 19, name: "Recommendation Viewer", email: "viewer@example.com", role: "USER",
    }));
    getRecommendationHome.mockReset();
    getRecommendationHome.mockResolvedValue(payload());
    updateRecommendationPreferences.mockReset();
    updateRecommendationPreferences.mockResolvedValue(payload().preferences);
  });

  it("renders explainable personalized picks and keeps manual genre/language controls", async () => {
    renderPage();

    expect(await screen.findByRole("heading", { name: "AI Movie Recommender" })).toBeInTheDocument();
    expect(screen.getByText(/Personalized movie recommendations based on your genres, languages and watch history/i)).toBeInTheDocument();
    expect(await screen.findByRole("heading", { name: "Recommended For You" })).toBeInTheDocument();
    expect(screen.getByText("Matches your favourite genre: Action")).toBeInTheDocument();
    expect(screen.getByText("Your movie taste")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Action/ })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Telugu/ })).toBeInTheDocument();
  });

  it("refreshes recommendations when the user requests new picks", async () => {
    const user = userEvent.setup();
    renderPage();

    await screen.findByRole("heading", { name: "AI Movie Recommender" });
    await user.click(screen.getByRole("button", { name: /Generate my recommendations/i }));

    await waitFor(() => expect(getRecommendationHome).toHaveBeenCalledTimes(2));
    expect(await screen.findByRole("button", { name: /Refresh recommendations/i })).toBeInTheDocument();
  });

  it("shows a useful empty state when the catalogue has no matching picks", async () => {
    getRecommendationHome.mockResolvedValue({
      ...payload(),
      hasHistory: false,
      sections: [],
    });

    renderPage();

    expect(await screen.findByText("Your next favourite is waiting")).toBeInTheDocument();
  });
});
