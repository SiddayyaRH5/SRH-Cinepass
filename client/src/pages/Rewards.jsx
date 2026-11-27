import React from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Award,
  Copy,
  Gift,
  Sparkles,
  Star,
  TrendingUp,
  Users,
  Wallet,
} from "lucide-react";
import toast from "react-hot-toast";

import {
  applyReferralCode,
  getReferral,
  getRewardCoupons,
  getRewardSummary,
  getRewardTransactions,
  redeemReward,
} from "../lib/api";
import { queryKeys } from "../lib/queryKeys";
import { useAuth } from "../context/AuthContext";
import Loading from "../components/Loading";

const TIER_COLORS = {
  BRONZE: "from-amber-700 to-amber-500",
  SILVER: "from-slate-400 to-slate-200",
  GOLD: "from-yellow-500 to-yellow-300",
  PLATINUM: "from-cyan-400 to-blue-400",
};

/* Lifetime points required to start each tier. Used to compute the exact
 * membership progress percentage; the backend remains the source of truth for
 * the tier thresholds themselves. */
const TIER_BASE_POINTS = {
  BRONZE: 0,
  SILVER: 500,
  GOLD: 2000,
  PLATINUM: 5000,
};

export default function Rewards() {
  const { user } = useAuth();
  const queryClient = useQueryClient();
  const userId = user?.id;

  const { data: summary, isLoading: summaryLoading, isError: summaryError, refetch: refetchSummary } = useQuery({
    queryKey: queryKeys.rewards.summary(userId),
    queryFn: getRewardSummary,
    enabled: Boolean(userId),
    staleTime: 1000 * 30,
  });

  const { data: transactions = [], isError: transactionsError, refetch: refetchTransactions } = useQuery({
    queryKey: queryKeys.rewards.transactions(userId),
    queryFn: () => getRewardTransactions(20),
    enabled: Boolean(userId),
    staleTime: 1000 * 30,
  });

  const { data: coupons = [], isError: couponsError, refetch: refetchCoupons } = useQuery({
    queryKey: queryKeys.rewards.coupons(),
    queryFn: getRewardCoupons,
    staleTime: 1000 * 60,
  });

  const { data: referral, isLoading: referralLoading, isError: referralError, refetch: refetchReferral } = useQuery({
    queryKey: queryKeys.rewards.referral(userId),
    queryFn: getReferral,
    enabled: Boolean(userId),
    staleTime: 1000 * 60,
  });

  const redeemMutation = useMutation({
    mutationFn: redeemReward,
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["rewards"] });
      toast.success("Reward redeemed successfully.");
    },
    onError: (error) => {
      toast.error(error?.message || "Unable to redeem reward.");
    },
  });

  const applyReferralMutation = useMutation({
    mutationFn: applyReferralCode,
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["rewards"] });
      toast.success("Referral code applied.");
    },
    onError: (error) => {
      toast.error(error?.message || "Unable to apply referral code.");
    },
  });

  const [referralInput, setReferralInput] = React.useState("");
  const [copied, setCopied] = React.useState(false);

  const copyCode = async (code) => {
    try {
      await navigator.clipboard.writeText(code);
      setCopied(true);
      toast.success("Referral code copied.");
      setTimeout(() => setCopied(false), 2000);
    } catch {
      toast.error("Unable to copy code.");
    }
  };

  if (summaryLoading) {
    return (
      <main className="min-h-screen pt-28">
        <Loading label="Loading your rewards..." />
      </main>
    );
  }

  if (summaryError) {
    return (
      <main className="min-h-screen bg-[#05070b] px-4 pb-16 pt-28 sm:px-8 sm:pt-32 lg:px-12">
        <div className="mx-auto max-w-[1440px]">
          <div className="mt-10 rounded-2xl border border-red-300/20 bg-red-300/[.04] p-6 text-center">
            <h1 className="text-lg font-semibold">Rewards are unavailable right now</h1>
            <p className="mt-2 text-sm text-white/50">
              We could not load your rewards summary. Please try again.
            </p>
            <button
              type="button"
              onClick={() => refetchSummary()}
              className="mt-4 rounded-full border border-cyan-300/30 bg-cyan-300/[.06] px-4 py-2 text-xs font-semibold text-cyan-100 transition hover:bg-cyan-300/10"
            >
              Retry
            </button>
          </div>
        </div>
      </main>
    );
  }

  const tier = summary?.tier || "BRONZE";
  const nextTier = summary?.nextTier;
  const lifetimePoints = summary?.lifetimePoints ?? 0;
  const tierBasePoints = TIER_BASE_POINTS[tier] ?? TIER_BASE_POINTS.BRONZE;
  const nextTierBasePoints = nextTier ? TIER_BASE_POINTS[nextTier] ?? null : null;
  const progress =
    nextTier && nextTierBasePoints != null
      ? Math.max(
          0,
          Math.min(
            100,
            Math.round(
              ((lifetimePoints - tierBasePoints) / (nextTierBasePoints - tierBasePoints)) * 100
            )
          )
        )
      : 100;

  const referralReady = Boolean(referral) && !referralLoading && !referralError;

  return (
    <main className="min-h-screen bg-[#05070b] px-4 pb-16 pt-28 sm:px-8 sm:pt-32 lg:px-12">
      <div className="mx-auto max-w-[1440px]">
        {/* Header */}
        <div className="mb-8 animate-cine-rise">
          <p className="flex items-center gap-2 text-[11px] font-semibold uppercase tracking-[.25em] text-cyan-300 sm:text-xs">
            <Sparkles size={14} className="shrink-0" />
            CinePass Rewards
          </p>
          <h1 className="mt-1.5 text-3xl font-semibold leading-tight sm:text-4xl">
            Your rewards dashboard
          </h1>
          <p className="mt-2 max-w-xl text-sm leading-6 text-white/40">
            Earn points on every booking, climb tiers, and redeem them for
            discounts and coupons.
          </p>
        </div>

        {/* Points + tier cards */}
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <div className="rounded-2xl border border-white/10 bg-white/[.03] p-5">
            <div className="flex items-center gap-2 text-xs text-white/50">
              <Wallet size={14} className="text-cyan-300" />
              Available points
            </div>
            <p className="mt-2 text-3xl font-semibold">
              {summary?.availablePoints ?? 0}
            </p>
          </div>

          <div className="rounded-2xl border border-white/10 bg-white/[.03] p-5">
            <div className="flex items-center gap-2 text-xs text-white/50">
              <TrendingUp size={14} className="text-cyan-300" />
              Lifetime earned
            </div>
            <p className="mt-2 text-3xl font-semibold">
              {summary?.lifetimePoints ?? 0}
            </p>
          </div>

          <div className="rounded-2xl border border-white/10 bg-white/[.03] p-5">
            <div className="flex items-center gap-2 text-xs text-white/50">
              <Gift size={14} className="text-cyan-300" />
              Points redeemed
            </div>
            <p className="mt-2 text-3xl font-semibold">
              {summary?.redeemedPoints ?? 0}
            </p>
          </div>

          <div
            className={`rounded-2xl border border-white/10 bg-gradient-to-br ${TIER_COLORS[tier] || TIER_COLORS.BRONZE} p-5 text-slate-950`}
          >
            <div className="flex items-center gap-2 text-xs font-semibold opacity-80">
              <Award size={14} />
              Current tier
            </div>
            <p className="mt-2 text-3xl font-semibold">{tier}</p>
          </div>
        </div>

        {/* Tier progress */}
        <section className="mt-6 rounded-2xl border border-white/10 bg-white/[.03] p-5">
          <div className="flex items-center justify-between gap-3">
            <h2 className="text-lg font-semibold">Membership progress</h2>
            {nextTier ? (
              <span className="text-xs text-white/40">
                {summary?.pointsToNextTier} points to {nextTier}
              </span>
            ) : tier === "PLATINUM" ? (
              <span className="text-xs text-cyan-200">Top tier reached</span>
            ) : null}
          </div>
          <div className="mt-3 h-2 w-full overflow-hidden rounded-full bg-white/[.08]">
            <div
              className="h-full rounded-full bg-gradient-to-r from-cyan-400 to-blue-500 transition-all"
              style={{ width: `${progress}%` }}
            />
          </div>
          <p className="mt-2 text-xs text-white/35">
            Earn {summary?.pointsEarnRatePer100 ?? 10} points per ₹100 of
            eligible booking amount.
          </p>
        </section>

        {/* Referral */}
        <section className="mt-6 rounded-2xl border border-white/10 bg-white/[.03] p-5">
          <div className="flex items-center gap-2">
            <Users size={16} className="text-cyan-300" />
            <h2 className="text-lg font-semibold">Referral program</h2>
          </div>
          <p className="mt-1 text-xs text-white/40">
            Share your code. Earn {referral?.rewardPoints ?? 0} points when a
            friend completes their first qualifying booking.
          </p>

          {referralError ? (
            <div>
              <p className="mt-4 text-xs text-red-300/80">
                We could not load your referral details. Please try again.
              </p>
              <button
                type="button"
                onClick={() => refetchReferral()}
                className="mt-2 rounded-full border border-cyan-300/30 bg-cyan-300/[.06] px-3 py-1.5 text-xs font-semibold text-cyan-100 transition hover:bg-cyan-300/10"
              >
                Retry
              </button>
            </div>
          ) : null}

          <div className="mt-4 flex flex-wrap items-center gap-2">
            <code className="rounded-lg border border-white/10 bg-black/40 px-3 py-2 text-sm text-cyan-200">
              {referralReady ? referral?.code || "—" : "—"}
            </code>
            {referralReady && referral?.code && (
              <button
                type="button"
                onClick={() => copyCode(referral.code)}
                className="flex items-center gap-1.5 rounded-full border border-white/10 px-3 py-2 text-xs text-white/70 transition hover:border-cyan-300/30 hover:text-white"
              >
                <Copy size={13} />
                {copied ? "Copied" : "Copy"}
              </button>
            )}
          </div>

          <div className="mt-4 flex flex-wrap items-center gap-2">
            <input
              type="text"
              value={referralInput}
              onChange={(e) => setReferralInput(e.target.value)}
              placeholder="Enter a friend's referral code"
              className="flex-1 min-w-[200px] rounded-full border border-white/10 bg-white/[.04] px-4 py-2 text-sm text-white placeholder:text-white/30 focus:border-cyan-300/40 focus:outline-none"
            />
            <button
              type="button"
              disabled={applyReferralMutation.isPending || !referralInput.trim()}
              onClick={() =>
                applyReferralMutation.mutate({ code: referralInput.trim() })
              }
              className="rounded-full bg-cyan-400 px-4 py-2 text-xs font-semibold text-slate-950 transition hover:bg-cyan-300 disabled:cursor-not-allowed disabled:opacity-60"
            >
              {applyReferralMutation.isPending ? "Applying..." : "Apply code"}
            </button>
          </div>

          {referral?.referrals?.length ? (
            <ul className="mt-4 space-y-2 text-xs text-white/60">
              {referral.referrals.map((entry, index) => (
                <li
                  key={index}
                  className="flex items-center justify-between rounded-lg border border-white/5 bg-white/[.02] px-3 py-2"
                >
                  <span>User #{entry.refereeUserId}</span>
                  <span className="text-cyan-200/70">{entry.status}</span>
                </li>
              ))}
            </ul>
          ) : null}
        </section>

        {/* Coupons */}
        <section className="mt-6">
          <h2 className="mb-3 text-lg font-semibold">Available coupons</h2>
          {couponsError ? (
            <div>
              <p className="text-sm text-red-300/80">
                We could not load the available coupons. Please try again.
              </p>
              <button
                type="button"
                onClick={() => refetchCoupons()}
                className="mt-3 rounded-full border border-cyan-300/30 bg-cyan-300/[.06] px-3 py-1.5 text-xs font-semibold text-cyan-100 transition hover:bg-cyan-300/10"
              >
                Retry
              </button>
            </div>
          ) : coupons.length === 0 ? (
            <p className="text-sm text-white/40">
              No coupons are available right now.
            </p>
          ) : (
            <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
              {coupons.map((coupon) => (
                <div
                  key={coupon.code}
                  className="rounded-2xl border border-white/10 bg-white/[.03] p-4"
                >
                  <div className="flex items-center justify-between gap-2">
                    <code className="text-sm font-semibold text-cyan-200">
                      {coupon.code}
                    </code>
                    {coupon.pointsCost > 0 && (
                      <span className="text-[10px] text-white/40">
                        {coupon.pointsCost} pts
                      </span>
                    )}
                  </div>
                  {coupon.description && (
                    <p className="mt-1 text-xs text-white/50">
                      {coupon.description}
                    </p>
                  )}
                  <p className="mt-2 text-xs text-white/40">
                    {coupon.discountType === "PERCENT"
                      ? `${coupon.discountValue}% off`
                      : `₹${coupon.discountValue} off`}
                    {coupon.minBookingAmount
                      ? ` · min ₹${coupon.minBookingAmount}`
                      : ""}
                  </p>
                  {coupon.pointsCost > 0 && (
                    <button
                      type="button"
                      disabled={redeemMutation.isPending}
                      onClick={() =>
                        redeemMutation.mutate({
                          couponCode: coupon.code,
                          idempotencyKey: `${userId}:${coupon.code}`,
                        })
                      }
                      className="mt-3 w-full rounded-full border border-cyan-300/30 bg-cyan-300/[.06] px-3 py-1.5 text-xs text-cyan-100 transition hover:bg-cyan-300/10 disabled:opacity-60"
                    >
                      Redeem with points
                    </button>
                  )}
                </div>
              ))}
            </div>
          )}
        </section>

        {/* Transactions */}
        <section className="mt-6">
          <h2 className="mb-3 text-lg font-semibold">Recent transactions</h2>
          {transactionsError ? (
            <div>
              <p className="text-sm text-red-300/80">
                We could not load your reward activity. Please try again.
              </p>
              <button
                type="button"
                onClick={() => refetchTransactions()}
                className="mt-3 rounded-full border border-cyan-300/30 bg-cyan-300/[.06] px-3 py-1.5 text-xs font-semibold text-cyan-100 transition hover:bg-cyan-300/10"
              >
                Retry
              </button>
            </div>
          ) : transactions.length === 0 ? (
            <p className="text-sm text-white/40">No reward activity yet.</p>
          ) : (
            <ul className="space-y-2">
              {transactions.map((tx) => (
                <li
                  key={tx.id}
                  className="flex items-center justify-between rounded-xl border border-white/5 bg-white/[.02] px-4 py-3"
                >
                  <div>
                    <p className="text-sm font-medium text-white/80">
                      {tx.reason || tx.type}
                    </p>
                    <p className="text-[11px] text-white/35">
                      {tx.type} · balance {tx.balanceAfter}
                    </p>
                  </div>
                  <span
                    className={`text-sm font-semibold ${
                      tx.points >= 0 ? "text-emerald-300" : "text-red-300"
                    }`}
                  >
                    {tx.points >= 0 ? "+" : ""}
                    {tx.points}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
    </main>
  );
}
