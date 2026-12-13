import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import AuthSocialButtons from "../components/AuthSocialButtons";

vi.mock("../lib/api", () => ({
  loginWithGoogle: vi.fn(),
}));

describe("AuthSocialButtons", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    delete window.google;
    delete window.AppleID;
  });

  it("keeps Google unavailable when it is not configured", async () => {
    const onAuthError = vi.fn();
    const onAuthSuccess = vi.fn();

    render(<AuthSocialButtons onAuthError={onAuthError} onAuthSuccess={onAuthSuccess} />);

    const google = screen.getByRole("button", { name: /continue with google/i });
    expect(google.disabled).toBe(true);
    expect(screen.getByText(/google sign-in will appear/i)).toBeTruthy();
    expect(onAuthSuccess.mock.calls).toHaveLength(0);
  });

  it("shows the Apple button even though Apple sign-in is unavailable", () => {
    render(<AuthSocialButtons />);

    expect(
      screen.getByRole("button", { name: /continue with apple/i }).disabled
    ).toBe(false);
  });

  it("explains that Apple sign-in is unavailable and can be dismissed", async () => {
    const user = userEvent.setup();
    render(<AuthSocialButtons />);

    await user.click(screen.getByRole("button", { name: /continue with apple/i }));

    const dialog = screen.getByRole("dialog", { name: "Apple Sign In Unavailable" });
    expect(dialog.textContent).toMatch(/apple login is temporarily unavailable/i);
    expect(dialog.textContent).toMatch(/please use google or email login/i);

    // Never a fake spinner or authentication attempt.
    expect(screen.queryByText(/connecting/i)).toBeNull();

    await user.click(screen.getByRole("button", { name: /got it/i }));
    expect(screen.queryByRole("dialog")).toBeNull();
  });

  it("closes the Apple message with the Escape key", async () => {
    const user = userEvent.setup();
    render(<AuthSocialButtons />);

    await user.click(screen.getByRole("button", { name: /continue with apple/i }));
    expect(screen.getByRole("dialog")).toBeTruthy();

    await user.keyboard("{Escape}");
    expect(screen.queryByRole("dialog")).toBeNull();
  });

  it("never initializes Apple JS or calls an Apple auth API", async () => {
    const user = userEvent.setup();
    const appleScript = vi.spyOn(document.head, "appendChild");
    render(<AuthSocialButtons />);

    await user.click(screen.getByRole("button", { name: /continue with apple/i }));
    await user.click(screen.getByRole("button", { name: /got it/i }));

    expect(window.AppleID).toBeUndefined();
    const appleLoads = appleScript.mock.calls.filter(([node]) =>
      String(node?.src || "").includes("apple")
    );
    expect(appleLoads).toHaveLength(0);
    appleScript.mockRestore();
  });
});
