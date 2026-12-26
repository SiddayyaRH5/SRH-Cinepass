import { describe, expect, it } from "vitest";
import { localDateISO } from "../lib/formatters";

describe("localDateISO", () => {
  it("uses the local calendar date rather than the previous UTC date", () => {
    const justAfterLocalMidnight = new Date(2026, 11, 26, 0, 15, 0);
    expect(localDateISO(justAfterLocalMidnight)).toBe("2026-12-26");
  });

  it("pads month and day values", () => {
    const earlyYearDate = new Date(2026, 0, 5, 12, 0, 0);
    expect(localDateISO(earlyYearDate)).toBe("2026-01-05");
  });
});
