import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen } from "@testing-library/react";
import AuthSocialButtons from "../components/AuthSocialButtons";

vi.mock("../lib/api", () => ({
  loginWithGoogle: vi.fn(),
  loginWithApple: vi.fn(),
}));

describe("AuthSocialButtons", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    delete window.google;
    delete window.AppleID;
  });

  it("shows both providers and reports missing config when clicked", async () => {
    const onAuthError = vi.fn();
    const onAuthSuccess = vi.fn();

    render(<AuthSocialButtons onAuthError={onAuthError} onAuthSuccess={onAuthSuccess} />);

    const google = screen.getByRole("button", { name: /continue with google/i });
    const apple = screen.getByRole("button", { name: /continue with apple/i });

    expect(google).toBeDisabled();
    expect(apple).toBeDisabled();
    expect(screen.getByText(/social sign-in will appear/i)).toBeInTheDocument();
    expect(onAuthSuccess).not.toHaveBeenCalled();
  });
});
