import React from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Armchair, Check, CheckCircle2, Clapperboard, Loader2, MessageSquareText, Rocket, Send, ShieldCheck, Sparkles, Star, ThumbsDown } from "lucide-react";
import toast from "react-hot-toast";
import { Link } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import { getMovieVibe, getMyMovieReview, getReviewEligibility, submitMovieReview, submitMovieVibe } from "../lib/reviews";

const OPTIONS = [
  { value: "SKIP", label: "Skip", short: "Not worth it", hint: "Not worth the cinema trip", Icon: ThumbsDown, color: "#fb7185", tone: "rose" },
  { value: "TIMEPASS", label: "Timepass", short: "Okay watch", hint: "An easy, casual watch", Icon: Armchair, color: "#fbbf24", tone: "amber" },
  { value: "GO_FOR_IT", label: "Go For It", short: "Definitely worth it", hint: "Worth it on the big screen", Icon: Rocket, color: "#22d3ee", tone: "cyan" },
  { value: "PERFECTION", label: "Perfection", short: "Memorable experience", hint: "A truly memorable experience", Icon: Star, color: "#c084fc", tone: "violet" },
];

const TONES = {
  rose: "border-rose-400/35 bg-rose-500/[.06] text-rose-700 dark:text-rose-300 hover:border-rose-400/80 hover:bg-rose-500/[.12]",
  amber: "border-amber-400/35 bg-amber-500/[.06] text-amber-700 dark:text-amber-300 hover:border-amber-400/80 hover:bg-amber-500/[.12]",
  cyan: "border-cyan-400/35 bg-cyan-500/[.06] text-cyan-700 dark:text-cyan-300 hover:border-cyan-400/80 hover:bg-cyan-500/[.12]",
  violet: "border-violet-400/35 bg-violet-500/[.06] text-violet-700 dark:text-violet-300 hover:border-violet-400/80 hover:bg-violet-500/[.12]",
};

