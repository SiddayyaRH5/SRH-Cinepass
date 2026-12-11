import React from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import {
  AlertTriangle,
  ChevronLeft,
  ChevronRight,
  Loader2,
  MessageSquareText,
  Send,
  ShieldCheck,
  Star,
  ThumbsUp,
} from "lucide-react";
import toast from "react-hot-toast";

import { useAuth } from "../context/AuthContext";
import {
  deleteMovieReview,
  getMovieReviews,
  getMovieReviewSummary,
  getMyMovieReview,
  getReviewEligibility,
  reportMovieReview,
  submitMovieReview,
  toggleReviewHelpful,
} from "../lib/reviews";

const CATEGORY_FIELDS = [
  ["storyRating", "Story"],
  ["actingRating", "Acting"],
  ["directionRating", "Direction"],
  ["visualsRating", "Visuals"],
  ["musicRating", "Music"],
];

const EMPTY_FORM = {
  overallRating: "5",
  storyRating: "",
  actingRating: "",
  directionRating: "",
  visualsRating: "",
  musicRating: "",
  reviewText: "",
  spoiler: false,
  bookingId: "",
};

function ratingText(value) {
  return Number(value || 0).toFixed(1);
}

function reviewErrorMessage(error, fallback, publicRequest = false) {
  if (error?.status === 401) {
    return "Your session has expired. Sign in again to manage your reviews.";
  }
  if (error?.status === 403) {
    return publicRequest
      ? "The server denied access to published reviews (HTTP 403)."
      : "You do not have permission to perform this review action (HTTP 403). Only the review's author can manage it.";
  }
  if (error?.status === 404) {
    return "This movie or review could not be found.";
  }
  if (error?.status === 429) {
    return error.message || "Too many review actions. Please try again shortly.";
  }
  if (error?.status >= 500) {
    return "The review service is unavailable right now. Please try again shortly.";
  }
  if (!error?.status && error instanceof TypeError) {
    return "Could not reach the review service. Check your connection and try again.";
  }
  return error?.message || fallback;
}

function RatingSelect({ label, value, onChange, required = false }) {
  return (
    <label className="grid gap-1 text-xs text-white/55">
      <span>{label}{required ? " *" : ""}</span>
      <select
        value={value}
        onChange={onChange}
        required={required}
        className="rounded-lg border border-white/10 bg-[#111720] px-3 py-2 text-sm text-white outline-none focus:border-cyan-300/50"
      >
        {!required && <option value="">Not rated</option>}
        {[1, 2, 3, 4, 5].map((rating) => (
          <option value={rating} key={rating}>{rating} / 5</option>
        ))}
      </select>
    </label>
  );
}

