import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import SeatLayout from "../pages/SeatLayout";
import { AuthProvider } from "../context/AuthContext";
import { LocationProvider } from "../lib/LocationContext";

vi.mock("../lib/api", async () => {
  const actual = await vi.importActual("../lib/api");
  return {
    ...actual,
    getShow: vi.fn(),
    getSeats: vi.fn(),
    getShowAvailability: vi.fn(),
    getRewardSummary: vi.fn(),
    previewReward: vi.fn(),
    apiFetch: vi.fn(),
  };
});

import {
  getShow,
  getSeats,
  getShowAvailability,
  getRewardSummary,
  previewReward,
  apiFetch,
} from "../lib/api";

const SHOW = {
  id: 1,
  movie: { title: "Test Movie" },
  theatre: { name: "PVR" },
  showDate: "2026-11-20",
  showTime: "19:30:00",
  ticketPrice: 250,
};

const SEATS = [
  { id: 1, seatNumber: "A1", booked: false },
  { id: 2, seatNumber: "A2", booked: false },
];

function setupMocks() {
  getShow.mockResolvedValue(SHOW);
  getSeats.mockResolvedValue(SEATS);
  getShowAvailability.mockResolvedValue({ bookable: true, availableSeats: 2 });
  getRewardSummary.mockResolvedValue({ availablePoints: 100, pointsPerRupee: 10 });
  previewReward.mockResolvedValue({
    valid: true,
    pointsDiscount: 10,
    couponDiscount: 0,
    payableAmount: 490,
    message: "OK",
  });
  apiFetch.mockResolvedValue({});
}

function renderSeatLayout(authenticated = true) {
  if (authenticated) {
    localStorage.setItem("cinepassToken", "test-token");
    localStorage.setItem(
      "cinepassUser",
      JSON.stringify({ id: 7, name: "Tester", email: "t@e.com", role: "USER" })
    );
  } else {
    localStorage.clear();
  }

  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={["/show/1"]}>
        <AuthProvider>
          <LocationProvider>
            <Routes>
              <Route path="/show/:id" element={<SeatLayout />} />
            </Routes>
          </LocationProvider>
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

async function selectSeat() {
  const seatBtn = await screen.findByRole("button", { name: /A1/i });
  await userEvent.setup().click(seatBtn);
}

describe("SeatLayout rewards", () => {
  beforeEach(() => {
    localStorage.clear();
    setupMocks();
  });

  it("loads reward balance for authenticated user", async () => {
    renderSeatLayout(true);
    expect(await screen.findByText(/Available: 100 pts/i)).toBeInTheDocument();
  });

  it("shows invalid coupon feedback", async () => {
    previewReward.mockResolvedValue({ valid: false, message: "Coupon has expired" });
    renderSeatLayout(true);
    await selectSeat();
    const user = userEvent.setup();
    const couponInput = await screen.findByPlaceholderText("Coupon code");
    await user.type(couponInput, "EXPIRED");
    await waitFor(() => {
      expect(screen.getByText("Coupon has expired")).toBeInTheDocument();
    });
  });

  it("shows insufficient points feedback", async () => {
    previewReward.mockResolvedValue({ valid: false, message: "Insufficient points" });
    renderSeatLayout(true);
    await selectSeat();
    const user = userEvent.setup();
    const pointsInput = await screen.findByPlaceholderText("Points to use");
    await user.type(pointsInput, "9999");
    await waitFor(() => {
      expect(screen.getByText("Insufficient points")).toBeInTheDocument();
    });
  });

  it("displays backend-calculated payable amount", async () => {
    renderSeatLayout(true);
    await selectSeat();
    const user = userEvent.setup();
    const pointsInput = await screen.findByPlaceholderText("Points to use");
    await user.type(pointsInput, "100");
    await waitFor(() => {
      expect(screen.getByText(/Payable:/i)).toBeInTheDocument();
    });
  });

  it("does not show rewards panel for unauthenticated users", async () => {
    renderSeatLayout(false);
    await screen.findByText(/Select your seats/i);
    expect(screen.queryByText(/Available:/i)).not.toBeInTheDocument();
  });
});
