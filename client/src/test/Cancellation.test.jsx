import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import CancellationDialog from "../components/CancellationDialog";

vi.mock("../lib/supportApi", () => ({
  getCancellationPreview: vi.fn(),
  cancelBookingTickets: vi.fn(),
  getBookingRefund: vi.fn(),
}));

import {
  getCancellationPreview,
  cancelBookingTickets,
  getBookingRefund,
} from "../lib/supportApi";

function renderDialog() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <CancellationDialog
        booking={{ id: 12, status: "CONFIRMED" }}
        onClose={() => {}}
      />
    </QueryClientProvider>
  );
}

describe("customer cancellation dialog", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    getCancellationPreview.mockResolvedValue({
      bookingId: 12,
      bookingReference: "CINEPASS-12",
      eligible: true,
      currency: "INR",
      cancellationPolicy: "90% refund up to 2 hours before showtime",
      originalAmountPaise: 50000,
      selectedEligibleAmountPaise: 50000,
      deductionAmountPaise: 5000,
      refundAmountPaise: 45000,
      refundDestination: "Original payment method",
      tickets: [
        {
          ticketId: 1,
          ticketReference: "SEAT-C1",
          seatNumber: "C1",
          status: "ACTIVE",
          eligible: true,
          allocatedAmountPaise: 25000,
          refundAmountPaise: 22500,
          deductionAmountPaise: 2500,
        },
        {
          ticketId: 2,
          ticketReference: "SEAT-C2",
          seatNumber: "C2",
          status: "ACTIVE",
          eligible: true,
          allocatedAmountPaise: 25000,
          refundAmountPaise: 22500,
          deductionAmountPaise: 2500,
        },
      ],
    });
    cancelBookingTickets.mockResolvedValue({
      cancellationId: 4,
      refundStatus: "PENDING",
      refundAmountPaise: 45000,
    });
    getBookingRefund.mockResolvedValue({
      cancellationId: 4,
      refundStatus: "PENDING",
      refundAmountPaise: 45000,
      razorpayRefundId: "rfnd_test",
    });
  });

  it("shows server-calculated refund amounts", async () => {
    renderDialog();
    expect(await screen.findByText("₹450.00")).toBeInTheDocument();
    expect(screen.getByText(/90% refund up to 2 hours/)).toBeInTheDocument();
    expect(screen.getByText(/Original payment method/)).toBeInTheDocument();
  });

  it("requires explicit confirmation before cancelling", async () => {
    renderDialog();
    await screen.findByText("₹450.00");

    await userEvent.click(screen.getByRole("button", { name: "Review cancellation" }));
    expect(screen.getByText(/will cancel the selected tickets/)).toBeInTheDocument();
    expect(cancelBookingTickets).not.toHaveBeenCalled();

    await userEvent.click(screen.getByRole("button", { name: "Confirm cancellation" }));
    await waitFor(() => expect(cancelBookingTickets).toHaveBeenCalledTimes(1));
  });

  it("does not claim refund success while provider state is pending", async () => {
    renderDialog();
    await screen.findByText("₹450.00");
    await userEvent.click(screen.getByRole("button", { name: "Review cancellation" }));
    await userEvent.click(screen.getByRole("button", { name: "Confirm cancellation" }));

    expect(await screen.findByText(/Refund status: PENDING/)).toBeInTheDocument();
    expect(screen.getByText(/remain pending until the payment provider confirms/)).toBeInTheDocument();
  });
});
