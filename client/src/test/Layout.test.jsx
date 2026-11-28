import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import { isAuthRoute } from "../lib/routeVisibility";
import BrandLogo from "../components/BrandLogo";
import AuthFooter from "../components/AuthFooter";
import AuthLayout from "../components/AuthLayout";
import App from "../App";
import { AuthProvider } from "../context/AuthContext";
import { ThemeProvider } from "../context/ThemeContext";

vi.mock("../pages/Login", () => ({ default: () => <div>Login page</div> }));
vi.mock("../pages/Signup", () => ({ default: () => <div>Signup page</div> }));
vi.mock("../pages/Home", () => ({ default: () => <div>Home page</div> }));
vi.mock("../pages/Support", () => ({ default: () => <div>Support page</div> }));

function renderApp(path) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <ThemeProvider>
          <MemoryRouter initialEntries={[path]}>
            <App />
          </MemoryRouter>
        </ThemeProvider>
      </AuthProvider>
    </QueryClientProvider>
  );
}

describe("authentication route visibility", () => {
  beforeEach(() => {
    localStorage.clear();
    localStorage.setItem("cinepassToken", "test-token");
    localStorage.setItem(
      "cinepassUser",
      JSON.stringify({ id: 1, name: "Tester", email: "tester@example.com", role: "USER" })
    );
    vi.spyOn(globalThis, "fetch").mockResolvedValue({
      ok: true,
      status: 200,
      headers: new Headers({ "content-type": "application/json" }),
      json: async () => [],
      text: async () => "",
    });
  });

  it("matches only explicit authentication paths", () => {
    expect(isAuthRoute("/login")).toBe(true);
    expect(isAuthRoute("/signup")).toBe(true);
    expect(isAuthRoute("/forgot-password")).toBe(true);
    expect(isAuthRoute("/reset-password")).toBe(true);
    expect(isAuthRoute("/oauth2/success")).toBe(true);
    expect(isAuthRoute("/auth/callback")).toBe(true);

    expect(isAuthRoute("/support")).toBe(false);
    expect(isAuthRoute("/login-help")).toBe(false);
    expect(isAuthRoute("/movies")).toBe(false);
    expect(isAuthRoute("/rewards")).toBe(false);
  });

  it("does not render the global navbar or chatbot on login", async () => {
    renderApp("/login");
    expect(await screen.findByText("Login page")).toBeInTheDocument();
    expect(screen.queryByTestId("global-navbar")).not.toBeInTheDocument();
    expect(screen.queryByTestId("ai-chatbot")).not.toBeInTheDocument();
    expect(screen.getByTestId("auth-navbar")).toBeInTheDocument();
    expect(screen.getByTestId("auth-footer")).toBeInTheDocument();
    expect(document.querySelector(".cine-page")).toBeNull();
  });

  it("does not render the global navbar or chatbot on signup", async () => {
    renderApp("/signup");
    expect(await screen.findByText("Signup page")).toBeInTheDocument();
    expect(screen.queryByTestId("global-navbar")).not.toBeInTheDocument();
    expect(screen.queryByTestId("ai-chatbot")).not.toBeInTheDocument();
    expect(screen.getByTestId("auth-footer")).toBeInTheDocument();
  });

  it("keeps the navbar and chatbot on customer pages including Support", async () => {
    renderApp("/support");
    expect(await screen.findByText("Support page")).toBeInTheDocument();
    expect(screen.getByTestId("global-navbar")).toBeInTheDocument();
    expect(screen.getByTestId("ai-chatbot")).toBeInTheDocument();
    expect(screen.queryByTestId("auth-footer")).not.toBeInTheDocument();
  });
});

describe("shared authentication layout pieces", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("renders one animated framed logo across all variants", () => {
    const { container, unmount } = render(
      <MemoryRouter>
        <BrandLogo variant="auth" />
      </MemoryRouter>
    );

    const frame = screen.getByTestId("brand-logo-frame");
    expect(frame).toHaveClass("cine-logo-frame");
    expect(frame).toHaveAttribute("data-variant", "auth");
    const image = container.querySelector("img");
    expect(image).toHaveAttribute("src", "/assets/srh-cinepass-logo.png");
    expect(image.className).toContain("object-contain");
    expect(container.querySelector(".cine-logo-sweep")).toBeInTheDocument();
    unmount();

    ["navbar", "footer", "admin", "ticket"].forEach((variant) => {
      const result = render(
        <MemoryRouter>
          <BrandLogo variant={variant} />
        </MemoryRouter>
      );
      expect(result.getByTestId("brand-logo-frame")).toHaveClass("cine-logo-frame");
      result.unmount();
    });
  });

  it("renders the compact footer links", () => {
    render(
      <MemoryRouter>
        <AuthFooter />
      </MemoryRouter>
    );

    expect(screen.getByText(/© .* SRH CinePass/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Privacy Policy" })).toHaveAttribute("href", "/privacy");
    expect(screen.getByRole("link", { name: "Terms and Conditions" })).toHaveAttribute("href", "/terms");
    expect(screen.getByRole("link", { name: /Customer Support/ })).toHaveAttribute("href", "/support");
  });

  it("wraps auth content in a single in-flow navigation bar", () => {
    render(
      <ThemeProvider>
        <MemoryRouter>
          <AuthLayout mode="signup">
            <div>Auth content</div>
          </AuthLayout>
        </MemoryRouter>
      </ThemeProvider>
    );

    expect(screen.getByText("Auth content")).toBeInTheDocument();
    expect(screen.getByTestId("auth-navbar")).toBeInTheDocument();
    expect(screen.queryByTestId("global-navbar")).not.toBeInTheDocument();
    expect(screen.getByTestId("auth-footer")).toBeInTheDocument();
  });
});
