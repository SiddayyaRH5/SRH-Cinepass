import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { apiFetch } from "../lib/api";

function mockResponse(status, body) {
  return {
    status,
    ok: status >= 200 && status < 300,
    headers: {
      get: (name) =>
        String(name).toLowerCase() === "content-type"
          ? "application/json"
          : null,
    },
    json: async () => body,
  };
}

describe("apiFetch authentication handling", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
    localStorage.clear();
  });

  it("attaches the stored bearer token", async () => {
    localStorage.setItem("cinepassToken", "token-123");
    const fetchMock = vi.fn().mockResolvedValue(mockResponse(200, { ok: true }));
    vi.stubGlobal("fetch", fetchMock);

    await apiFetch("/api/admin/automation/config");

    const [, options] = fetchMock.mock.calls[0];
    expect(options.headers.get("Authorization")).toBe("Bearer token-123");
  });

  it("clears a stale token after an authenticated 401", async () => {
    localStorage.setItem("cinepassToken", "expired-token");
    localStorage.setItem("cinepassUser", JSON.stringify({ role: "ADMIN" }));
    const listener = vi.fn();
    window.addEventListener("cinepass-auth", listener);
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValue(
          mockResponse(401, { message: "Authentication required" })
        )
    );

    await expect(apiFetch("/api/admin/automation/runs")).rejects.toThrow(
      "Authentication required"
    );

    expect(localStorage.getItem("cinepassToken")).toBeNull();
    expect(localStorage.getItem("cinepassUser")).toBeNull();
    expect(listener).toHaveBeenCalledTimes(1);
    window.removeEventListener("cinepass-auth", listener);
  });

  it("does not clear a valid session on a failed login attempt", async () => {
    localStorage.setItem("cinepassToken", "still-valid");
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValue(mockResponse(401, { message: "Invalid credentials" }))
    );

    await expect(
      apiFetch("/api/auth/login", { method: "POST", body: "{}" })
    ).rejects.toThrow("Invalid credentials");
    expect(localStorage.getItem("cinepassToken")).toBe("still-valid");
  });
});
