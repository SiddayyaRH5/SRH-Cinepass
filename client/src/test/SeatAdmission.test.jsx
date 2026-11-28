import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";

import StaffScanner from "../pages/Staff/StaffScanner";
import Ticket from "../pages/Ticket";
import { AuthProvider } from "../context/AuthContext";

const scannerMocks = vi.hoisted(() => ({
  verifyTicket: vi.fn(),
  admitTicketSeat: vi.fn(),
  getAdmissionHistory: vi.fn(),
  getTicket: vi.fn(),
  fetchTicketQrUrl: vi.fn(),
}));

vi.mock("../lib/tickets", async () => {
  const actual = await vi.importActual("../lib/tickets");
  return { ...actual, ...scannerMocks };
});

vi.mock("html5-qrcode", () => {
  class Html5Qrcode {
    start() { return Promise.resolve(); }
    stop() { return Promise.resolve(); }
    clear() {}
    pause() {}
    resume() {}
  }
  return { Html5Qrcode, default: { Html5Qrcode } };
});

const TOKEN = "A".repeat(43);

const SUMMARY = {
  result: "VALID",
  message: "Ticket Verified Successfully",
  ticketReference: "SRH-ABCDEFGHJKLM",
  movieTitle: "Interstellar",
  theatreName: "PVR Nexus",
  showDate: "2026-11-20",
  showTime: "19:30:00",
  seatNumbers: ["S1", "S2", "S3"],
  seats: [
    { seatNumber: "S1", status: "ACTIVE" },
    { seatNumber: "S2", status: "CANCELLED" },
    { seatNumber: "S3", status: "ADMITTED" },
  ],
};

function renderScanner() {
  localStorage.setItem("cinepassToken", "test-token");
  localStorage.setItem(
    "cinepassUser",
    JSON.stringify({ id: 9, name: "Sam Staff", role: "STAFF" })
  );
  return render(
    <MemoryRouter>
      <AuthProvider>
        <StaffScanner />
      </AuthProvider>
    </MemoryRouter>
  );
}

async function scan(user) {
  fireEvent.change(screen.getByPlaceholderText(/paste the verification token/i), {
    target: { value: TOKEN },
  });
  await user.click(screen.getByRole("button", { name: /verify ticket/i }));
  await screen.findByText("Ticket Verified Successfully");
}

describe("seat-aware staff scanner", () => {
  beforeEach(() => {
    scannerMocks.verifyTicket.mockReset().mockResolvedValue(SUMMARY);
    scannerMocks.admitTicketSeat.mockReset().mockResolvedValue({
      result: "ADMITTED",
      message: "Seat admitted successfully",
      selectedSeat: "S1",
      ticketReference: "SRH-ABCDEFGHJKLM",
      seats: [
        { seatNumber: "S1", status: "ADMITTED" },
        { seatNumber: "S2", status: "CANCELLED" },
        { seatNumber: "S3", status: "ADMITTED" },
      ],
    });
  });

  it("distinguishes active, cancelled and admitted seats", async () => {
    const user = userEvent.setup();
    renderScanner();
    await scan(user);

    expect(screen.getByRole("button", { name: /admit seat S1 \(active\)/i })).toBeEnabled();
    expect(screen.getByRole("button", { name: /admit seat S2 \(cancelled\)/i })).toBeDisabled();
    expect(screen.getByRole("button", { name: /admit seat S3 \(admitted\)/i })).toBeDisabled();
    expect(
      screen.getByText(/only the selected seat is admitted/i)
    ).toBeInTheDocument();
  });

  it("admits exactly one selected seat with an idempotency reference", async () => {
    const user = userEvent.setup();
    renderScanner();
    await scan(user);

    await user.click(screen.getByRole("button", { name: /admit seat S1 \(active\)/i }));
    await user.click(screen.getByRole("button", { name: /confirm admission/i }));

    await waitFor(() => expect(scannerMocks.admitTicketSeat).toHaveBeenCalledTimes(1));
    const [token, seat, requestId] = scannerMocks.admitTicketSeat.mock.calls[0];
    expect(token).toBe(TOKEN);
    expect(seat).toBe("S1");
    expect(requestId).toBeTruthy();
    expect(await screen.findByText("Seat admitted successfully")).toBeInTheDocument();
  });

  it("shows a safe retry message after a network interruption", async () => {
    const user = userEvent.setup();
    scannerMocks.admitTicketSeat.mockRejectedValueOnce(
      Object.assign(new Error("Network interrupted"), { status: 0 })
    );
    renderScanner();
    await scan(user);

    await user.click(screen.getByRole("button", { name: /admit seat S1 \(active\)/i }));
    await user.click(screen.getByRole("button", { name: /confirm admission/i }));

    expect(
      await screen.findByText(/network interrupted/i)
    ).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /confirm admission/i })).toBeEnabled();
  });
});

describe("customer ticket seat statuses", () => {
  beforeEach(() => {
    localStorage.setItem("cinepassToken", "test-token");
    localStorage.setItem(
      "cinepassUser",
      JSON.stringify({ id: 1, name: "Asha Rao", role: "USER" })
    );
  });

  it("marks cancelled and admitted seats clearly", async () => {
    const { getTicket, fetchTicketQrUrl } = scannerMocks;
    getTicket.mockResolvedValue({
      ticketId: 42,
      bookingId: 7,
      ticketReference: "SRH-ABCDEFGHJKLM",
      status: "BOOKED",
      bookingStatus: "CONFIRMED",
      movieTitle: "Interstellar",
      moviePosterUrl: null,
      customerName: "Asha Rao",
      theatreName: "PVR Nexus",
      theatreCity: "Hyderabad",
      showDate: "2026-11-20",
      showTime: "19:30:00",
      seatNumbers: ["S1"],
      quantity: 3,
      bookingTimestamp: "2026-11-15T10:00:00",
      issuedAt: "2026-11-15T10:00:01",
      seats: [
        { seatNumber: "S1", status: "ACTIVE" },
        { seatNumber: "S2", status: "CANCELLED" },
        { seatNumber: "S3", status: "ADMITTED" },
      ],
    });
    fetchTicketQrUrl.mockResolvedValue("blob:test-qr");

    render(
      <MemoryRouter initialEntries={["/tickets/42"]}>
        <AuthProvider>
          <Routes>
            <Route path="/tickets/:ticketId" element={<Ticket />} />
            <Route path="/My-Bookings" element={<div>My bookings page</div>} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>
    );

    expect(await screen.findByText("Seat status")).toBeInTheDocument();
    expect(screen.getByText("S1 · active")).toBeInTheDocument();
    expect(screen.getByText("S2 · cancelled")).toBeInTheDocument();
    expect(screen.getByText("S3 · admitted")).toBeInTheDocument();
  });
});
