import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import Support from "../pages/Support";
import SupportTickets from "../pages/SupportTickets";
import SupportTicketDetail from "../pages/SupportTicketDetail";
import AiChatbot from "../components/AiChatbot";
import { AuthProvider } from "../context/AuthContext";
import { LocationProvider } from "../lib/LocationContext";

vi.mock("../lib/supportApi", () => ({
  createSupportTicket: vi.fn(),
  createChatbotHandoffTicket: vi.fn(),
  getSupportTickets: vi.fn(),
  getSupportTicket: vi.fn(),
  getSupportMessages: vi.fn(),
  postSupportMessage: vi.fn(),
  reopenSupportTicket: vi.fn(),
  getSupportNotifications: vi.fn(),
  getSupportUnreadCount: vi.fn(),
  markSupportNotificationsRead: vi.fn(),
  postAiChat: vi.fn(),
  getAiConversations: vi.fn(),
  getAiConversation: vi.fn(),
  clearAiConversation: vi.fn(),
  deleteAiConversation: vi.fn(),
  getAdminSupportTickets: vi.fn(),
  getAdminSupportTicket: vi.fn(),
  getAdminSupportMessages: vi.fn(),
  updateAdminTicketStatus: vi.fn(),
  updateAdminTicketPriority: vi.fn(),
  assignAdminTicket: vi.fn(),
  postAdminSupportReply: vi.fn(),
  postAdminSupportNote: vi.fn(),
}));

import * as supportApi from "../lib/supportApi";

function signIn() {
  localStorage.clear();
  localStorage.setItem("cinepassToken", "test-token");
  localStorage.setItem(
    "cinepassUser",
    JSON.stringify({ id: 7, name: "Support Tester", email: "support@example.com", role: "USER" })
  );
}

function renderPage(page, route = "/support") {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[route]}>
        <AuthProvider>
          <LocationProvider>{page}</LocationProvider>
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

function renderDetailPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={["/support/tickets/12"]}>
        <AuthProvider>
          <LocationProvider>
            <Routes>
              <Route path="/support/tickets/:ticketId" element={<SupportTicketDetail />} />
            </Routes>
          </LocationProvider>
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("Customer support centre", () => {
  beforeEach(() => {
    signIn();
    vi.clearAllMocks();
    supportApi.getSupportTickets.mockResolvedValue([]);
    supportApi.getSupportTicket.mockResolvedValue({
      ticketId: 12,
      ticketReference: "SUP-ABCDEF1234",
      subject: "Payment failed",
      description: "Amount debited, no ticket",
      category: "PAYMENT",
      priority: "HIGH",
      status: "OPEN",
      createdAt: "2026-11-28T10:00:00",
    });
    supportApi.getSupportMessages.mockResolvedValue([
      {
        messageId: 1,
        authorRole: "CUSTOMER",
        body: "Amount debited, no ticket",
        internalNote: false,
        createdAt: "2026-11-28T10:00:00",
      },
    ]);
    supportApi.postSupportMessage.mockResolvedValue({ messageId: 2 });
    supportApi.reopenSupportTicket.mockResolvedValue({});
    supportApi.createSupportTicket.mockResolvedValue({
      ticketId: 12,
      ticketReference: "SUP-ABCDEF1234",
    });
    supportApi.createChatbotHandoffTicket.mockResolvedValue({
      ticketId: 12,
      ticketReference: "SUP-ABCDEF1234",
      source: "CHATBOT",
    });
    supportApi.postAiChat.mockResolvedValue({
      conversationId: 1,
      reply: "You can book tickets from the Movies page.",
      createdAt: "2026-11-28T10:00:00",
    });
    supportApi.clearAiConversation.mockResolvedValue(undefined);
  });

  it("uses the shared navbar offset wrapper", async () => {
    renderPage(<Support />);
    await waitFor(() => expect(document.querySelector(".cine-page")).toBeTruthy());
  });

  it("validates the support form before submitting", async () => {
    renderPage(<Support />);
    await userEvent.click(screen.getByRole("button", { name: "Create ticket" }));
    expect(await screen.findByText("Subject is required")).toBeInTheDocument();
    expect(screen.getByText("Description is required")).toBeInTheDocument();
    expect(supportApi.createSupportTicket).not.toHaveBeenCalled();
  });

  it("creates a ticket with validated input", async () => {
    renderPage(<Support />);
    await userEvent.type(screen.getByLabelText("Subject"), "Broken seat");
    await userEvent.type(screen.getByLabelText("Description"), "Seat already occupied");
    await userEvent.selectOptions(screen.getByLabelText("Category"), "BOOKING");
    await userEvent.selectOptions(screen.getByLabelText("Priority"), "HIGH");
    await userEvent.click(screen.getByRole("button", { name: "Create ticket" }));
    await waitFor(() => expect(supportApi.createSupportTicket).toHaveBeenCalledTimes(1));
  }, 15000);

  it("shows loading, error and retry states for ticket lists", async () => {
    supportApi.getSupportTickets.mockRejectedValueOnce(new Error("Network down"));
    renderPage(<SupportTickets />);
    expect(await screen.findByText(/Could not load your tickets/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Retry" }));
    await waitFor(() => expect(supportApi.getSupportTickets).toHaveBeenCalledTimes(2));
  });

  it("renders ticket conversation and allows customer replies", async () => {
    renderDetailPage();
    expect((await screen.findAllByText("Amount debited, no ticket")).length).toBeGreaterThan(0);
    await userEvent.type(screen.getByLabelText("Reply"), "Any update?");
    await userEvent.click(screen.getByRole("button", { name: "Send" }));
    await waitFor(() =>
      expect(supportApi.postSupportMessage).toHaveBeenCalledWith("12", "Any update?")
    );
  });

  it("chatbot opens, shows suggested questions and sends a question", async () => {
    renderPage(<AiChatbot />);
    await userEvent.click(screen.getByRole("button", { name: "Open AI assistant" }));
    expect(await screen.findByRole("dialog", { name: "SRH CinePass AI assistant" })).toBeInTheDocument();
    expect(screen.getByText("How do I book movie tickets?")).toBeInTheDocument();
    await userEvent.click(screen.getByText("How do I book movie tickets?"));
    await waitFor(() =>
      expect(supportApi.postAiChat).toHaveBeenCalledWith({
        message: "How do I book movie tickets?",
        conversationId: null,
      })
    );
    expect(await screen.findByText(/You can book tickets/)).toBeInTheDocument();
  });

  it("chatbot shows an error state when the provider fails", async () => {
    supportApi.postAiChat.mockRejectedValueOnce(new Error("AI provider unavailable"));
    renderPage(<AiChatbot />);
    await userEvent.click(screen.getByRole("button", { name: "Open AI assistant" }));
    await userEvent.type(screen.getByLabelText("Message"), "How do refunds work?");
    await userEvent.click(screen.getByRole("button", { name: "Send message" }));
    expect(await screen.findByText(/AI provider unavailable/)).toBeInTheDocument();
  });

  it("chatbot offers support handoff and creates a ticket", async () => {
    renderPage(<AiChatbot />);
    await userEvent.click(screen.getByRole("button", { name: "Open AI assistant" }));
    await userEvent.click(screen.getByRole("button", { name: "Talk to Customer Support" }));
    await userEvent.type(
      screen.getByLabelText("Briefly describe your issue"),
      "Refund not received"
    );
    await userEvent.click(screen.getByRole("button", { name: "Create ticket" }));
    await waitFor(() => expect(supportApi.createChatbotHandoffTicket).toHaveBeenCalledTimes(1));
    expect(await screen.findByText(/SUP-ABCDEF1234/)).toBeInTheDocument();
  }, 15000);
});
