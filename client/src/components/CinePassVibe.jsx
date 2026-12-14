import React from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { CheckCircle2, Loader2, Sparkles } from "lucide-react";
import toast from "react-hot-toast";
import { Link } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import { getMovieVibe, getReviewEligibility, submitMovieVibe } from "../lib/reviews";

const OPTIONS = [
  { value: "SKIP", label: "Skip", hint: "Not worth the cinema trip", color: "#F05B78" },
  { value: "TIMEPASS", label: "Timepass", hint: "An okay, casual watch", color: "#F5A623" },
  { value: "GO_FOR_IT", label: "Go for it", hint: "Worth watching on the big screen", color: "#16C79A" },
  { value: "PERFECTION", label: "Perfection", hint: "A truly memorable experience", color: "#A855F7" },
];

export default function CinePassVibe({ movieId }) {
  const { isAuthenticated, user } = useAuth();
  const vibeQueryKey = ["movie-vibe", movieId, isAuthenticated ? user?.id : "anonymous"];
  const queryClient = useQueryClient();
  const vibeQuery = useQuery({
    queryKey: vibeQueryKey,
    queryFn: () => getMovieVibe(movieId),
    enabled: Boolean(movieId),
    staleTime: 60_000,
  });
  const eligibilityQuery = useQuery({
    queryKey: ["review-eligibility", movieId],
    queryFn: () => getReviewEligibility(movieId),
    enabled: Boolean(movieId) && isAuthenticated,
    staleTime: 30_000,
  });
  const eligibility = eligibilityQuery.data || [];
  const [bookingId, setBookingId] = React.useState("");
  React.useEffect(() => {
    setBookingId(eligibility.length ? String(eligibility[0].bookingId) : "");
  }, [movieId, eligibility]);

  const mutation = useMutation({
    mutationFn: (verdict) => submitMovieVibe(movieId, { verdict, bookingId: Number(bookingId) }),
    onSuccess: (data) => {
      queryClient.setQueryData(vibeQueryKey, data);
      queryClient.invalidateQueries({ queryKey: vibeQueryKey });
      toast.success("Your CinePass Vibe has been saved.");
    },
    onError: (error) => toast.error(error.message || "Unable to save your vibe."),
  });

  const summary = vibeQuery.data;
  const total = Number(summary?.totalVotes || 0);

  return (
    <section className="mx-auto mt-10 max-w-[1200px] px-5 sm:px-8 lg:px-12" aria-labelledby="cinepass-vibe-title">
      <div className="overflow-hidden rounded-2xl border border-[var(--border)] bg-[var(--surface)] p-5 shadow-[0_18px_55px_-38px_rgba(8,185,245,0.45)] sm:p-7">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <p className="flex items-center gap-2 text-xs font-semibold uppercase tracking-[0.18em] text-[var(--brand-text)]"><Sparkles size={14}/> Audience pulse</p>
            <h2 id="cinepass-vibe-title" className="mt-2 text-2xl font-bold text-[var(--text-primary)] sm:text-3xl">CinePass Vibe</h2>
            <p className="mt-1 text-sm text-[var(--text-secondary)]">Cinema is an experience. Tell the community how this movie felt.</p>
          </div>
          <div className="rounded-xl bg-[var(--surface-soft)] px-3 py-2 text-right">
            <p className="text-2xl font-bold tabular-nums text-[var(--text-primary)]">{total.toLocaleString("en-IN")}</p>
            <p className="text-[10px] uppercase tracking-wider text-[var(--text-muted)]">Verified votes</p>
          </div>
        </div>

        {vibeQuery.isLoading ? (
          <div className="mt-6 flex items-center gap-2 text-sm text-[var(--text-muted)]"><Loader2 size={16} className="animate-spin"/> Loading audience vibe…</div>
        ) : vibeQuery.isError ? (
          <div className="mt-6 flex items-center justify-between gap-3 text-sm text-[var(--text-secondary)]"><span>Audience vibe is temporarily unavailable.</span><button type="button" onClick={() => vibeQuery.refetch()} className="text-[var(--brand-text)]">Try again</button></div>
        ) : (
          <div className="mt-6 grid gap-5 lg:grid-cols-[minmax(0,1.2fr)_minmax(280px,0.8fr)]">
            <div className="space-y-3">
              {OPTIONS.map((option) => {
                const item = summary?.breakdown?.find((entry) => entry.verdict === option.value);
                const count = Number(item?.votes || 0);
                const percentage = Number(item?.percentage || 0);
                return (
                  <div key={option.value} className="space-y-1.5">
                    <div className="flex items-center justify-between gap-3 text-sm">
                      <span className="font-semibold text-[var(--text-primary)]">{option.label}</span>
                      <span className="tabular-nums text-[var(--text-secondary)]">{percentage.toFixed(1)}% <span className="text-[var(--text-muted)]">({count.toLocaleString("en-IN")})</span></span>
                    </div>
                    <div className="h-2.5 overflow-hidden rounded-full bg-[var(--surface-soft)]">
                      <div className="h-full rounded-full transition-[width] duration-500" style={{ width: `${percentage}%`, backgroundColor: option.color }}/>
                    </div>
                  </div>
                );
              })}
              <p className="pt-1 text-xs text-[var(--text-muted)]">{total < 10 ? "Early audience pulse — results become more representative as more verified viewers vote." : "Based on completed, paid CinePass theatre bookings."}</p>
            </div>

            <div className="rounded-xl border border-[var(--border)] bg-[var(--surface-soft)] p-4">
              <p className="text-sm font-semibold text-[var(--text-primary)]">What's your vibe?</p>
              <p className="mt-1 text-xs text-[var(--text-muted)]">Only customers with a completed, paid booking can vote. You can change your choice later.</p>
              {!isAuthenticated ? (
                <Link to="/login" className="mt-4 inline-flex min-h-10 items-center rounded-lg bg-[var(--brand)] px-4 text-sm font-semibold text-white">Sign in to vote</Link>
              ) : eligibilityQuery.isLoading ? (
                <div className="mt-4 flex items-center gap-2 text-xs text-[var(--text-muted)]"><Loader2 size={14} className="animate-spin"/> Checking booking eligibility…</div>
              ) : eligibility.length === 0 ? (
                <p className="mt-4 rounded-lg border border-[var(--border)] p-3 text-xs text-[var(--text-secondary)]">Vote after attending a CinePass theatre show for this movie.</p>
              ) : (
                <>
                  {eligibility.length > 1 && (
                    <label className="mt-3 block text-xs text-[var(--text-secondary)]">Choose completed booking
                      <select value={bookingId} onChange={(event) => setBookingId(event.target.value)} className="mt-1 min-h-10 w-full rounded-lg border border-[var(--border)] bg-[var(--surface)] px-2 text-sm text-[var(--text-primary)]">
                        {eligibility.map((booking) => <option key={booking.bookingId} value={booking.bookingId}>{booking.theatreName || "Theatre"} · {new Date(booking.showTime).toLocaleDateString("en-IN")}</option>)}
                      </select>
                    </label>
                  )}
                  <div className="mt-3 grid grid-cols-2 gap-2">
                    {OPTIONS.map((option) => {
                      const selected = summary?.myVerdict === option.value;
                      return (
                        <button key={option.value} type="button" disabled={mutation.isPending || !bookingId} onClick={() => mutation.mutate(option.value)} aria-pressed={selected} className={`min-h-[76px] rounded-xl border p-3 text-left transition hover:-translate-y-0.5 disabled:cursor-not-allowed disabled:opacity-50 ${selected ? "border-[var(--brand)] bg-[var(--brand-subtle)]" : "border-[var(--border)] bg-[var(--surface)]"}`}>
                          <span className="flex items-center justify-between gap-1 text-sm font-bold" style={{ color: option.color }}>{option.label}{selected && <CheckCircle2 size={15}/>}</span>
                          <span className="mt-1 block text-[10px] leading-4 text-[var(--text-muted)]">{option.hint}</span>
                        </button>
                      );
                    })}
                  </div>
                  {mutation.isPending && <p className="mt-2 flex items-center gap-2 text-xs text-[var(--text-muted)]"><Loader2 size={13} className="animate-spin"/> Saving your vibe…</p>}
                </>
              )}
            </div>
          </div>
        )}
      </div>
    </section>
  );
}
