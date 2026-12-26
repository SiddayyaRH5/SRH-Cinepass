import React from "react";
import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";

import ErrorBoundary from "../components/ErrorBoundary.jsx";

describe("ErrorBoundary", () => {
  it("shows a safe fallback UI and recovers on Try again", () => {
    const consoleSpy = vi.spyOn(console, "error").mockImplementation(() => {});
    let shouldThrow = true;

    function FlakyView() {
      if (shouldThrow) {
        throw new Error("internal database detail");
      }
      return <div>Recovered content</div>;
    }

    render(
      <ErrorBoundary>
        <FlakyView />
      </ErrorBoundary>
    );

    expect(screen.getByRole("alert")).toBeInTheDocument();
    expect(screen.getByText("Something went wrong")).toBeInTheDocument();
    expect(screen.queryByText(/internal database detail/i)).not.toBeInTheDocument();

    shouldThrow = false;
    fireEvent.click(screen.getByRole("button", { name: /try again/i }));
    expect(screen.getByText("Recovered content")).toBeInTheDocument();

    consoleSpy.mockRestore();
  });
});
