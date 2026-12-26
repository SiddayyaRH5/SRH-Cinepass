import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import AdminSupport from "../pages/Admin/SupportManagement";

vi.mock("../lib/supportApi", () => ({
  getAdminSupportTickets: vi.fn(),
  getAdminSupportTicket: vi.fn(),
  getAdminSupportMessages: vi.fn(),
  updateAdminTicketStatus: vi.fn(),
  updateAdminTicketPriority: vi.fn(),
  postAdminSupportReply: vi.fn(),
  postAdminSupportNote: vi.fn(),
  assignAdminTicket: vi.fn(),
}));

import { getAdminSupportTickets } from "../lib/supportApi";

function renderAdminSupport() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AdminSupport />
    </QueryClientProvider>
  );
}

describe("AdminSupport debounced search", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    getAdminSupportTickets.mockResolvedValue([]);
  });

  it("debounces rapid search input and forwards an AbortSignal", async () => {
    renderAdminSupport();

    await waitFor(() => {
      expect(getAdminSupportTickets).toHaveBeenCalledTimes(1);
    });
    expect(getAdminSupportTickets.mock.calls[0][1]?.signal).toBeInstanceOf(
      AbortSignal
    );

    const input = screen.getByLabelText("Search tickets");
    fireEvent.change(input, { target: { value: "r" } });
    fireEvent.change(input, { target: { value: "re" } });
    fireEvent.change(input, { target: { value: "ref" } });
    fireEvent.change(input, { target: { value: "refund" } });

    // No extra request fired synchronously during typing.
    expect(getAdminSupportTickets).toHaveBeenCalledTimes(1);

    // Wait past the 350ms debounce window: only one call for the final query.
    await waitFor(
      () => {
        expect(getAdminSupportTickets).toHaveBeenCalledTimes(2);
      },
      { timeout: 1500 }
    );

    expect(getAdminSupportTickets.mock.calls[1][0]).toMatchObject({
      search: "refund",
    });
    expect(getAdminSupportTickets.mock.calls[1][1]?.signal).toBeInstanceOf(
      AbortSignal
    );
  });
});
