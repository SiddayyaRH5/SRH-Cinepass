import React from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import NotificationBell from "../components/NotificationBell";
import Notifications from "../pages/Notifications";

const authState = vi.hoisted(() => ({
  user: { id: 3, name: "Notify User", email: "notify@example.com", role: "USER" },
  isAuthenticated: true,
  token: "test-token",
  logout: vi.fn(),
  updateUser: vi.fn(),
}));

vi.mock("../context/AuthContext", () => ({
  useAuth: () => authState,
}));

vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal();
  return {
    ...actual,
    getNotifications: vi.fn(),
    getUnreadNotificationCount: vi.fn(),
    getNotificationPreferences: vi.fn(),
    updateNotificationPreferences: vi.fn(),
    markNotificationRead: vi.fn(),
    markAllNotificationsRead: vi.fn(),
    deleteNotification: vi.fn(),
    clearNotifications: vi.fn(),
  };
});

import {
  getNotifications,
  getUnreadNotificationCount,
  getNotificationPreferences,
  updateNotificationPreferences,
  markNotificationRead,
  markAllNotificationsRead,
  deleteNotification,
  clearNotifications,
} from "../lib/api";

const ITEM = {
  id: 11,
  title: "Booking Confirmed!",
  message: "Your tickets for Interstellar have been confirmed.",
  notificationType: "BOOKING_CONFIRMED",
  category: "BOOKINGS",
  actionUrl: "/My-Bookings",
  read: false,
  createdAt: new Date(Date.now() - 5 * 60000).toISOString(),
};

const PAGE = {
  notifications: [ITEM],
  page: 0,
  size: 10,
  totalElements: 1,
  totalPages: 1,
  unreadCount: 1,
};

function withClient(ui) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={["/"]}>{ui}</MemoryRouter>
    </QueryClientProvider>
  );
}

