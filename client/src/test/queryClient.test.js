import { describe, expect, it } from "vitest";

import { shouldRetry } from "../lib/queryClient";

const withStatus = (status) => Object.assign(new Error(`HTTP ${status}`), { status });

describe("query retry policy", () => {
  it("never retries client errors such as 401 or 403", () => {
    for (const status of [400, 401, 403, 404, 409, 429]) {
      expect(shouldRetry(0, withStatus(status))).toBe(false);
    }
  });

  it("retries network and server failures once", () => {
    expect(shouldRetry(0, new TypeError("Failed to fetch"))).toBe(true);
    expect(shouldRetry(0, withStatus(500))).toBe(true);
    expect(shouldRetry(0, withStatus(503))).toBe(true);
    expect(shouldRetry(1, withStatus(500))).toBe(false);
  });
});