export default function MovieReviews({ movieId }) {
  const { isAuthenticated } = useAuth();
  const queryClient = useQueryClient();
  const [page, setPage] = React.useState(0);
  const [form, setForm] = React.useState(EMPTY_FORM);
  const [reportingId, setReportingId] = React.useState(null);
  const [reportReason, setReportReason] = React.useState("INAPPROPRIATE");
  const [revealed, setRevealed] = React.useState({});

  const summaryQuery = useQuery({
    queryKey: ["reviews", movieId, "summary"],
    queryFn: () => getMovieReviewSummary(movieId),
    enabled: Boolean(movieId),
    staleTime: 60_000,
  });
  const reviewsQuery = useQuery({
    queryKey: ["reviews", movieId, page],
    queryFn: () => getMovieReviews(movieId, page),
    enabled: Boolean(movieId),
    staleTime: 30_000,
  });
  const mineQuery = useQuery({
    queryKey: ["reviews", movieId, "mine"],
    queryFn: () => getMyMovieReview(movieId),
    enabled: Boolean(movieId) && isAuthenticated,
  });
  const eligibilityQuery = useQuery({
    queryKey: ["reviews", movieId, "eligibility"],
    queryFn: () => getReviewEligibility(movieId),
    enabled: Boolean(movieId) && isAuthenticated,
  });

  React.useEffect(() => {
    const review = mineQuery.data;
    if (!review) {
      setForm(EMPTY_FORM);
      return;
    }
    setForm({
      overallRating: String(review.overallRating || 5),
      storyRating: review.storyRating ? String(review.storyRating) : "",
      actingRating: review.actingRating ? String(review.actingRating) : "",
      directionRating: review.directionRating ? String(review.directionRating) : "",
      visualsRating: review.visualsRating ? String(review.visualsRating) : "",
      musicRating: review.musicRating ? String(review.musicRating) : "",
      reviewText: review.reviewText || "",
      spoiler: Boolean(review.spoiler),
      bookingId: review.bookingId ? String(review.bookingId) : "",
    });
  }, [mineQuery.data]);

  React.useEffect(() => {
    if (window.location.hash === "#audience-reviews") {
      document.getElementById("audience-reviews")?.scrollIntoView({ behavior: "smooth" });
    }
  }, [reviewsQuery.isSuccess]);

  const submitMutation = useMutation({
    mutationFn: (payload) => submitMovieReview(
      movieId,
      payload,
      mineQuery.data?.id
    ),
    onSuccess: () => {
      toast.success("Review submitted for moderation.");
      queryClient.invalidateQueries({ queryKey: ["reviews", movieId] });
      queryClient.invalidateQueries({ queryKey: ["my-reviews"] });
    },
    onError: (error) => toast.error(reviewErrorMessage(error, "Unable to submit review.")),
  });

  const deleteMutation = useMutation({
    mutationFn: () => deleteMovieReview(mineQuery.data.id),
    onSuccess: () => {
      toast.success("Your review was removed.");
      queryClient.invalidateQueries({ queryKey: ["reviews", movieId] });
    },
    onError: (error) => toast.error(reviewErrorMessage(error, "Unable to remove review.")),
  });

  const voteMutation = useMutation({
    mutationFn: toggleReviewHelpful,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["reviews", movieId] }),
    onError: (error) => toast.error(reviewErrorMessage(error, "Unable to update helpful vote.")),
  });

  const reportMutation = useMutation({
    mutationFn: (reviewId) => reportMovieReview(reviewId, { reason: reportReason }),
    onSuccess: () => {
      setReportingId(null);
      toast.success("Report sent to the moderation team.");
    },
    onError: (error) => toast.error(reviewErrorMessage(error, "Unable to report review.")),
  });

  const updateForm = (key, value) => setForm((current) => ({ ...current, [key]: value }));
  const removeReview = () => {
    if (window.confirm("Remove your review? You can submit an updated review later.")) {
      deleteMutation.mutate();
    }
  };
  const submit = (event) => {
    event.preventDefault();
    submitMutation.mutate({
      overallRating: Number(form.overallRating),
      storyRating: form.storyRating ? Number(form.storyRating) : null,
      actingRating: form.actingRating ? Number(form.actingRating) : null,
      directionRating: form.directionRating ? Number(form.directionRating) : null,
      visualsRating: form.visualsRating ? Number(form.visualsRating) : null,
      musicRating: form.musicRating ? Number(form.musicRating) : null,
      reviewText: form.reviewText,
      spoiler: form.spoiler,
      bookingId: form.bookingId ? Number(form.bookingId) : null,
    });
  };

  const summary = summaryQuery.data;
  const reviewPage = reviewsQuery.data;
  const reviews = reviewPage?.reviews || [];
  const mine = mineQuery.data;
  const eligibility = eligibilityQuery.data || [];
  const ratingCards = [
    {
      label: "Overall audience",
      average: summary?.averageRating,
      count: summary?.reviewCount,
      explanation: "All published audience reviews.",
    },
    {
      label: "General audience",
      average: summary?.generalAverageRating,
      count: summary?.generalReviewCount,
      explanation: "Based on self-reported viewing experiences.",
    },
    {
      label: "Verified theatre audience",
      average: summary?.verifiedAverageRating,
      count: summary?.verifiedReviewCount,
      explanation: "Requires eligible theatre attendance confirmed by the server.",
    },
  ];

  return (
    <section id="audience-reviews" className="mx-auto mt-16 max-w-[1200px] px-5 pb-16 sm:px-8 lg:px-12">
      <div className="rounded-3xl border border-white/10 bg-[#0b1017] p-5 sm:p-8">
        <div className="flex flex-col justify-between gap-5 md:flex-row md:items-end">
          <div>
            <p className="flex items-center gap-2 text-xs font-semibold uppercase tracking-[.2em] text-cyan-300">
              <MessageSquareText size={15} /> Audience reviews
            </p>
            <h2 className="mt-2 text-2xl font-semibold text-white">What audiences think</h2>
            <p className="mt-1 text-sm text-white/45">Ratings and reviews from the CinePass community.</p>
          </div>
        </div>

        {summaryQuery.isError && (
          <div role="alert" className="mt-5 flex flex-wrap items-center gap-3 text-sm text-rose-300">
            <span>{reviewErrorMessage(summaryQuery.error, "Could not load review ratings.", true)}</span>
            <button type="button" onClick={() => summaryQuery.refetch()} className="underline">
              Retry ratings
            </button>
          </div>
        )}

        <div
          aria-label="Audience rating breakdown"
          className="mt-6 grid gap-3 md:grid-cols-3"
        >
          {ratingCards.map(({ label, average, count, explanation }, index) => (
            <article
              key={label}
              className={`rounded-2xl border px-4 py-4 ${
                index === 0
                  ? "border-amber-300/15 bg-amber-300/[.04]"
                  : "border-white/10 bg-white/[.025]"
              }`}
            >
              <p className="text-xs font-medium text-white/55">{label}</p>
              <div className="mt-2 flex items-center gap-2 text-amber-200">
                <Star size={17} fill="currentColor" />
                <span className="text-2xl font-semibold">
                  {summaryQuery.isLoading ? "—" : ratingText(average)}
                </span>
                <span className="text-xs text-white/35">/ 5</span>
              </div>
              <p className="mt-1 text-xs text-white/40">
                {count || 0} published review{count === 1 ? "" : "s"}
              </p>
              <p className="mt-2 text-xs leading-5 text-white/35">{explanation}</p>
            </article>
          ))}
        </div>
        <p className="mt-3 text-xs leading-5 text-white/35">
          General reviews are self-reported. Verified theatre badges are assigned by the backend after it confirms eligible attendance; reviewers cannot grant themselves verified status.
        </p>

        {isAuthenticated ? (
          <form onSubmit={submit} className="mt-8 rounded-2xl border border-cyan-300/15 bg-cyan-300/[.025] p-4 sm:p-6">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <h3 className="font-semibold text-white">
                  {mine ? (mine.status === "REMOVED" ? "Restore your review" : "Update your review") : "Write a review"}
                </h3>
                <p className="mt-1 text-xs leading-5 text-white/40">
                  Reviews are checked by moderators before they appear publicly.
                </p>
              </div>
              {mine?.status && mine.status !== "PUBLISHED" && (
                <span className="rounded-full bg-amber-200/10 px-3 py-1 text-[11px] font-medium text-amber-100">
                  {mine.status === "REMOVED" ? "Removed" : `Status: ${mine.status.toLowerCase()}`}
                </span>
              )}
            </div>

            {eligibility.length > 0 && (
              <label className="mt-5 grid gap-1 text-xs text-white/55">
                <span>Choose an eligible past screening to request a verified theatre review</span>
                <select
                  value={form.bookingId}
                  onChange={(event) => updateForm("bookingId", event.target.value)}
                  className="rounded-lg border border-white/10 bg-[#111720] px-3 py-2.5 text-sm text-white outline-none focus:border-cyan-300/50"
                >
                  <option value="">General audience review</option>
                  {eligibility.map((item) => (
                    <option value={item.bookingId} key={item.bookingId}>
                      {item.theatreName || "Theatre"} · {new Date(item.showTime).toLocaleDateString()}
                    </option>
                  ))}
                </select>
                <span className="text-white/35">
                  The backend rechecks attendance before assigning the verified badge.
                </span>
              </label>
            )}

            {eligibilityQuery.isError && (
              <div role="alert" className="mt-3 text-xs text-rose-300">
                {reviewErrorMessage(eligibilityQuery.error, "Could not verify past attendance.")}
                {" "}You can still submit a general review.
                <button type="button" onClick={() => eligibilityQuery.refetch()} className="ml-2 underline">
                  Retry attendance check
                </button>
              </div>
            )}
            {mineQuery.isError && (
              <p role="alert" className="mt-3 text-xs text-rose-300">
                {reviewErrorMessage(mineQuery.error, "Could not load your existing review.")}
                <button type="button" onClick={() => mineQuery.refetch()} className="ml-2 underline">
                  Retry
                </button>
              </p>
            )}

            <div className="mt-5 grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
              <RatingSelect
                label="Overall rating"
                value={form.overallRating}
                required
                onChange={(event) => updateForm("overallRating", event.target.value)}
              />
              {CATEGORY_FIELDS.map(([field, label]) => (
                <RatingSelect
                  key={field}
                  label={label}
                  value={form[field]}
                  onChange={(event) => updateForm(field, event.target.value)}
                />
              ))}
            </div>
            <label className="mt-4 grid gap-1 text-xs text-white/55">
              <span>Your review (optional)</span>
              <textarea
                value={form.reviewText}
                onChange={(event) => updateForm("reviewText", event.target.value)}
                maxLength={2000}
                rows={4}
                placeholder="Share your thoughts about the movie."
                className="resize-y rounded-xl border border-white/10 bg-[#111720] px-3 py-3 text-sm text-white outline-none placeholder:text-white/25 focus:border-cyan-300/50"
              />
              <span className="text-right text-[11px] text-white/30">{form.reviewText.length}/2000</span>
            </label>
            <label className="mt-3 flex items-center gap-2 text-xs text-white/55">
              <input
                type="checkbox"
                checked={form.spoiler}
                onChange={(event) => updateForm("spoiler", event.target.checked)}
                className="accent-cyan-300"
              />
              This review contains spoilers
            </label>
            <div className="mt-5 flex flex-wrap items-center gap-3">
              <button
                type="submit"
                disabled={submitMutation.isPending || mineQuery.isLoading || mineQuery.isError}
                className="inline-flex items-center gap-2 rounded-full bg-cyan-300 px-5 py-2.5 text-sm font-semibold text-slate-950 transition hover:bg-cyan-200 disabled:cursor-not-allowed disabled:opacity-50"
              >
                {submitMutation.isPending ? <Loader2 size={16} className="animate-spin" /> : <Send size={15} />}
                {mine ? "Submit update" : "Submit review"}
              </button>
              {mine && mine.status !== "REMOVED" && (
                <button
                  type="button"
                  disabled={deleteMutation.isPending}
                  onClick={removeReview}
                  className="rounded-full border border-rose-300/20 px-4 py-2.5 text-xs text-rose-200/80 transition hover:bg-rose-300/10 disabled:opacity-50"
                >
                  Remove my review
                </button>
              )}
            </div>
          </form>
        ) : (
          <div className="mt-8 rounded-2xl border border-white/10 bg-white/[.025] p-5 text-sm text-white/55">
            <Link to="/login" className="font-semibold text-cyan-200 hover:text-cyan-100">Sign in</Link>
            {" "}to write a review, mark one helpful, or report a concern.
          </div>
        )}

        <div className="mt-9">
          <div className="mb-4 flex items-center justify-between gap-3">
            <h3 className="font-semibold text-white">Latest reviews</h3>
            {reviewPage?.totalElements > 0 && (
              <span className="text-xs text-white/35">{reviewPage.totalElements} total</span>
            )}
          </div>
          {reviewsQuery.isLoading ? (
            <div className="flex items-center gap-2 py-10 text-sm text-white/40">
              <Loader2 size={16} className="animate-spin" /> Loading reviews...
            </div>
          ) : reviewsQuery.isError ? (
            <div role="alert" className="rounded-xl border border-rose-300/15 bg-rose-300/[.04] p-4 text-sm text-rose-200">
              {reviewErrorMessage(reviewsQuery.error, "Could not load reviews.", true)}
              <button type="button" onClick={() => reviewsQuery.refetch()} className="ml-3 underline">Retry reviews</button>
            </div>
          ) : reviews.length === 0 ? (
            <div className="rounded-2xl border border-dashed border-white/10 py-10 text-center text-sm text-white/40">
              <MessageSquareText size={22} className="mx-auto mb-2 text-white/25" />
              No published reviews yet.
            </div>
          ) : (
            <div className="space-y-3">
              {reviews.map((review) => {
                const hiddenSpoiler = review.spoiler && !revealed[review.id];
                return (
                  <article key={review.id} className="rounded-2xl border border-white/[.08] bg-white/[.02] p-4 sm:p-5">
                    <div className="flex flex-wrap items-center justify-between gap-3">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="font-medium text-white">{review.authorName || "CinePass member"}</span>
                        {review.verifiedAttendance && (
                          <span className="inline-flex items-center gap-1 rounded-full bg-emerald-300/10 px-2.5 py-1 text-[10px] font-semibold text-emerald-200">
                            <ShieldCheck size={12} /> Verified attendance
                          </span>
                        )}
                        {!review.verifiedAttendance && (
                          <span className="rounded-full bg-white/[.06] px-2.5 py-1 text-[10px] font-medium text-white/50">
                            General audience
                          </span>
                        )}
                        {review.ownReview && review.status && (
                          <span className="rounded-full bg-amber-200/10 px-2.5 py-1 text-[10px] text-amber-100">
                            {review.status === "PUBLISHED"
                              ? "Published"
                              : review.status.toLowerCase()}
                          </span>
                        )}
                      </div>
                      <span className="inline-flex items-center gap-1 text-sm font-semibold text-amber-200">
                        <Star size={14} fill="currentColor" /> {review.overallRating}/5
                      </span>
                    </div>
                    {review.spoiler && (
                      <p className="mt-3 flex items-center gap-1.5 text-xs text-amber-100/70">
                        <AlertTriangle size={13} /> Spoiler marked
                      </p>
                    )}
                    {CATEGORY_FIELDS.some(([field]) => review[field] != null) && (
                      <div className="mt-3 flex flex-wrap gap-2">
                        {CATEGORY_FIELDS.filter(([field]) => review[field] != null).map(([field, label]) => (
                          <span
                            key={field}
                            className="rounded-full border border-white/[.08] px-2.5 py-1 text-[10px] text-white/45"
                          >
                            {label} {review[field]}/5
                          </span>
                        ))}
                      </div>
                    )}
                    {hiddenSpoiler ? (
                      <button
                        type="button"
                        onClick={() => setRevealed((state) => ({ ...state, [review.id]: true }))}
                        className="mt-3 rounded-lg border border-amber-200/20 px-3 py-2 text-xs text-amber-100 hover:bg-amber-200/10"
                      >
                        Show spoiler review
                      </button>
                    ) : review.reviewText ? (
                      <p className="mt-3 whitespace-pre-wrap text-sm leading-6 text-white/70">{review.reviewText}</p>
                    ) : null}
                    <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-white/[.06] pt-3">
                      <span className="text-[11px] text-white/30">
                        {review.createdAt ? new Date(review.createdAt).toLocaleDateString() : ""}
                      </span>
                      {isAuthenticated && !review.ownReview && (
                        <div className="flex flex-wrap items-center gap-2">
                          <button
                            type="button"
                            onClick={() => voteMutation.mutate(review.id)}
                            disabled={voteMutation.isPending}
                            aria-pressed={review.helpfulByCurrentUser}
                            className={`inline-flex items-center gap-1.5 rounded-full border px-3 py-1.5 text-xs transition ${
                              review.helpfulByCurrentUser
                                ? "border-cyan-300/35 bg-cyan-300/10 text-cyan-100"
                                : "border-white/10 text-white/50 hover:border-cyan-300/30 hover:text-cyan-100"
                            }`}
                          >
                            <ThumbsUp size={13} /> Helpful ({review.helpfulCount})
                          </button>
                          {reportingId === review.id ? (
                            <>
                              <select
                                value={reportReason}
                                onChange={(event) => setReportReason(event.target.value)}
                                aria-label="Report reason"
                                className="rounded-full border border-white/10 bg-[#111720] px-2.5 py-1.5 text-xs text-white"
                              >
                                <option value="INAPPROPRIATE">Inappropriate</option>
                                <option value="SPAM">Spam</option>
                                <option value="HARASSMENT">Harassment</option>
                                <option value="HATE_SPEECH">Hate speech</option>
                                <option value="SPOILER">Unmarked spoiler</option>
                                <option value="OTHER">Other</option>
                              </select>
                              <button
                                type="button"
                                onClick={() => reportMutation.mutate(review.id)}
                                disabled={reportMutation.isPending}
                                className="rounded-full bg-rose-300/15 px-3 py-1.5 text-xs text-rose-100"
                              >
                                Send report
                              </button>
                              <button type="button" onClick={() => setReportingId(null)} className="text-xs text-white/40">
                                Cancel
                              </button>
                            </>
                          ) : (
                            <button
                              type="button"
                              onClick={() => setReportingId(review.id)}
                              className="rounded-full border border-white/10 px-3 py-1.5 text-xs text-white/45 hover:text-white/75"
                            >
                              Report
                            </button>
                          )}
                        </div>
                      )}
                    </div>
                  </article>
                );
              })}
            </div>
          )}

          {reviewPage?.totalPages > 1 && (
            <div className="mt-5 flex items-center justify-between">
              <button
                type="button"
                disabled={page <= 0}
                onClick={() => setPage((value) => Math.max(0, value - 1))}
                className="inline-flex items-center gap-1 rounded-full border border-white/10 px-3 py-2 text-xs text-white/60 disabled:opacity-30"
              >
                <ChevronLeft size={14} /> Previous
              </button>
              <span className="text-xs text-white/35">Page {page + 1} of {reviewPage.totalPages}</span>
              <button
                type="button"
                disabled={page + 1 >= reviewPage.totalPages}
                onClick={() => setPage((value) => value + 1)}
                className="inline-flex items-center gap-1 rounded-full border border-white/10 px-3 py-2 text-xs text-white/60 disabled:opacity-30"
              >
                Next <ChevronRight size={14} />
              </button>
            </div>
          )}
        </div>
      </div>
    </section>
  );
}