describe("notification centre", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    authState.isAuthenticated = true;
    getUnreadNotificationCount.mockResolvedValue({ unreadCount: 3 });
    getNotifications.mockResolvedValue(PAGE);
    getNotificationPreferences.mockResolvedValue({
      bookingNotificationsEnabled: true,
      paymentNotificationsEnabled: true,
      showRemindersEnabled: true,
      watchlistNotificationsEnabled: true,
      rewardNotificationsEnabled: true,
      promotionalNotificationsEnabled: false,
      emailNotificationsEnabled: true,
    });
    markNotificationRead.mockResolvedValue({ ...ITEM, read: true });
    markAllNotificationsRead.mockResolvedValue({ updated: 1 });
    deleteNotification.mockResolvedValue(null);
    clearNotifications.mockResolvedValue({ deleted: 1 });
    updateNotificationPreferences.mockResolvedValue({});
  });

  it("hides the bell for anonymous visitors and shows the unread badge when signed in", async () => {
    authState.isAuthenticated = false;
    const { unmount } = withClient(<NotificationBell />);
    expect(screen.queryByRole("button", { name: /notifications/i })).not.toBeInTheDocument();
    unmount();

    authState.isAuthenticated = true;
    withClient(<NotificationBell />);
    const bell = await screen.findByRole("button", { name: /notifications, 3 unread/i });
    expect(bell).toHaveTextContent("3");
  });

  it("caps the badge at 99+", async () => {
    getUnreadNotificationCount.mockResolvedValue({ unreadCount: 140 });
    withClient(<NotificationBell />);

    const bell = await screen.findByRole("button", { name: /140 unread/i });
    expect(bell).toHaveTextContent("99+");
  });

  it("opens the dropdown with recent notifications and links to the full page", async () => {
    const user = userEvent.setup();
    withClient(
      <Routes>
        <Route path="/" element={<NotificationBell />} />
        <Route path="/notifications" element={<div>Notifications page opened</div>} />
      </Routes>
    );

    await user.click(await screen.findByRole("button", { name: /notifications/i }));

    expect(await screen.findByText("Booking Confirmed!")).toBeInTheDocument();
    expect(getNotifications).toHaveBeenCalledWith({ size: 5 });

    await user.click(screen.getByRole("link", { name: /view all notifications/i }));
    expect(await screen.findByText("Notifications page opened")).toBeInTheDocument();
  });

  it("anchors the panel inside narrow viewports and scrolls the list internally", async () => {
    const user = userEvent.setup();
    withClient(<NotificationBell />);

    await user.click(await screen.findByRole("button", { name: /notifications/i }));

    const panel = await screen.findByTestId("notification-panel");
    // Responsive width must never exceed the viewport, and the panel itself
    // (not just the inner list) owns the height cap so it cannot cover the page.
    expect(panel.className).toContain("w-[min(340px,calc(100vw-24px))]");
    expect(panel.className).toContain("max-h-[min(65vh,calc(100dvh-100px))]");
    expect(panel.className).toContain("fixed");
    expect(panel.className).toContain("right-3");
    expect(panel.className).toContain("flex-col");
    expect(panel.className).toContain("overflow-hidden");
    // Desktop keeps the existing anchored popover geometry.
    expect(panel.className).toContain("sm:absolute");
    expect(panel.className).toContain("sm:right-0");

    expect(screen.getByTestId("notification-panel-list")).toHaveClass("overflow-y-auto");
  });

  it("renders a compact empty state that still links to the full page", async () => {
    getNotifications.mockResolvedValue({
      notifications: [],
      page: 0,
      size: 5,
      totalElements: 0,
      totalPages: 0,
      unreadCount: 0,
    });
    const user = userEvent.setup();
    withClient(<NotificationBell />);

    await user.click(await screen.findByRole("button", { name: /notifications/i }));

    expect(await screen.findByText("You have no notifications yet.")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /view all notifications/i })).toHaveAttribute(
      "href",
      "/notifications"
    );
    // Exactly one shortcut when empty, so the empty state does not duplicate the footer.
    expect(screen.getAllByRole("link", { name: /view all notifications/i })).toHaveLength(1);
  });

  it("closes on an outside tap and on Escape but not on interaction inside the panel", async () => {
    const user = userEvent.setup();
    withClient(<NotificationBell />);

    await user.click(await screen.findByRole("button", { name: /notifications/i }));
    const panel = await screen.findByTestId("notification-panel");

    await user.click(panel);
    expect(screen.getByTestId("notification-panel")).toBeInTheDocument();

    await user.click(document.body);
    await waitFor(() => expect(screen.queryByTestId("notification-panel")).not.toBeInTheDocument());

    await user.click(screen.getByRole("button", { name: /notifications/i }));
    expect(await screen.findByTestId("notification-panel")).toBeInTheDocument();

    await user.keyboard("{Escape}");
    await waitFor(() => expect(screen.queryByTestId("notification-panel")).not.toBeInTheDocument());
  });

  it("renders the notification page, filters by category and marks all read", async () => {
    const user = userEvent.setup();
    withClient(<Notifications />);

    expect(await screen.findByRole("heading", { name: "Notifications" })).toBeInTheDocument();
    expect(await screen.findByText("Booking Confirmed!")).toBeInTheDocument();

    await user.click(screen.getByRole("tab", { name: "Payments" }));
    await waitFor(() =>
      expect(getNotifications).toHaveBeenCalledWith(
        expect.objectContaining({ category: "PAYMENTS" })
      )
    );

    await user.click(screen.getByRole("button", { name: /mark all read/i }));
    await waitFor(() => expect(markAllNotificationsRead).toHaveBeenCalled());
  });

  it("deletes one notification and clears all only after confirmation", async () => {
    const user = userEvent.setup();
    vi.spyOn(window, "confirm").mockReturnValue(true);
    withClient(<Notifications />);

    await screen.findByText("Booking Confirmed!");

    await user.click(screen.getByRole("button", { name: /delete/i }));
    await waitFor(() => expect(deleteNotification).toHaveBeenCalledWith(11));

    await user.click(screen.getByRole("button", { name: /clear all/i }));
    expect(window.confirm).toHaveBeenCalled();
    await waitFor(() => expect(clearNotifications).toHaveBeenCalled());
  });

  it("shows an error state with retry when the API fails", async () => {
    getNotifications.mockRejectedValue(new Error("Server unavailable"));
    withClient(<Notifications />);

    expect(await screen.findByRole("alert")).toHaveTextContent("Server unavailable");
    expect(screen.getByRole("button", { name: /retry/i })).toBeInTheDocument();
  });

  it("persists a preference toggle", async () => {
    const user = userEvent.setup();
    withClient(<Notifications />);

    const toggle = await screen.findByRole("switch", { name: /offers & promotions/i });
    await user.click(toggle);

    await waitFor(() =>
      expect(updateNotificationPreferences).toHaveBeenCalledWith({
        promotionalNotificationsEnabled: true,
      })
    );
  });
});
