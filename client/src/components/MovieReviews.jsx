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
  ShieldAlert,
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
  if (error?.status === 409) {
    return error.message || "This review already exists or conflicts with its current state.";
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

function isSessionError(query) {
  return Boolean(query.isError && query.error?.status === 401);
}

function isPermissionError(query) {
  return Boolean(query.isError && query.error?.status === 403);
}

function isNonSessionError(query) {
  return Boolean(query.isError && query.error?.status !== 401);
}

function isOtherPrivateError(query) {
  return Boolean(
    query.isError &&
      query.error?.status !== 401 &&
      query.error?.status !== 403
  );
}

function RatingSelect({ label, value, onChange, required = false }) {
  return (
    <label className="cr-label">
      <span>
        {label}
        {required ? " *" : ""}
      </span>
      <select
        value={value}
        onChange={onChange}
        required={required}
        className="cr-input"
      >
        {!required && <option value="">Not rated</option>}
        {[1, 2, 3, 4, 5].map((rating) => (
          <option value={rating} key={rating}>
            {rating} / 5
          </option>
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
    onMutate: async (reviewId) => {
      await queryClient.cancelQueries({ queryKey: ["reviews", movieId] });
      const previousQueries = queryClient.getQueriesData({ queryKey: ["reviews", movieId] });
      queryClient.setQueriesData({ queryKey: ["reviews", movieId] }, (old) => {
        if (!old || !Array.isArray(old.reviews)) return old;
        return {
          ...old,
          reviews: old.reviews.map((review) => {
            if (review.id !== reviewId) return review;
            const nextActive = !review.helpfulByCurrentUser;
            const currentCount = Number(review.helpfulCount || 0);
            return {
              ...review,
              helpfulByCurrentUser: nextActive,
              helpfulCount: Math.max(0, currentCount + (nextActive ? 1 : -1)),
            };
          }),
        };
      });
      return { previousQueries };
    },
    onError: (error, _reviewId, context) => {
      if (context?.previousQueries) {
        context.previousQueries.forEach(([key, data]) => {
          queryClient.setQueryData(key, data);
        });
      }
      toast.error(reviewErrorMessage(error, "Unable to update helpful vote."));
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ["reviews", movieId] }),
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

  // A 401 means one shared event - the session - even when several requests
  // surface it. It is reported once, with a Sign in action instead of retries.
  const hasSessionError = [
    summaryQuery,
    reviewsQuery,
    mineQuery,
    eligibilityQuery,
  ].some(isSessionError);

  // apiFetch signs the user out as soon as a 401 arrives, so `isAuthenticated`
  // may already be false by the time the error renders. Remember that a
  // session existed so the message stays truthful about an expired login.
  const [hadSession, setHadSession] = React.useState(isAuthenticated);
  React.useEffect(() => {
    if (isAuthenticated) setHadSession(true);
  }, [isAuthenticated]);
  const sessionExpired = hasSessionError && hadSession;

  // One permission alert for the signed-in review tools, however many of the
  // private requests were denied (the screenshot showed the same denial twice).
  const mineDenied = isPermissionError(mineQuery);
  const eligibilityDenied = isPermissionError(eligibilityQuery);
  const hasPrivatePermissionError = mineDenied || eligibilityDenied;
  const retryPrivateQueries = () => {
    if (mineQuery.isError) mineQuery.refetch();
    if (eligibilityQuery.isError) eligibilityQuery.refetch();
  };

  const categoryAverages = CATEGORY_FIELDS
    .map(([field, label]) => ({ field, label, value: summary?.[field] }))
    .filter(({ value }) => value != null);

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
    <section
      id="audience-reviews"
      className="cine-reviews mx-auto mt-16 max-w-[1200px] px-5 pb-16 sm:px-8 lg:px-12"
    >
      <div className="cine-reviews__panel">
        <div className="flex flex-col justify-between gap-5 md:flex-row md:items-end">
          <div>
            <p className="cine-reviews__eyebrow">
              <MessageSquareText size={15} aria-hidden="true" /> Audience reviews
            </p>
            <h2 className="cine-reviews__title">What audiences think</h2>
            <p className="cr-muted mt-1 text-sm">
              Ratings and reviews from the CinePass community.
            </p>
          </div>
        </div>

        {hasSessionError && (
          <div role="alert" className="cr-alert cr-alert--session mt-5">
            <ShieldAlert size={18} className="mt-0.5 shrink-0" aria-hidden="true" />
            <div className="min-w-0">
              <p className="cr-alert__title">
                {sessionExpired
                  ? "Your session has expired"
                  : "Sign in to continue"}
              </p>
              <p className="mt-1">
                {sessionExpired
                  ? "Sign in again to load your review, check eligible screenings, or submit a new one. Retrying will not help until you sign in."
                  : "Your CinePass session is not active. Sign in again to load your review, check eligible screenings, or submit a new one."}
              </p>
              <Link to="/login" className="cr-btn cr-btn--primary mt-3">
                Sign in
              </Link>
            </div>
          </div>
        )}

        {isNonSessionError(summaryQuery) && (
          <div role="alert" className="cr-alert mt-5">
            <AlertTriangle size={16} className="mt-0.5 shrink-0" aria-hidden="true" />
            <div className="min-w-0">
              <span>
                {reviewErrorMessage(summaryQuery.error, "Could not load review ratings.", true)}
              </span>
              <button
                type="button"
                onClick={() => summaryQuery.refetch()}
                className="cr-link ml-2"
              >
                Retry ratings
              </button>
            </div>
          </div>
        )}

        <div
          aria-label="Audience rating breakdown"
          className="mt-6 grid gap-3 md:grid-cols-3"
        >
          {ratingCards.map(({ label, average, count, explanation }, index) => {
            const ratingsLoading = summaryQuery.isLoading;
            const ratingsUnavailable = summaryQuery.isError;
            const hasRating =
              !ratingsLoading && !ratingsUnavailable && (count || 0) > 0;

            return (
              <article
                key={label}
                className={`cr-card ${index === 0 ? "cr-card--accent" : ""}`}
              >
                <p className="cr-card__label">{label}</p>
                <div
                  className="cr-gold mt-2 flex items-center gap-2"
                  role="img"
                  aria-label={
                    ratingsLoading
                      ? `${label}: loading ratings`
                      : ratingsUnavailable
                        ? `${label}: ratings unavailable`
                        : hasRating
                          ? `${label} rating: ${ratingText(average)} out of 5`
                          : `${label}: no ratings yet`
                  }
                >
                  <Star size={17} fill="currentColor" aria-hidden="true" />
                  <span className="cr-card__value" aria-hidden="true">
                    {hasRating ? ratingText(average) : ratingsLoading || ratingsUnavailable ? "—" : "No ratings"}
                  </span>
                  {hasRating && (
                    <span className="cr-subtle text-xs" aria-hidden="true">/ 5</span>
                  )}
                </div>
                <p className="cr-subtle mt-1 text-xs">
                  {ratingsLoading
                    ? "Loading ratings…"
                    : ratingsUnavailable
                      ? "Ratings unavailable"
                      : `${count || 0} published review${count === 1 ? "" : "s"}`}
                </p>
                <p className="cr-card__explain text-xs leading-5">{explanation}</p>
              </article>
            );
          })}
        </div>

        {categoryAverages.length > 0 && (
          <div className="cr-card mt-3">
            <div className="flex items-center justify-between gap-3">
              <h3 className="cr-heading text-sm">Category averages</h3>
              <span className="cr-subtle text-[11px]">Out of 5</span>
            </div>
            <div className="mt-3 grid gap-2.5 sm:grid-cols-2">
              {categoryAverages.map(({ field, label, value }) => (
                <div key={field} className="flex items-center gap-3">
                  <span className="cr-muted w-20 shrink-0 text-xs">{label}</span>
                  <div
                    className="cr-meter flex-1"
                    role="img"
                    aria-label={`${label} average: ${ratingText(value)} out of 5`}
                  >
                    <div
                      className="cr-meter__fill"
                      style={{ width: `${Math.min(100, (Number(value) / 5) * 100)}%` }}
                    />
                  </div>
                  <span className="cr-gold w-14 shrink-0 text-right text-xs font-semibold">
                    {`${ratingText(value)} / 5`}
                  </span>
                </div>
              ))}
            </div>
          </div>
        )}

        <p className="cr-subtle mt-3 text-xs leading-5">
          General reviews are self-reported. Verified theatre badges are assigned by the backend after it confirms eligible attendance; reviewers cannot grant themselves verified status.
        </p>

        {isAuthenticated ? (
          <form onSubmit={submit} className="cr-form mt-8 p-4 sm:p-6">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <h3 className="cr-heading">
                  {mine ? (mine.status === "REMOVED" ? "Restore your review" : "Update your review") : "Write a review"}
                </h3>
                <p className="cr-subtle mt-1 text-xs leading-5">
                  Reviews are checked by moderators before they appear publicly.
                </p>
              </div>
              {mine?.status && mine.status !== "PUBLISHED" && (
                <span className="cr-chip cr-chip--status">
                  {mine.status === "REMOVED" ? "Removed" : `Status: ${mine.status.toLowerCase()}`}
                </span>
              )}
            </div>

            {eligibility.length > 0 && (
              <label className="cr-label mt-5">
                <span>Choose an eligible past screening to request a verified theatre review</span>
                <select
                  value={form.bookingId}
                  onChange={(event) => updateForm("bookingId", event.target.value)}
                  className="cr-input"
                >
                  <option value="">General audience review</option>
                  {eligibility.map((item) => (
                    <option value={item.bookingId} key={item.bookingId}>
                      {item.theatreName || "Theatre"} · {new Date(item.showTime).toLocaleDateString()}
                    </option>
                  ))}
                </select>
                <span className="cr-subtle">
                  The backend rechecks attendance before assigning the verified badge.
                </span>
              </label>
            )}

            {hasPrivatePermissionError && (
              <div role="alert" className="cr-alert mt-3">
                <ShieldAlert size={15} className="mt-0.5 shrink-0" aria-hidden="true" />
                <div className="min-w-0">
                  <p className="font-semibold">
                    You do not have permission to perform this review action (HTTP 403).
                  </p>
                  <p className="mt-1">
                    {mineDenied ? "Only the review's author can manage it." : ""}
                    {eligibilityDenied ? " Attendance eligibility could not be checked." : ""}
                  </p>
                  <button
                    type="button"
                    onClick={retryPrivateQueries}
                    className="cr-link mt-2"
                  >
                    Retry
                  </button>
                </div>
              </div>
            )}

            {isOtherPrivateError(eligibilityQuery) && (
              <div role="alert" className="cr-alert mt-3">
                <AlertTriangle size={15} className="mt-0.5 shrink-0" aria-hidden="true" />
                <div className="min-w-0">
                  {reviewErrorMessage(eligibilityQuery.error, "Could not verify past attendance.")}
                  {" "}You can still submit a general review.
                  <button
                    type="button"
                    onClick={() => eligibilityQuery.refetch()}
                    className="cr-link ml-2"
                  >
                    Retry attendance check
                  </button>
                </div>
              </div>
            )}
            {isOtherPrivateError(mineQuery) && (
              <div role="alert" className="cr-alert mt-3">
                <AlertTriangle size={15} className="mt-0.5 shrink-0" aria-hidden="true" />
                <p className="min-w-0">
                  {reviewErrorMessage(mineQuery.error, "Could not load your existing review.")}
                  <button
                    type="button"
                    onClick={() => mineQuery.refetch()}
                    className="cr-link ml-2"
                  >
                    Retry
                  </button>
                </p>
              </div>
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
            <label className="cr-label mt-4">
              <span>Your review (optional)</span>
              <textarea
                value={form.reviewText}
                onChange={(event) => updateForm("reviewText", event.target.value)}
                maxLength={2000}
                rows={4}
                placeholder="Share your thoughts about the movie."
                className="cr-input resize-y"
              />
              <span className="cr-subtle text-right text-[11px]">{form.reviewText.length}/2000</span>
            </label>
            <label className="cr-label mt-3 flex items-center gap-2">
              <input
                type="checkbox"
                checked={form.spoiler}
                onChange={(event) => updateForm("spoiler", event.target.checked)}
                className="accent-[var(--brand)]"
              />
              This review contains spoilers
            </label>
            <div className="mt-5 flex flex-wrap items-center gap-3">
              <button
                type="submit"
                disabled={submitMutation.isPending || mineQuery.isLoading}
                className="cr-btn cr-btn--primary"
              >
                {submitMutation.isPending ? <Loader2 size={16} className="animate-spin" /> : <Send size={15} />}
                {mine ? "Submit update" : "Submit review"}
              </button>
              {mine && mine.status !== "REMOVED" && (
                <button
                  type="button"
                  disabled={deleteMutation.isPending}
                  onClick={removeReview}
                  className="cr-btn cr-btn--danger"
                >
                  Remove my review
                </button>
              )}
            </div>
          </form>
        ) : (
          !hasSessionError && (
            <div className="cr-card mt-8 text-sm">
              <p className="cr-muted">
                <Link to="/login" className="cr-link">Sign in</Link>
                {" "}to write a review, mark one helpful, or report a concern.
              </p>
            </div>
          )
        )}

        <div className="mt-9">
          <div className="mb-4 flex items-center justify-between gap-3">
            <h3 className="cr-heading">Latest reviews</h3>
            {reviewPage?.totalElements > 0 && (
              <span className="cr-subtle text-xs">{reviewPage.totalElements} total</span>
            )}
          </div>
          {reviewsQuery.isLoading ? (
            <div className="cr-muted flex items-center gap-2 py-10 text-sm">
              <Loader2 size={16} className="animate-spin" /> Loading reviews...
            </div>
          ) : isNonSessionError(reviewsQuery) ? (
            <div role="alert" className="cr-alert">
              <AlertTriangle size={16} className="mt-0.5 shrink-0" aria-hidden="true" />
              <div className="min-w-0">
                {reviewErrorMessage(reviewsQuery.error, "Could not load reviews.", true)}
                <button
                  type="button"
                  onClick={() => reviewsQuery.refetch()}
                  className="cr-link ml-3"
                >
                  Retry reviews
                </button>
              </div>
            </div>
          ) : reviews.length === 0 ? (
            <div className="cr-empty text-sm">
              <MessageSquareText size={22} className="mx-auto mb-2 opacity-60" />
              No published reviews yet.
            </div>
          ) : (
            <div className="space-y-3">
              {reviews.map((review) => {
                const hiddenSpoiler = review.spoiler && !revealed[review.id];
                return (
                  <article key={review.id} className="cr-review">
                    <div className="flex flex-wrap items-center justify-between gap-3">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="cr-review__author">{review.authorName || "CinePass member"}</span>
                        {review.verifiedAttendance && (
                          <span className="cr-chip cr-chip--verified">
                            <ShieldCheck size={12} aria-hidden="true" /> Verified attendance
                          </span>
                        )}
                        {!review.verifiedAttendance && (
                          <span className="cr-chip">General audience</span>
                        )}
                        {review.ownReview && review.status && (
                          <span className="cr-chip cr-chip--status">
                            {review.status === "PUBLISHED"
                              ? "Published"
                              : review.status.toLowerCase()}
                          </span>
                        )}
                      </div>
                      <span
                        className="cr-gold inline-flex items-center gap-1 text-sm font-semibold"
                        role="img"
                        aria-label={`Rated ${review.overallRating} out of 5`}
                      >
                        <Star size={14} fill="currentColor" aria-hidden="true" /> {review.overallRating}/5
                      </span>
                    </div>
                    {review.spoiler && (
                      <p className="cr-gold mt-3 flex items-center gap-1.5 text-xs">
                        <AlertTriangle size={13} aria-hidden="true" /> Spoiler marked
                      </p>
                    )}
                    {CATEGORY_FIELDS.some(([field]) => review[field] != null) && (
                      <div className="mt-3 flex flex-wrap gap-2">
                        {CATEGORY_FIELDS.filter(([field]) => review[field] != null).map(([field, label]) => (
                          <span key={field} className="cr-chip cr-chip--category">
                            {label} {review[field]}/5
                          </span>
                        ))}
                      </div>
                    )}
                    {hiddenSpoiler ? (
                      <button
                        type="button"
                        onClick={() => setRevealed((state) => ({ ...state, [review.id]: true }))}
                        className="cr-btn cr-btn--ghost mt-3"
                      >
                        Show spoiler review
                      </button>
                    ) : review.reviewText ? (
                      <p className="cr-review__text mt-3 text-sm leading-6">{review.reviewText}</p>
                    ) : null}
                    <div className="cr-divider mt-4 flex flex-wrap items-center justify-between gap-3 pt-3">
                      <span className="cr-subtle text-[11px]">
                        {review.createdAt ? new Date(review.createdAt).toLocaleDateString() : ""}
                      </span>
                      {isAuthenticated && !review.ownReview && (
                        <div className="flex flex-wrap items-center gap-2">
                          <button
                            type="button"
                            onClick={() => voteMutation.mutate(review.id)}
                            disabled={voteMutation.isPending}
                            aria-pressed={review.helpfulByCurrentUser}
                            className={`cr-btn cr-btn--chip ${review.helpfulByCurrentUser ? "is-active" : ""}`}
                          >
                            <ThumbsUp size={13} aria-hidden="true" /> Helpful ({review.helpfulCount})
                          </button>
                          {reportingId === review.id ? (
                            <>
                              <select
                                value={reportReason}
                                onChange={(event) => setReportReason(event.target.value)}
                                aria-label="Report reason"
                                className="cr-input w-auto py-1.5 text-xs"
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
                                className="cr-btn cr-btn--danger"
                              >
                                Send report
                              </button>
                              <button
                                type="button"
                                onClick={() => setReportingId(null)}
                                className="cr-btn cr-btn--ghost"
                              >
                                Cancel
                              </button>
                            </>
                          ) : (
                            <button
                              type="button"
                              onClick={() => setReportingId(review.id)}
                              className="cr-btn cr-btn--chip"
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
                className="cr-btn cr-btn--ghost"
              >
                <ChevronLeft size={14} aria-hidden="true" /> Previous
              </button>
              <span className="cr-subtle text-xs">Page {page + 1} of {reviewPage.totalPages}</span>
              <button
                type="button"
                disabled={page + 1 >= reviewPage.totalPages}
                onClick={() => setPage((value) => value + 1)}
                className="cr-btn cr-btn--ghost"
              >
                Next <ChevronRight size={14} aria-hidden="true" />
              </button>
            </div>
          )}
        </div>
      </div>
    </section>
  );
}
