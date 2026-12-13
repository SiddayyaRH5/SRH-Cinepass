import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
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

  it("lays Google and Apple out in two equal-width columns with equal height", () => {
    render(<AuthSocialButtons />);

    const google = screen.getByRole("button", { name: /continue with google/i });
    const apple = screen.getByRole("button", { name: /continue with apple/i });
    const row = apple.parentElement;

    expect(row.style.gridTemplateColumns).toBe("repeat(2, minmax(0, 1fr))");
    expect(google.style.width).toBe("100%");
    expect(apple.style.width).toBe("100%");
    expect(google.style.minHeight).toBe(apple.style.minHeight);
  });

  it("resizes the GIS button with its column and never duplicates it", async () => {
    vi.stubEnv("VITE_GOOGLE_CLIENT_ID", "test-client.apps.googleusercontent.com");

    const widths = [];
    const renderButton = vi.fn((host, options) => {
      widths.push(options.width);
      host.innerHTML = '<div data-testid="gis-button"></div>';
    });
    window.google = {
      accounts: { id: { initialize: vi.fn(), renderButton, prompt: vi.fn() } },
    };

    let resizeCallback;
    const originalResizeObserver = globalThis.ResizeObserver;
    globalThis.ResizeObserver = class {
      constructor(callback) { resizeCallback = callback; }
      observe() {}
      disconnect() {}
    };

    try {
      const { container } = render(<AuthSocialButtons />);
      await waitFor(() => expect(renderButton).toHaveBeenCalledTimes(1));

      const host = container.querySelector(".cine-auth-social-btn-wrap > div");
      Object.defineProperty(host, "offsetWidth", { value: 320, configurable: true });
      resizeCallback();

      await waitFor(() => expect(renderButton).toHaveBeenCalledTimes(2));
      expect(widths[0]).toBe(200);
      expect(widths[1]).toBe(320);
      expect(container.querySelectorAll('[data-testid="gis-button"]')).toHaveLength(1);
    } finally {
      globalThis.ResizeObserver = originalResizeObserver;
      vi.unstubAllEnvs();
    }
  });
});