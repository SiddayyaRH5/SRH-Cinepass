import React from "react";
import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";

import AuthExperience from "../components/AuthExperience";

const SLIDES = [
  "Welcome back to CinePass.",
  "Continue your movie journey.",
  "Your next favourite movie awaits.",
];

function renderExperience() {
  return render(
    <MemoryRouter>
      <AuthExperience slides={SLIDES}>
        <form aria-label="test login form">
          <button type="submit">Submit</button>
        </form>
      </AuthExperience>
    </MemoryRouter>
  );
}

describe("premium authentication experience", () => {
  it("renders the animated cinematic brand column", () => {
    renderExperience();

    expect(screen.getByTestId("auth-brand-panel")).toBeInTheDocument();
    expect(screen.getByTestId("brand-logo-frame")).toHaveAttribute("data-variant", "auth");

    const slides = screen.getAllByText((text) => SLIDES.includes(text));
    expect(slides).toHaveLength(3);

    const marqueeGroups = document.querySelectorAll(".cine-auth-marquee__group");
    expect(marqueeGroups).toHaveLength(2);
    expect(marqueeGroups[0].textContent).toBe(marqueeGroups[1].textContent);
    expect(marqueeGroups[0].textContent).toContain("MOVIES");
    expect(marqueeGroups[0].textContent).toContain("REWARDS");
  });

  it("uses shared sizing for both columns", () => {
    renderExperience();

    const panel = screen.getByTestId("auth-brand-panel");
    const card = screen.getByTestId("auth-form-card");
    expect(panel).toHaveClass("cine-auth-column");
    expect(card).toHaveClass("cine-auth-column");
    expect(screen.getByTestId("auth-form-card").parentElement).toHaveClass("cine-auth-layout");
  });

  it("renders layered CSS-only cinematic decorations", () => {
    renderExperience();

    expect(document.querySelector(".cine-auth-grid3d")).toBeInTheDocument();
    expect(document.querySelector(".cine-auth-scan")).toBeInTheDocument();
    expect(document.querySelectorAll(".cine-auth-line")).toHaveLength(3);
    expect(document.querySelectorAll(".cine-auth-laser")).toHaveLength(2);
    expect(document.querySelectorAll(".cine-auth-node")).toHaveLength(2);
    expect(screen.getByTestId("auth-particles").children).toHaveLength(16);
  });

  it("renders a visible 3D showcase with recognizable cinema props", () => {
    renderExperience();

    const showcase = screen.getByTestId("auth-3d-showcase");
    expect(showcase).toBeInTheDocument();
    expect(showcase.querySelectorAll(".cine-auth-prop")).toHaveLength(9);
    expect(showcase.querySelector(".cine-auth-prop--ticket")).toBeInTheDocument();
    expect(showcase.querySelector(".cine-auth-prop--reel")).toBeInTheDocument();
    expect(showcase.querySelector(".cine-auth-prop--reel i")).toBeInTheDocument();
    expect(showcase.querySelectorAll(".cine-auth-prop--strip")).toHaveLength(2);
    expect(showcase.querySelectorAll(".cine-auth-prop--cube")).toHaveLength(2);
  });

  it("uses compact content flow without a flex spacer", () => {
    renderExperience();

    const panel = screen.getByTestId("auth-brand-panel");
    expect(panel.querySelector(".cine-auth-spacer")).toBeNull();
    expect(panel.querySelector(".cine-auth-showcase")).toBeInTheDocument();
  });

  it("shows four feature highlights without invented statistics", () => {
    renderExperience();

    const features = screen.getByTestId("auth-features");
    expect(features.children).toHaveLength(4);
    expect(screen.getByText("Secure booking")).toBeInTheDocument();
    expect(screen.getByText("Digital tickets")).toBeInTheDocument();
    expect(screen.getByText("Rewards & offers")).toBeInTheDocument();
    expect(features.textContent).not.toMatch(/\d+\s*(customers|users|rating|reviews)/i);
  });

  it("keeps the form in its own premium card", () => {
    renderExperience();

    const card = screen.getByTestId("auth-form-card");
    expect(card).toContainElement(screen.getByRole("form", { name: "test login form" }));
    expect(card).toHaveClass("backdrop-blur-xl");
  });
});
