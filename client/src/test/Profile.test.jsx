import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import Profile from "../pages/Profile";

const authState = vi.hoisted(() => ({
  user: { id: 1, name: "Asha Rao", email: "asha@example.com", role: "USER" },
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
    getMyProfile: vi.fn(),
    updateMyProfile: vi.fn(),
    changeMyPassword: vi.fn(),
    deleteMyAccount: vi.fn(),
    getMyBookings: vi.fn(),
    getRewardSummary: vi.fn(),
  };
});

import {
  getMyProfile,
  updateMyProfile,
  changeMyPassword,
  deleteMyAccount,
  getMyBookings,
  getRewardSummary,
} from "../lib/api";

const PROFILE = {
  id: 1,
  name: "Asha Rao",
  email: "asha@example.com",
  role: "USER",
  phone: "+919876543210",
  addressLine1: "1 Cinema Street",
  addressLine2: null,
  city: "Hyderabad",
  state: "Telangana",
  postalCode: "500081",
  country: "India",
};

const BOOKINGS = [
  { id: 1, status: "CONFIRMED", show: { showDate: "2026-01-01", movie: { title: "Past Film" } } },
  { id: 2, status: "CONFIRMED", show: { showDate: "2999-01-01", movie: { title: "Future Film" } } },
  { id: 3, status: "CANCELLED", show: { showDate: "2026-01-02", movie: { title: "Past Film" } } },
];

