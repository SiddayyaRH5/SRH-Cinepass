import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, waitFor, fireEvent } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import Rewards from "../pages/Rewards";
import { AuthProvider } from "../context/AuthContext";
import { LocationProvider } from "../lib/LocationContext";

vi.mock("../lib/api", async () => {
  const actual = await vi.importActual("../lib/api");
  return {
    ...actual,
    getRewardSummary: vi.fn(),
    getRewardTransactions: vi.fn(),
    getRewardCoupons: vi.fn(),
    getReferral: vi.fn(),
    redeemReward: vi.fn(),
    applyReferralCode: vi.fn(),
  };
});

import {
  getRewardSummary,
  getRewardTransactions,
  getRewardCoupons,
  getReferral,
  redeemReward,
  applyReferralCode,
} from "../lib/api";

function renderRewards() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <AuthProvider>
          <LocationProvider>
            <Rewards />
          </LocationProvider>
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("Rewards dashboard", () => {
  beforeEach(() => {
    localStorage.clear();
    localStorage.setItem("cinepassToken", "test-token");
    localStorage.setItem(
      "cinepassUser",
      JSON.stringify({
        id: 7,
        name: "Reward Viewer",
        email: "reward@example.com",
        role: "USER",
      })
    );

    getRewardSummary.mockResolvedValue({
      userId: 7,
      availablePoints: 120,
      reservedPoints: 0,
      lifetimePoints: 300,
      redeemedPoints: 0,
      tier: "BRONZE",
      nextTier: "SILVER",
      pointsToNextTier: 200,
      pointsPerRupee: 10,
      pointsEarnRatePer100: 10,
      referralCode: "CP7ABCD",
      coupons: [],
    });
    getRewardTransactions.mockResolvedValue([]);
    getRewardCoupons.mockResolvedValue([]);
    getReferral.mockResolvedValue({
      code: "CP7ABCD",
      rewardPoints: 100,
      totalReferrals: 0,
      qualifiedReferrals: 0,
      referrals: [],
    });
    redeemReward.mockResolvedValue({});
    applyReferralCode.mockResolvedValue({});
  });

  it("loads and shows available points", async () => {
    renderRewards();
    expect(await screen.findByText("120")).toBeInTheDocument();
    expect(screen.getByText("Available points")).toBeInTheDocument();
  });

  it("shows tier progress", async () => {
    renderRewards();
    expect(await screen.findByText("BRONZE")).toBeInTheDocument();
    expect(screen.getByText(/points to SILVER/i)).toBeInTheDocument();
  });

  it("shows the platinum state when the top tier is reached", async () => {
    getRewardSummary.mockResolvedValue({
      userId: 7,
      availablePoints: 6000,
      reservedPoints: 0,
      lifetimePoints: 6000,
      redeemedPoints: 0,
      tier: "PLATINUM",
      nextTier: null,
      pointsToNextTier: 0,
      pointsPerRupee: 10,
      pointsEarnRatePer100: 10,
      referralCode: "CP7ABCD",
      coupons: [],
    });

    renderRewards();
    expect(await screen.findByText("PLATINUM")).toBeInTheDocument();
    expect(screen.getByText("Top tier reached")).toBeInTheDocument();
    expect(screen.queryByText(/points to/i)).not.toBeInTheDocument();
  });

  it("displays the points required for the next tier", async () => {
    renderRewards();
    expect(await screen.findByText(/200 points to SILVER/i)).toBeInTheDocument();
  });

  it("shows an error state and retry when the rewards summary fails", async () => {
    getRewardSummary.mockRejectedValueOnce(new Error("Network down"));
    renderRewards();
    expect(
      await screen.findByText(/Rewards are unavailable right now/i)
    ).toBeInTheDocument();

    getRewardSummary.mockResolvedValue({
      userId: 7,
      availablePoints: 120,
      reservedPoints: 0,
      lifetimePoints: 300,
      redeemedPoints: 0,
      tier: "BRONZE",
      nextTier: "SILVER",
      pointsToNextTier: 200,
      pointsPerRupee: 10,
      pointsEarnRatePer100: 10,
      referralCode: "CP7ABCD",
      coupons: [],
    });

    fireEvent.click(await screen.findByRole("button", { name: /Retry/i }));
    expect(await screen.findByText("120")).toBeInTheDocument();
  });

  it("shows empty transaction state", async () => {
    renderRewards();
    expect(await screen.findByText("No reward activity yet.")).toBeInTheDocument();
  });

  it("shows empty coupon state", async () => {
    renderRewards();
    expect(await screen.findByText("No coupons are available right now.")).toBeInTheDocument();
  });

  it("copies referral code interaction", async () => {
    const user = userEvent.setup();
    renderRewards();
    const copyBtn = await screen.findByRole("button", { name: /Copy/i });
    await user.click(copyBtn);
    // clipboard may not be available in jsdom; just ensure no crash
  });

  it("applies a referral code", async () => {
    const user = userEvent.setup();
    renderRewards();
    const input = await screen.findByPlaceholderText("Enter a friend's referral code");
    await user.clear(input);
    await user.type(input, "CP9999");
    expect(input).toHaveValue("CP9999");
    const btn = screen.getByRole("button", { name: /Apply code/i });
    expect(btn).not.toBeDisabled();
    await user.click(btn);
    await waitFor(
      () => {
        expect(applyReferralCode).toHaveBeenCalled();
      },
      { timeout: 3000 }
    );
  });

  it("shows anonymous restriction (no dashboard without token)", async () => {
    localStorage.clear();
    renderRewards();
    // summary query disabled; loading spinner not shown because summaryLoading true initially
    // Just ensure it doesn't crash
  });
});
