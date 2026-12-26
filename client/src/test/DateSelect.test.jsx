import React from "react";
import { describe, expect, it, vi, afterEach } from "vitest";
import { render, screen, cleanup } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";

import DateSelect from "../components/DateSelect";

vi.mock("react-hot-toast", () => ({
  default: { error: vi.fn() },
}));

describe("DateSelect timezone safety", () => {
  afterEach(() => {
    cleanup();
  });

  it("displays the exact calendar day and month for ISO date strings without timezone shift", () => {
    render(
      <MemoryRouter initialEntries={["/movies/1"]}>
        <Routes>
          <Route
            path="/movies/:id"
            element={
              <DateSelect
                id="1"
                dateTime={{
                  "2026-12-26": [],
                  "2027-01-01": [],
                }}
              />
            }
          />
        </Routes>
      </MemoryRouter>
    );

    expect(screen.getByText("26")).toBeInTheDocument();
    expect(screen.getByText("Dec")).toBeInTheDocument();
    expect(screen.getByText("1")).toBeInTheDocument();
    expect(screen.getByText("Jan")).toBeInTheDocument();
  });

  it("navigates with the selected ISO date key when Book Now is clicked", async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter initialEntries={["/movies/42"]}>
        <Routes>
          <Route
            path="/movies/:id"
            element={
              <DateSelect
                id="42"
                dateTime={{
                  "2026-12-27": [],
                }}
              />
            }
          />
          <Route
            path="/movies/:id/:date"
            element={<div data-testid="selected-route">Selected date route</div>}
          />
        </Routes>
      </MemoryRouter>
    );

    await user.click(screen.getByRole("button", { name: /27/i }));
    await user.click(screen.getByRole("button", { name: /Book Now/i }));

    expect(screen.getByTestId("selected-route")).toBeInTheDocument();
  });
});