function renderProfile() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <Profile />
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("Profile dashboard", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    authState.isAuthenticated = true;
    getMyProfile.mockResolvedValue(PROFILE);
    updateMyProfile.mockResolvedValue({ ...PROFILE, name: "Asha Rao Sharma" });
    changeMyPassword.mockResolvedValue({ message: "Password changed." });
    deleteMyAccount.mockResolvedValue({ message: "Account closed." });
    getMyBookings.mockResolvedValue(BOOKINGS);
    getRewardSummary.mockResolvedValue({ tier: "SILVER", lifetimePoints: 120 });
  });

  it("renders the authenticated user's real profile and booking statistics", async () => {
    renderProfile();

    expect(await screen.findByRole("heading", { name: "Asha Rao" })).toBeInTheDocument();
    expect(screen.getAllByText("asha@example.com").length).toBeGreaterThan(0);
    expect((await screen.findAllByText("+919876543210")).length).toBeGreaterThan(0);
    expect(await screen.findByText(/1 Cinema Street/)).toBeInTheDocument();

    const overview = await screen.findByRole("region", { name: /Account overview/i });
    const statValue = (label) =>
      within(overview).getByText(label).closest("div.rounded-xl").textContent;

    await waitFor(() => {
      expect(statValue("Bookings")).toContain("3"); // total bookings
      expect(statValue("Confirmed")).toContain("2");
      expect(statValue("Cancelled")).toContain("1");
    });
    // Only past confirmed shows count as watched -> "Past Film" = 1.
    expect(statValue("Movies watched")).toContain("1");
    expect(await screen.findByText("SILVER")).toBeInTheDocument();
  });

  it("saves edited personal information and refreshes the stored user", async () => {
    const user = userEvent.setup();
    renderProfile();

    await screen.findByRole("heading", { name: "Asha Rao" });
    await user.click(screen.getByRole("button", { name: /Edit profile/i }));

    const name = screen.getByLabelText("Full name");
    await user.clear(name);
    await user.type(name, "Asha Rao Sharma");

    const phone = screen.getByLabelText(/Phone number/i);
    await user.clear(phone);
    await user.type(phone, "9123456780");

    await user.click(screen.getByRole("button", { name: /Save changes/i }));

    await waitFor(() =>
      expect(updateMyProfile).toHaveBeenCalledWith(
        expect.objectContaining({
          name: "Asha Rao Sharma",
          phone: "9123456780",
          postalCode: "500081",
        })
      )
    );
    await waitFor(() => expect(authState.updateUser).toHaveBeenCalledWith({ name: "Asha Rao Sharma" }));
  });

  it("rejects a blank name and an invalid phone without calling the API", async () => {
    const user = userEvent.setup();
    renderProfile();

    await screen.findByRole("heading", { name: "Asha Rao" });
    await user.click(screen.getByRole("button", { name: /Edit profile/i }));

    const name = screen.getByLabelText("Full name");
    await user.clear(name);
    await user.type(name, "   ");

    const phone = screen.getByLabelText(/Phone number/i);
    await user.clear(phone);
    await user.type(phone, "12345");

    await user.click(screen.getByRole("button", { name: /Save changes/i }));

    expect(await screen.findByText(/Enter a valid name/i)).toBeInTheDocument();
    expect(await screen.findByText(/Enter a valid Indian mobile number/i)).toBeInTheDocument();
    expect(updateMyProfile).not.toHaveBeenCalled();
  });

  it("keeps the editor open when saving fails", async () => {
    const user = userEvent.setup();
    updateMyProfile.mockRejectedValue(new Error("Server unavailable"));

    renderProfile();

    await screen.findByRole("heading", { name: "Asha Rao" });
    await user.click(screen.getByRole("button", { name: /Edit profile/i }));
    await user.click(screen.getByRole("button", { name: /Save changes/i }));

    await waitFor(() => expect(updateMyProfile).toHaveBeenCalled());
    expect(screen.getByRole("button", { name: /Save changes/i })).toBeInTheDocument();
  });

  it("shows an honest unavailable state instead of fake rewards", async () => {
    getRewardSummary.mockRejectedValue(new Error("Rewards offline"));

    renderProfile();

    expect(await screen.findByText(/Rewards are unavailable right now/i)).toBeInTheDocument();
    expect(screen.queryByText(/lifetime points/i)).not.toBeInTheDocument();
  });

  it("changes the password and signs the user out", async () => {
    const user = userEvent.setup();
    renderProfile();

    await screen.findByRole("heading", { name: "Asha Rao" });

    await user.type(screen.getByLabelText("Current password"), "Password123!");
    await user.type(screen.getByLabelText("New password"), "BrandNew123!");
    await user.type(screen.getByLabelText("Confirm new password"), "BrandNew123!");
    await user.click(screen.getByRole("button", { name: /Change password/i }));

    await waitFor(() =>
      expect(changeMyPassword).toHaveBeenCalledWith({
        currentPassword: "Password123!",
        newPassword: "BrandNew123!",
      })
    );
    await waitFor(() => expect(authState.logout).toHaveBeenCalled());
  });

  it("does not submit a mismatched password confirmation", async () => {
    const user = userEvent.setup();
    renderProfile();

    await screen.findByRole("heading", { name: "Asha Rao" });

    await user.type(screen.getByLabelText("Current password"), "Password123!");
    await user.type(screen.getByLabelText("New password"), "BrandNew123!");
    await user.type(screen.getByLabelText("Confirm new password"), "Different123!");
    await user.click(screen.getByRole("button", { name: /Change password/i }));

    expect(await screen.findByText(/Passwords do not match/i)).toBeInTheDocument();
    expect(changeMyPassword).not.toHaveBeenCalled();
  });

  it("requires explicit confirmation before deleting the account", async () => {
    const user = userEvent.setup();
    renderProfile();

    await screen.findByRole("heading", { name: "Asha Rao" });
    await user.click(screen.getByRole("button", { name: /Delete account/i }));

    const dialog = screen.getByRole("dialog", { name: /Delete your account/i });
    const submit = within(dialog).getByRole("button", { name: /Delete permanently/i });
    expect(submit).toBeDisabled();

    await user.type(within(dialog).getByLabelText("Current password"), "Password123!");
    await user.type(within(dialog).getByLabelText(/Type "DELETE" to confirm/i), "DELETE");
    expect(submit).toBeEnabled();

    await user.click(within(dialog).getByRole("button", { name: /Cancel/i }));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(deleteMyAccount).not.toHaveBeenCalled();
  });

  it("deletes the account after confirmation and clears the session", async () => {
    const user = userEvent.setup();
    renderProfile();

    await screen.findByRole("heading", { name: "Asha Rao" });
    await user.click(screen.getByRole("button", { name: /Delete account/i }));
    const dialog = screen.getByRole("dialog", { name: /Delete your account/i });

    await user.type(within(dialog).getByLabelText("Current password"), "Password123!");
    await user.type(within(dialog).getByLabelText(/Type "DELETE" to confirm/i), "DELETE");
    await user.click(within(dialog).getByRole("button", { name: /Delete permanently/i }));

    await waitFor(() =>
      expect(deleteMyAccount).toHaveBeenCalledWith({
        password: "Password123!",
        confirmation: "DELETE",
      })
    );
    await waitFor(() => expect(authState.logout).toHaveBeenCalled());
  });
});
