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
    getSeatRecommendations: vi.fn(),
    getSeatPreferences: vi.fn(),
    updateSeatPreferences: vi.fn(),
    apiFetch: vi.fn(),
  };
});

import {
  getShow,
  getSeats,
  getShowAvailability,
  getRewardSummary,
  previewReward,
  getSeatRecommendations,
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
  getSeatRecommendations.mockResolvedValue({
    recommendationType: "BEST_OVERVIEW",
    matchScore: 85,
    seats: [
      { seatId: 1, seatNumber: "S1", seatLabel: "A1", rowLabel: "A", columnNumber: 1, price: 250, category: "STANDARD" },
      { seatId: 2, seatNumber: "S2", seatLabel: "A2", rowLabel: "A", columnNumber: 2, price: 250, category: "STANDARD" },
    ],
    totalPrice: 500,
    currency: "INR",
    explanation: "These seats provide a balanced viewing experience. Total price: 500 INR for 2 seats.",
    matchingPreferences: [],
    limitations: ["Seat layout is estimated"],
    availabilityVersion: "1:2",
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

  it("shows mobile seat-map swipe guidance while keeping seats selectable", async () => {
    renderSeatLayout(true);

    expect(
      await screen.findByText(/Swipe left or right to view every seat/i)
    ).toBeInTheDocument();

    const user = userEvent.setup();
    const seat = await screen.findByRole("button", { name: /Seat A1, available/i });
    await user.click(seat);

    expect(screen.getByLabelText("Booking summary")).toHaveTextContent("A1");
  });

  it("selects and deselects an available seat while keeping the summary in sync", async () => {
    renderSeatLayout(true);
    const user = userEvent.setup();
    const seat = await screen.findByRole("button", { name: /Seat A1, available/i });

    await user.click(seat);
    expect(screen.getByLabelText("Booking summary")).toHaveTextContent("A1");
    expect(screen.getByText("1/5")).toBeInTheDocument();

    await user.click(seat);
    expect(screen.getByText("Choose up to 5 seats")).toBeInTheDocument();
    expect(screen.getByText("0/5")).toBeInTheDocument();
  });

  it("does not allow unavailable seats to be selected", async () => {
    getSeats.mockResolvedValue([
      { id: 1, seatNumber: "A1", booked: true },
      { id: 2, seatNumber: "A2", booked: true },
      { id: 3, seatNumber: "A3", booked: false },
    ]);
    renderSeatLayout(true);

    expect(await screen.findByRole("button", { name: /Seat A1, booked/i })).toBeDisabled();
    expect(screen.getByRole("button", { name: /Seat A2, booked/i })).toBeDisabled();

    const user = userEvent.setup();
    await user.click(screen.getByRole("button", { name: /Seat A3, available/i }));
    expect(screen.getByLabelText("Booking summary")).toHaveTextContent("A3");
  });

  it("highlights live available seats after a smart-seat request without selecting them", async () => {
    renderSeatLayout(true);
    const user = userEvent.setup();
    await user.click(await screen.findByRole("button", { name: "Find My Best Seats" }));

    expect(await screen.findByText(/These seats provide a balanced viewing experience/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Seat A1, available, AI recommended/i })).toHaveAttribute("aria-pressed", "false");
  });

  it("supports five-seat recommendations and selects every suggested seat", async () => {
    const fiveSeats = Array.from({ length: 5 }, (_, index) => ({
      id: index + 1,
      seatNumber: `S${index + 1}`,
      booked: false,
    }));
    getSeats.mockResolvedValue(fiveSeats);
    getShowAvailability.mockResolvedValue({ bookable: true, availableSeats: 5 });
    getSeatRecommendations.mockResolvedValue({
      recommendationType: "BEST_FOR_GROUPS",
      matchScore: 91,
      seats: fiveSeats.map((seat, index) => ({
        seatId: seat.id,
        seatNumber: seat.seatNumber,
        seatLabel: `A${index + 1}`,
        rowLabel: "A",
        columnNumber: index + 1,
        price: 250,
        category: "STANDARD",
      })),
      totalPrice: 1250,
      currency: "INR",
      explanation: "Five available seats in one row.",
      matchingPreferences: [],
      limitations: [],
      availabilityVersion: "1:5",
    });

    renderSeatLayout(true);
    const user = userEvent.setup();

    await user.click(await screen.findByRole("button", { name: "Find My Best Seats" }));
    await user.click(await screen.findByRole("button", { name: "5" }));
    await user.click(screen.getByRole("button", { name: /Refresh suggestions/i }));

    await waitFor(() => {
      expect(screen.getAllByRole("button", { name: /AI recommended/i })).toHaveLength(5);
    });

    await user.click(screen.getByRole("button", { name: /Select highlighted seats/i }));
    expect(screen.getByText("5/5")).toBeInTheDocument();
    expect(screen.getByLabelText("Booking summary")).toHaveTextContent("A1, A2, A3, A4, A5");
  });

  it("shows the real ticket price tier and disables payment with no seats", async () => {
    renderSeatLayout(true);

    expect(await screen.findByText("REGULAR")).toBeInTheDocument();
    const payButton = screen.getByRole("button", { name: /proceed to payment/i });
    expect(payButton).toBeDisabled();

    const user = userEvent.setup();
    await user.click(await screen.findByRole("button", { name: /Seat A1, available/i }));
    expect(payButton).toBeEnabled();
  });

  it("keeps the total in sync when multiple seats are selected and deselected", async () => {
    renderSeatLayout(true);
    const user = userEvent.setup();

    const first = await screen.findByRole("button", { name: /Seat A1, available/i });
    const second = screen.getByRole("button", { name: /Seat A2, available/i });

    await user.click(first);
    await user.click(second);
    expect(screen.getByText("2/5")).toBeInTheDocument();
    expect(screen.getByLabelText("Booking summary")).toHaveTextContent("A1, A2");

    await user.click(first);
    expect(screen.getByText("1/5")).toBeInTheDocument();
    expect(screen.getByLabelText("Booking summary")).toHaveTextContent("A2");
  });

  it("zooms the seat map without changing the current selection", async () => {
    renderSeatLayout(true);
    const user = userEvent.setup();

    await user.click(await screen.findByRole("button", { name: /Seat A1, available/i }));
    await user.click(screen.getByRole("button", { name: "Zoom in" }));

    expect(screen.getByRole("button", { name: /reset zoom, currently 110 percent/i })).toHaveTextContent("110%");
    expect(screen.getByRole("button", { name: /Seat A1, selected/i })).toHaveAttribute("aria-pressed", "true");
  });

  it("cycles through quick zoom presets without losing seat selection", async () => {
    renderSeatLayout(true);
    const user = userEvent.setup();

    await user.click(await screen.findByRole("button", { name: /Seat A1, available/i }));

    // Default 100% (Std) -> Close (130%)
    const presetBtn = screen.getByRole("button", { name: /quick zoom preset/i });
    expect(presetBtn).toHaveTextContent("Std");

    await user.click(presetBtn);
    expect(screen.getByRole("button", { name: /reset zoom, currently 130 percent/i })).toHaveTextContent("130%");
    expect(presetBtn).toHaveTextContent("Close");

    // Close (130%) -> Fit (60%)
    await user.click(presetBtn);
    expect(screen.getByRole("button", { name: /reset zoom, currently 60 percent/i })).toHaveTextContent("60%");
    expect(presetBtn).toHaveTextContent("Fit");

    // Fit (60%) -> Std (100%)
    await user.click(presetBtn);
    expect(screen.getByRole("button", { name: /reset zoom, currently 100 percent/i })).toHaveTextContent("100%");
    expect(presetBtn).toHaveTextContent("Std");

    expect(screen.getByRole("button", { name: /Seat A1, selected/i })).toHaveAttribute("aria-pressed", "true");
  });

  it("shows a success confirmation micro-interaction before opening the payment gateway", async () => {
    const openSpy = vi.fn();
    window.Razorpay = class MockRazorpay {
      constructor() {}
      on() {}
      open() {
        openSpy();
      }
    };

    apiFetch.mockResolvedValue({
      bookingId: 99,
      orderId: "order_test_99",
      keyId: "rzp_test_key",
      amount: 25000,
      currency: "INR",
    });

    try {
      renderSeatLayout(true);
      const user = userEvent.setup();

      await user.click(await screen.findByRole("button", { name: /Seat A1, available/i }));
      await user.click(screen.getByRole("button", { name: /proceed to payment/i }));

      expect(await screen.findByText(/Seats confirmed! Opening payment/i)).toBeInTheDocument();
      expect(screen.getByText("Locked")).toBeInTheDocument();

      await waitFor(() => {
        expect(openSpy).toHaveBeenCalledTimes(1);
      });
    } finally {
      delete window.Razorpay;
    }
  });

  it("toggles the auditorium occupancy heatmap and displays live occupancy density", async () => {
    getSeats.mockResolvedValue([
      { id: 1, seatNumber: "A1", booked: true },
      { id: 2, seatNumber: "A2", booked: false },
      { id: 3, seatNumber: "A3", booked: true },
      { id: 4, seatNumber: "A4", booked: false },
    ]);
    renderSeatLayout(true);
    const user = userEvent.setup();

    const toggle = await screen.findByRole("button", { name: /heatmap/i });
    expect(toggle).toHaveAttribute("aria-pressed", "false");
    expect(screen.queryByText(/occupied/i)).not.toBeInTheDocument();

    await user.click(toggle);
    expect(toggle).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByText(/50% occupied \(2\/4\)/i)).toBeInTheDocument();

    const availableSeat = screen.getByRole("button", { name: /Seat A2, available/i });
    expect(availableSeat).toHaveAttribute("data-heatmap");
    expect(screen.getByRole("button", { name: /Seat A1, booked/i })).not.toHaveAttribute("data-heatmap");

    await user.click(toggle);
    expect(toggle).toHaveAttribute("aria-pressed", "false");
    expect(screen.queryByText(/occupied/i)).not.toBeInTheDocument();
  });

  it("opens the food and beverage drawer, adds snacks, and syncs the summary", async () => {
    sessionStorage.clear();
    renderSeatLayout(true);
    const user = userEvent.setup();

    await user.click(await screen.findByRole("button", { name: /add snacks/i }));
    expect(screen.getByRole("dialog", { name: /food & beverages/i })).toBeInTheDocument();

    await user.click(screen.getByRole("tab", { name: "Popcorn" }));
    await user.click(screen.getByRole("button", { name: /add cheesy caramel popcorn/i }));
    await user.click(screen.getByRole("tab", { name: "Drinks" }));
    await user.click(screen.getByRole("button", { name: /add chilled cola/i }));
    await user.click(screen.getByRole("button", { name: "Done" }));

    expect(screen.queryByRole("dialog", { name: /food & beverages/i })).not.toBeInTheDocument();
    const summary = screen.getByLabelText("Booking summary");
    expect(summary).toHaveTextContent(/Cheesy Caramel Popcorn/i);
    expect(summary).toHaveTextContent(/Chilled Cola/i);
    expect(summary).toHaveTextContent(/2 items/i);
    expect(summary).toHaveTextContent(/at counter/i);
    sessionStorage.clear();
  });

  it("filters food and beverage items using Vegan and Gluten-Free dietary pills", async () => {
    sessionStorage.clear();
    renderSeatLayout(true);
    const user = userEvent.setup();

    await user.click(await screen.findByRole("button", { name: /add snacks/i }));
    const veganPill = screen.getByRole("button", { name: /^Vegan$/i });
    const gfPill = screen.getByRole("button", { name: /^Gluten-Free$/i });

    expect(veganPill).toHaveAttribute("aria-pressed", "false");
    expect(gfPill).toHaveAttribute("aria-pressed", "false");

    await user.click(veganPill);
    expect(veganPill).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByText("Chilled Cola")).toBeInTheDocument();
    expect(screen.getByText("Sparkling Fresh Lime")).toBeInTheDocument();
    expect(screen.getByText("Crispy Veg Puffs (2 pcs)")).toBeInTheDocument();
    expect(screen.queryByText("Loaded Cheese Nachos")).not.toBeInTheDocument();
    expect(screen.queryByText("Cheesy Caramel Popcorn")).not.toBeInTheDocument();

    await user.click(gfPill);
    expect(gfPill).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByText("Chilled Cola")).toBeInTheDocument();
    expect(screen.getByText("Sparkling Fresh Lime")).toBeInTheDocument();
    expect(screen.queryByText("Crispy Veg Puffs (2 pcs)")).not.toBeInTheDocument();

    await user.click(screen.getByRole("tab", { name: "Popcorn" }));
    expect(
      screen.getByText(/No snacks match your selected dietary filters/i)
    ).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: /reset dietary filters/i }));
    expect(veganPill).toHaveAttribute("aria-pressed", "false");
    expect(gfPill).toHaveAttribute("aria-pressed", "false");
    expect(screen.getByText("Cheesy Caramel Popcorn")).toBeInTheDocument();
    sessionStorage.clear();
  });

  it("removes individual seats and clears all seats directly from the booking summary", async () => {
    renderSeatLayout(true);
    const user = userEvent.setup();

    await user.click(await screen.findByRole("button", { name: /Seat A1, available/i }));
    await user.click(screen.getByRole("button", { name: /Seat A2, available/i }));
    expect(screen.getByText("2/5")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Remove seat A1" }));
    expect(screen.getByText("1/5")).toBeInTheDocument();
    expect(screen.getByLabelText("Booking summary")).toHaveTextContent("A2");

    await user.click(screen.getByRole("button", { name: "Clear" }));
    expect(screen.getByText("0/5")).toBeInTheDocument();
    expect(screen.getByText("Choose up to 5 seats")).toBeInTheDocument();
  });

  it("fills all available reward points with one click and updates the mobile quick checkout bar", async () => {
    renderSeatLayout(true);
    const user = userEvent.setup();

    await user.click(await screen.findByRole("button", { name: /Seat A1, available/i }));
    expect(screen.getByRole("region", { name: "Quick checkout bar" })).toHaveTextContent("A1");

    await user.click(screen.getByRole("button", { name: "Use all" }));
    expect(screen.getByPlaceholderText("Points to use")).toHaveValue(100);
  });

  it("shows an error alert with Retry when loading the show fails", async () => {
    const user = userEvent.setup();
    getShow
      .mockRejectedValueOnce(new Error("Network error"))
      .mockResolvedValueOnce(SHOW);

    renderSeatLayout(true);

    expect(await screen.findByText("Unable to load this show")).toBeInTheDocument();
    expect(screen.getByText("Network error")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Retry" }));
    expect(await screen.findByRole("button", { name: /Seat A1, available/i })).toBeInTheDocument();
  });
});

