import React from "react";
import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";

import RecommendationCarousel from "../components/RecommendationCarousel";

const MOVIE = {
  id: 2,
  title: "Inception",
  posterUrl: "/inception.jpg",
  rating: 8.8,
  releaseDate: "2010-07-15",
  genre: "Action, Sci-Fi",
  language: "English",
  reason: "Matches your favourite genre: Action",
};

function renderCarousel(props = {}) {
  return render(
    <MemoryRouter>
      <RecommendationCarousel
        id="test-row"
        title="Recommended For You"
        subtitle="Built from your taste."
        {...props}
      />
    </MemoryRouter>
  );
}

describe("Recommendation carousel", () => {
  it("renders movie cards with the backend explanation", () => {
    renderCarousel({ items: [MOVIE] });

    expect(
      screen.getByRole("heading", { name: "Recommended For You" })
    ).toBeInTheDocument();

    expect(
      screen.getByText("Matches your favourite genre: Action")
    ).toBeInTheDocument();

    expect(
      screen.getByRole("link", { name: /inception/i })
    ).toHaveAttribute("href", "/movie/2");
  });

  it("hides an empty row by default", () => {
    const { container } = renderCarousel({ items: [] });

    expect(container).toBeEmptyDOMElement();
  });

  it("can show an explicit empty state", () => {
    renderCarousel({
      items: [],
      showEmpty: true,
      emptyText: "No recommendations available right now.",
    });

    expect(
      screen.getByText("No recommendations available right now.")
    ).toBeInTheDocument();
  });

  it("shows a loading skeleton while the row is fetching", () => {
    renderCarousel({ isLoading: true });

    expect(screen.getByRole("status")).toBeInTheDocument();
    expect(
      screen.getByText("Loading recommendations")
    ).toBeInTheDocument();
  });
});
