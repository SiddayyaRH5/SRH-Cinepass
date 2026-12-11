import React from "react";
import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import AuthExperience from "../components/AuthExperience";
import AuthLayout from "../components/AuthLayout";
import { AuthProvider } from "../context/AuthContext";
import { ThemeProvider } from "../context/ThemeContext";
import Login from "../pages/Login";
import Signup from "../pages/Signup";

const SLIDES = ["Welcome back to CinePass.", "Continue your movie journey."];

function renderPage(component) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <ThemeProvider>
          <MemoryRouter>
            <AuthLayout mode="login">
              {component}
            </AuthLayout>
          </MemoryRouter>
        </ThemeProvider>
      </AuthProvider>
    </QueryClientProvider>
  );
}

describe("responsive authentication layout", () => {
  it("uses a stacked grid that becomes two columns at lg", () => {
    renderPage(
      <AuthExperience slides={SLIDES}>
        <form aria-label="test form"><button type="submit">Submit</button></form>
      </AuthExperience>
    );

    const layout = document.querySelector(".cine-auth-layout");
    expect(layout).toHaveClass("grid-cols-1");
    expect(layout).toHaveClass("lg:grid-cols-[minmax(0,1fr)_minmax(0,0.95fr)]");
    expect(layout).toHaveClass("min-w-0");

    const card = screen.getByTestId("auth-form-card");
    expect(card).toHaveClass("min-w-0");
    expect(screen.getByTestId("auth-brand-panel")).toHaveClass("min-w-0");
  });

  it("keeps feature cards in two columns on phones", () => {
    renderPage(
      <AuthExperience slides={SLIDES}>
        <form aria-label="test form"><button type="submit">Submit</button></form>
      </AuthExperience>
    );

    const features = screen.getByTestId("auth-features");
    expect(features).toHaveClass("grid-cols-2");
    expect(features).not.toHaveClass("grid-cols-1");
    const titles = features.querySelectorAll(".block.font-medium");
    expect(Array.from(titles).every((el) => !el.classList.contains("truncate"))).toBe(true);
  });

  it("keeps login inputs readable on iOS and password toggle touchable", () => {
    renderPage(<Login />);

    const email = document.getElementById("login-email");
    const password = document.getElementById("login-password");
    expect(email).toHaveClass("text-base");
    expect(email).toHaveClass("sm:text-sm");
    expect(password).toHaveClass("text-base");
    expect(password).toHaveClass("pr-14");

    const toggle = screen.getByRole("button", { name: "Show password" });
    expect(toggle).toHaveClass("h-11");
    expect(toggle).toHaveClass("w-11");
  });

  it("keeps signup fields, role selection and toggle touchable", () => {
    renderPage(<Signup />);

    expect(document.getElementById("signup-name")).toHaveClass("text-base");
    expect(document.getElementById("signup-email")).toHaveClass("text-base");
    expect(document.getElementById("signup-password")).toHaveClass("pr-14");

    expect(screen.getByRole("button", { name: /Movie User/ })).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByRole("button", { name: /Theatre Owner/ })).toHaveAttribute("aria-pressed", "false");
    expect(screen.getByRole("button", { name: "Show password" })).toHaveClass("h-11");
  });

  it("keeps the compact footer links available", () => {
    renderPage(<Signup />);

    expect(screen.getByTestId("auth-footer")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Privacy Policy" })).toHaveAttribute("href", "/privacy");
    expect(screen.getByRole("link", { name: "Terms and Conditions" })).toHaveAttribute("href", "/terms");
    expect(screen.getByRole("link", { name: /Customer Support/ })).toHaveAttribute("href", "/support");
  });
});