export default function CinePassVibe({ movieId }) {
  const { isAuthenticated, user } = useAuth();
  const viewerKey = isAuthenticated ? user?.id ?? "signed-in" : "anonymous";
  const vibeQueryKey = ["movie-vibe", movieId, viewerKey];
  const queryClient = useQueryClient();
  const vibeQuery = useQuery({ queryKey: vibeQueryKey, queryFn: () => getMovieVibe(movieId), enabled: Boolean(movieId), staleTime: 30_000 });
  const eligibilityQuery = useQuery({
    queryKey: ["review-eligibility", movieId, viewerKey],
    queryFn: () => getReviewEligibility(movieId),
    enabled: Boolean(movieId) && isAuthenticated,
    staleTime: 30_000,
  });
  const eligibility = React.useMemo(() => eligibilityQuery.data || [], [eligibilityQuery.data]);
  const [bookingId, setBookingId] = React.useState("");
  const [reviewOpen, setReviewOpen] = React.useState(false);
  const [reviewText, setReviewText] = React.useState("");
  const [reviewRating, setReviewRating] = React.useState(5);
  const [reviewSpoiler, setReviewSpoiler] = React.useState(false);
  const myReviewQuery = useQuery({
    queryKey: ["my-movie-review", movieId, viewerKey],
    queryFn: () => getMyMovieReview(movieId),
    enabled: Boolean(movieId) && isAuthenticated,
    staleTime: 15_000,
  });
  const existingReview = myReviewQuery.data || null;

  React.useEffect(() => {
    if (!existingReview) return;
    setReviewText(existingReview.reviewText || "");
    setReviewRating(Number(existingReview.overallRating || 5));
    setReviewSpoiler(Boolean(existingReview.spoiler));
  }, [existingReview?.id, existingReview?.updatedAt]);

  const reviewMutation = useMutation({
    mutationFn: () => submitMovieReview(movieId, {
      overallRating: reviewRating,
      storyRating: null,
      actingRating: null,
      directionRating: null,
      visualsRating: null,
      musicRating: null,
      reviewText: reviewText.trim(),
      spoiler: reviewSpoiler,
      bookingId: null,
      verifiedAttendance: false,
    }, existingReview?.id),
    onSuccess: (saved) => {
      queryClient.setQueryData(["my-movie-review", movieId, viewerKey], saved);
      queryClient.invalidateQueries({ queryKey: ["my-reviews"] });
      queryClient.invalidateQueries({ queryKey: ["movie-reviews", movieId] });
      setReviewOpen(false);
      toast.success(existingReview ? "Your review was updated and sent for moderation." : "Your review was submitted for moderation.");
    },
    onError: (error) => toast.error(error?.message || "Unable to submit your review."),
  });
  React.useEffect(() => setBookingId(eligibility.length ? String(eligibility[0].bookingId) : ""), [movieId, eligibility]);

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
  const selected = OPTIONS.find((option) => option.value === summary?.myVerdict);

  return (
    <section className="mx-auto mt-8 w-full max-w-[1200px] px-4 sm:mt-10 sm:px-6 lg:px-8" aria-labelledby="cinepass-vibe-title">
      <div className="relative isolate overflow-hidden rounded-[24px] border border-violet-400/25 bg-[var(--surface)] p-4 shadow-[0_20px_70px_-42px_rgba(139,92,246,.5)] sm:rounded-[28px] sm:p-6 lg:p-7">
        <div aria-hidden="true" className="pointer-events-none absolute -right-24 -top-28 -z-10 h-64 w-64 rounded-full bg-violet-500/10 blur-3xl" />
        <div aria-hidden="true" className="pointer-events-none absolute -bottom-32 left-1/3 -z-10 h-56 w-56 rounded-full bg-cyan-400/[.08] blur-3xl" />

        <header className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex min-w-0 items-center gap-3">
            <span className="grid h-10 w-10 shrink-0 place-items-center rounded-2xl border border-violet-400/30 bg-gradient-to-br from-violet-500/20 to-fuchsia-500/10 text-violet-600 dark:text-violet-300"><Clapperboard size={20} /></span>
            <div>
              <p className="flex items-center gap-1.5 text-[10px] font-bold uppercase tracking-[.2em] text-violet-600 dark:text-violet-300"><Sparkles size={12} /> Community verdict</p>
              <h2 id="cinepass-vibe-title" className="mt-0.5 text-xl font-extrabold tracking-tight text-[var(--text-primary)] sm:text-2xl">CinePass Vibe</h2>
            </div>
          </div>
          <div className="rounded-xl border border-[var(--border)] bg-[var(--surface-soft)] px-3 py-2 text-right">
            <p className="text-lg font-extrabold leading-5 tabular-nums text-[var(--text-primary)] sm:text-xl">{total.toLocaleString("en-IN")}</p>
            <p className="mt-0.5 text-[9px] font-semibold uppercase tracking-[.14em] text-[var(--text-muted)]">Eligible ticket votes</p>
          </div>
        </header>

        <div className="mt-5 flex flex-wrap items-center justify-between gap-2">
          <p className="text-sm font-semibold text-[var(--text-primary)] sm:text-base">What did you feel about this movie?</p>
          {selected && <span className="inline-flex items-center gap-1.5 rounded-full border border-[var(--border)] bg-[var(--surface-soft)] px-2.5 py-1 text-[10px] font-semibold text-[var(--text-secondary)]"><CheckCircle2 size={12} className="text-emerald-500" /> Your vote: {selected.label}</span>}
        </div>

        <div className="mt-4 rounded-2xl border border-violet-400/20 bg-gradient-to-r from-violet-500/[.06] to-cyan-500/[.05] p-4 sm:p-5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-2">
              <MessageSquareText size={18} className="text-violet-500" />
              <div>
                <p className="text-sm font-bold text-[var(--text-primary)]">Write a movie review</p>
                <p className="text-[11px] text-[var(--text-muted)]">Share your thoughts with the CinePass community.</p>
              </div>
            </div>
            {!isAuthenticated ? (
              <Link to="/login" className="inline-flex min-h-10 items-center justify-center rounded-xl bg-violet-600 px-4 text-xs font-bold text-white transition hover:bg-violet-500">Sign in to write a review</Link>
            ) : (
              <button type="button" onClick={() => setReviewOpen((open) => !open)} className="inline-flex min-h-10 items-center justify-center gap-2 rounded-xl border border-violet-400/30 bg-violet-500/10 px-4 text-xs font-bold text-violet-700 transition hover:bg-violet-500/20 dark:text-violet-200">
                <MessageSquareText size={14} /> {reviewOpen ? "Close review form" : existingReview ? "Edit your review" : "Write a review"}
              </button>
            )}
          </div>
          {isAuthenticated && myReviewQuery.isLoading && <p className="mt-3 text-xs text-[var(--text-muted)]">Checking your existing review…</p>}
          {isAuthenticated && myReviewQuery.isError && <p role="alert" className="mt-3 text-xs text-rose-500">Could not check your previous review. Please retry before submitting.</p>}
          {reviewOpen && isAuthenticated && (
            <form className="mt-4 space-y-3 border-t border-[var(--border)] pt-4" onSubmit={(event) => { event.preventDefault(); if (!reviewText.trim()) { toast.error("Please write your review first."); return; } if (reviewText.trim().length > 2000) { toast.error("Your review must be 2,000 characters or fewer."); return; } reviewMutation.mutate(); }}>
              <fieldset>
                <legend className="mb-2 text-xs font-semibold text-[var(--text-primary)]">Your movie rating</legend>
                <div className="flex items-center gap-1.5" role="group" aria-label="Choose a rating from one to five stars">
                  {[1, 2, 3, 4, 5].map((rating) => (
                    <button key={rating} type="button" onClick={() => setReviewRating(rating)} aria-label={`Rate ${rating} out of 5`} aria-pressed={reviewRating === rating} className="rounded-lg p-1.5 transition hover:scale-110 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-violet-400">
                      <Star size={23} fill={rating <= reviewRating ? "currentColor" : "none"} className={rating <= reviewRating ? "text-amber-400" : "text-[var(--text-muted)]"} />
                    </button>
                  ))}
                  <span className="ml-2 text-xs font-semibold text-[var(--text-secondary)]">{reviewRating}/5</span>
                </div>
              </fieldset>
              <label className="block text-xs font-semibold text-[var(--text-primary)]" htmlFor={`cinepass-review-${movieId}`}>Your review
                <textarea id={`cinepass-review-${movieId}`} value={reviewText} onChange={(event) => setReviewText(event.target.value)} maxLength={2000} rows={5} placeholder="What did you think about the story, performances, music, visuals, or overall experience?" className="mt-2 w-full resize-y rounded-xl border border-[var(--border)] bg-[var(--surface)] px-3 py-3 text-sm font-normal leading-6 text-[var(--text-primary)] outline-none transition placeholder:text-[var(--text-muted)] focus:border-violet-400 focus:ring-2 focus:ring-violet-400/20" required />
              </label>
              <div className="flex flex-wrap items-center justify-between gap-3">
                <label className="inline-flex items-center gap-2 text-xs text-[var(--text-secondary)]"><input type="checkbox" checked={reviewSpoiler} onChange={(event) => setReviewSpoiler(event.target.checked)} className="h-4 w-4 accent-violet-500" /> Contains spoilers</label>
                <span className="text-[10px] tabular-nums text-[var(--text-muted)]">{reviewText.length}/2000</span>
              </div>
              <p className="text-[10px] leading-relaxed text-[var(--text-muted)]">Reviews are submitted for moderation before public display. A theatre booking is not required to share a general audience review. Verified-attendance status is assigned only by the server.</p>
              <div className="flex flex-wrap justify-end gap-2">
                <button type="button" onClick={() => setReviewOpen(false)} className="min-h-10 rounded-xl border border-[var(--border)] px-4 text-xs font-semibold text-[var(--text-secondary)] hover:bg-[var(--surface-soft)]">Cancel</button>
                <button type="submit" disabled={reviewMutation.isPending || !reviewText.trim() || myReviewQuery.isLoading || myReviewQuery.isError} className="inline-flex min-h-10 items-center justify-center gap-2 rounded-xl bg-violet-600 px-4 text-xs font-bold text-white transition hover:bg-violet-500 disabled:cursor-not-allowed disabled:opacity-50">
                  {reviewMutation.isPending ? <Loader2 size={14} className="animate-spin" /> : <Send size={14} />}
                  {reviewMutation.isPending ? "Submitting…" : existingReview ? "Update review" : "Submit review"}
                </button>
              </div>
            </form>
          )}
          {existingReview && !reviewOpen && <p className="mt-3 text-[11px] text-[var(--text-muted)]">Your review status: <span className="font-semibold text-[var(--text-secondary)]">{existingReview.status || "Submitted"}</span>. You can edit it while signed in.</p>}
        </div>

        {vibeQuery.isLoading ? (
          <div className="mt-5 flex min-h-32 items-center justify-center gap-2 text-sm text-[var(--text-muted)]" role="status"><Loader2 size={17} className="animate-spin" /> Loading audience vibe…</div>
        ) : vibeQuery.isError ? (
          <div className="mt-5 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-[var(--border)] bg-[var(--surface-soft)] p-4 text-sm text-[var(--text-secondary)]" role="alert">
            <span>Audience vibe is temporarily unavailable.</span>
            <button type="button" onClick={() => vibeQuery.refetch()} className="rounded-lg px-3 py-2 font-semibold text-[var(--brand-text)] transition hover:bg-[var(--brand-subtle)]">Try again</button>
          </div>
        ) : (
          <>
            <div className="mt-4 grid grid-cols-2 gap-2.5 sm:gap-3 lg:grid-cols-4">
              {OPTIONS.map(({ value, label, short, hint, Icon, color, tone }, index) => {
                const isSelected = summary?.myVerdict === value;
                return (
                  <button
                    key={value}
                    type="button"
                    disabled={!isAuthenticated || !eligibility.length || !bookingId || mutation.isPending || eligibilityQuery.isLoading || eligibilityQuery.isError}
                    onClick={() => mutation.mutate(value)}
                    aria-pressed={isSelected}
                    aria-label={`${label}. ${hint}`}
                    title={!isAuthenticated ? "Sign in to vote" : !eligibility.length ? "Vote after your booked show has ended" : hint}
                    style={{ "--vibe-color": color, animationDelay: `${index * 70}ms` }}
                    className={`group relative flex min-h-[116px] flex-col items-center justify-center overflow-hidden rounded-2xl border p-3 text-center opacity-0 transition-all duration-300 ease-out hover:-translate-y-1 hover:shadow-lg focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-violet-400 focus-visible:ring-offset-2 focus-visible:ring-offset-[var(--surface)] disabled:cursor-default disabled:opacity-100 disabled:hover:translate-y-0 sm:min-h-[132px] sm:rounded-[20px] sm:p-4 cine-vibe-enter ${TONES[tone]} ${isSelected ? "border-[var(--vibe-color)] bg-[var(--vibe-color)]/15 ring-1 ring-[var(--vibe-color)]/40 shadow-lg" : ""}`}
                  >
                    <span aria-hidden="true" className="pointer-events-none absolute inset-x-5 top-0 h-px bg-gradient-to-r from-transparent via-[var(--vibe-color)] to-transparent opacity-0 transition-opacity duration-300 group-hover:opacity-100" />
                    <span className="mb-2 grid h-9 w-9 place-items-center rounded-xl bg-[var(--vibe-color)]/10 transition-transform duration-300 group-hover:scale-110 sm:h-10 sm:w-10"><Icon size={22} strokeWidth={1.9} style={{ color }} /></span>
                    <span className="text-xs font-extrabold leading-tight sm:text-sm">{label}</span>
                    <span className="mt-1 text-[10px] leading-snug opacity-75 sm:text-[11px]">{short}</span>
                    {isSelected && <span className="absolute right-2 top-2"><Check size={13} strokeWidth={3} /></span>}
                  </button>
                );
              })}
            </div>

            <div className="mt-5 rounded-2xl border border-[var(--border)] bg-[var(--surface-soft)]/80 p-4 sm:p-5">
              <div className="mb-3 flex flex-wrap items-end justify-between gap-2">
                <div><p className="text-sm font-bold text-[var(--text-primary)]">Audience Vibe Distribution</p><p className="mt-0.5 text-[10px] text-[var(--text-muted)]">A live snapshot of eligible ticket holders</p></div>
                <span className="text-xs font-bold tabular-nums text-[var(--text-secondary)]">{total.toLocaleString("en-IN")} {total === 1 ? "vote" : "votes"}</span>
              </div>
              <div className="space-y-2.5" aria-label="Audience vote distribution">
                {OPTIONS.map((option) => {
                  const item = summary?.breakdown?.find((entry) => entry.verdict === option.value);
                  const percentage = Math.min(100, Math.max(0, Number(item?.percentage || 0)));
                  return (
                    <div key={option.value} className="grid grid-cols-[76px_minmax(0,1fr)_42px] items-center gap-2 sm:grid-cols-[92px_minmax(0,1fr)_52px] sm:gap-3">
                      <span className="truncate text-[10px] font-semibold text-[var(--text-secondary)] sm:text-xs">{option.label}</span>
                      <div className="h-2.5 overflow-hidden rounded-full bg-[var(--border)]/70 sm:h-3" role="progressbar" aria-label={`${option.label} votes`} aria-valuemin={0} aria-valuemax={100} aria-valuenow={percentage}>
                        <div className="h-full rounded-full transition-[width] duration-1000 ease-out" style={{ width: `${percentage}%`, background: `linear-gradient(90deg, ${option.color}bb, ${option.color})`, boxShadow: `0 0 12px ${option.color}55` }} />
                      </div>
                      <span className="text-right text-[10px] font-bold tabular-nums text-[var(--text-primary)] sm:text-xs">{Math.round(percentage)}%</span>
                    </div>
                  );
                })}
              </div>
              <div className="mt-3 flex flex-wrap items-center justify-between gap-2 border-t border-[var(--border)] pt-3">
                <p className="text-[10px] leading-relaxed text-[var(--text-muted)]">{total < 10 ? "Early audience pulse — results grow more representative as verified viewers vote." : "Only paid, confirmed tickets for shows that have ended can vote."}</p>
                <span className="inline-flex shrink-0 items-center gap-1 text-[10px] font-semibold text-emerald-600 dark:text-emerald-400"><ShieldCheck size={12} /> Verified audience</span>
              </div>
            </div>

            <div className="mt-4 flex flex-col gap-3 rounded-2xl border border-violet-400/20 bg-gradient-to-r from-violet-500/[.07] via-transparent to-cyan-500/[.06] p-3.5 sm:flex-row sm:items-center sm:justify-between sm:px-4">
              <div><p className="text-xs font-bold text-[var(--text-primary)]">Your vote helps the next moviegoer.</p><p className="mt-0.5 text-[10px] leading-relaxed text-[var(--text-muted)]">One vote per movie. One vote per movie. Update your verdict anytime after your booked show has ended.</p></div>
              {!isAuthenticated ? (
                <Link to="/login" className="inline-flex min-h-10 shrink-0 items-center justify-center rounded-xl bg-gradient-to-r from-violet-600 to-fuchsia-600 px-4 text-xs font-bold text-white shadow-lg shadow-violet-600/20 transition hover:-translate-y-0.5">Sign in to vote</Link>
              ) : eligibilityQuery.isError ? (
                <div className="flex flex-wrap items-center gap-2 text-[10px] text-rose-500" role="alert"><span>Could not verify your booking eligibility.</span><button type="button" onClick={() => eligibilityQuery.refetch()} className="font-bold underline">Retry</button></div>
              ) : eligibilityQuery.isLoading ? (
                <span className="inline-flex min-h-10 items-center gap-2 text-xs text-[var(--text-muted)]" role="status"><Loader2 size={14} className="animate-spin" /> Checking your booking…</span>
              ) : eligibility.length === 0 ? (
                <span className="inline-flex min-h-10 items-center gap-2 text-[10px] font-medium text-[var(--text-muted)]"><ShieldCheck size={14} /> Vote after attending a CinePass theatre show.</span>
              ) : (
                <div className="flex w-full shrink-0 flex-col gap-2 sm:w-auto sm:min-w-[210px]">
                  {eligibility.length > 1 && <label className="text-[10px] font-semibold text-[var(--text-secondary)]">Select attended booking
                    <select value={bookingId} onChange={(event) => setBookingId(event.target.value)} className="mt-1 min-h-9 w-full rounded-lg border border-[var(--border)] bg-[var(--surface)] px-2 text-xs text-[var(--text-primary)]">
                      {eligibility.map((booking) => <option key={booking.bookingId} value={booking.bookingId}>{booking.theatreName || "Theatre"} · {new Date(booking.showTime).toLocaleDateString("en-IN")}</option>)}
                    </select>
                  </label>}
                  <span className="inline-flex min-h-9 items-center justify-center gap-1.5 rounded-lg border border-emerald-500/25 bg-emerald-500/[.07] px-3 text-[10px] font-semibold text-emerald-700 dark:text-emerald-300">{mutation.isPending ? <Loader2 size={13} className="animate-spin" /> : <ShieldCheck size={13} />}{mutation.isPending ? "Saving your vibe…" : "Eligible to vote"}</span>
                </div>
              )}
            </div>
          </>
        )}
      </div>
      <style>{`
        @keyframes cine-vibe-enter { from { opacity: 0; transform: translateY(10px) scale(.985); } to { opacity: 1; transform: translateY(0) scale(1); } }
        .cine-vibe-enter { animation: cine-vibe-enter .5s ease both; }
        @media (prefers-reduced-motion: reduce) { .cine-vibe-enter { animation: none; opacity: 1; } }
      `}</style>
    </section>
  );
}
