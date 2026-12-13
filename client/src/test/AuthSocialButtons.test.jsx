import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen } from "@testing-library/react";
import AuthSocialButtons from "../components/AuthSocialButtons";

vi.mock("../lib/api", () => ({
  loginWithGoogle: vi.fn(),
}));

describe("AuthSocialButtons", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    delete window.google;
  });

  it("shows Google only and does not render Apple when Google is not configured", async () => {
    const onAuthError = vi.fn();
    const onAuthSuccess = vi.fn();

    render(<AuthSocialButtons onAuthError={onAuthError} onAuthSuccess={onAuthSuccess} />);

    const google = screen.getByRole("button", { name: /continue with google/i });
    expect(google).toBeDisabled();
    expect(screen.queryByRole("button", { name: /apple/i })).not.toBeInTheDocument();
    expect(screen.getByText(/google sign-in will appear/i)).toBeInTheDocument();
    expect(onAuthSuccess).not.toHaveBeenCalled();
  });
});
