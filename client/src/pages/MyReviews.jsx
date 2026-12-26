import React from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import {
  CalendarDays,
  ChevronLeft,
  ChevronRight,
  Clock3,
  Film,
  Loader2,
  MessageSquareText,
  RefreshCw,
  ShieldCheck,
  Star,
  Trash2,
} from "lucide-react";
import toast from "react-hot-toast";

import { useAuth } from "../context/AuthContext";
import { getMovie } from "../lib/api";
import { formatDate, formatDateTime, formatDuration, formatLanguage } from "../lib/formatters";
import { deleteMovieReview, getMyReviews, getMyVibeReviews } from "../lib/reviews";

const PAGE_SIZE = 10;
const SHOW_LEGACY_NUMERICAL_REVIEWS = false;

const REVIEW_STATUS = {
  PENDING: "Pending moderation",
  PUBLISHED: "Published",
  HIDDEN: "Hidden",
  REJECTED: "Rejected",
  REMOVED: "Removed",
};

function MyReviewCard({ review, deleting, onRemove }) {
  const movieQuery = useQuery({
    queryKey: ["movies", "detail", review.movieId],
    queryFn: () => getMovie(review.movieId),
    enabled: Boolean(review.movieId),
  });
  const movie = movieQuery.data;
  const statusLabel = REVIEW_STATUS[review.status] || "Status unavailable";
  const categoryRatings = [
    ["Story", review.storyRating],
    ["Acting", review.actingRating],
    ["Direction", review.directionRating],
    ["Visuals", review.visualsRating],
    ["Music", review.musicRating],
  ].filter(([, rating]) => rating != null);

  return (
    <article className="min-w-0 rounded-2xl border border-white/10 bg-white/[.025] p-4 sm:p-5">
      <div className="flex min-w-0 flex-col gap-4 sm:flex-row">
        <div className="h-36 w-24 shrink-0 overflow-hidden rounded-xl border border-white/10 bg-white/[.04] sm:h-40 sm:w-28">
          {movie?.posterUrl ? (
            <img
              src={movie.posterUrl}
              alt={`${movie.title || "Movie"} poster`}
              className="h-full w-full object-cover"
              loading="lazy"
              decoding="async"
            />
          ) : (
            <div className="grid h-full place-items-center text-white/30" aria-label="No movie poster">
              <Film size={24} />
            </div>
          )}
        </div>

        <div className="min-w-0 flex-1">
          {movieQuery.isLoading ? (
            <p className="text-xs text-white/40">Loading movie details…</p>
          ) : movieQuery.isError || !movie ? (
            <p className="text-xs text-white/40">Movie details unavailable.</p>
          ) : (
            <div className="min-w-0">
              <h2 className="break-words text-lg font-semibold text-white">
                {movie.title || "Untitled movie"}
              </h2>
              <p className="mt-1 break-words text-xs text-white/40">
                {[
                  movie.releaseDate ? formatDate(movie.releaseDate) : null,
                  formatLanguage(movie.language),
                  movie.duration ? formatDuration(movie.duration) : null,
                ].filter(Boolean).join(" · ")}
              </p>
            </div>
          )}

          <div className="mt-3 flex flex-wrap gap-2">
            <span className="inline-flex items-center gap-1 rounded-full bg-amber-300/10 px-2.5 py-1 text-[11px] text-amber-100">
              {review.verifiedAttendance ? <ShieldCheck size={13} /> : <MessageSquareText size={13} />}
              {review.verifiedAttendance ? "Verified theatre review" : "General audience review"}
            </span>
            <span className="rounded-full border border-white/10 px-2.5 py-1 text-[11px] text-white/55">
              {statusLabel}
            </span>
            {review.spoiler && (
              <span className="rounded-full bg-amber-200/10 px-2.5 py-1 text-[11px] text-amber-100">
                Contains spoilers
              </span>
            )}
          </div>

          {SHOW_LEGACY_NUMERICAL_REVIEWS && (
            <>
              <p className="mt-4 inline-flex items-center gap-1.5 text-sm font-semibold text-amber-200">
                <Star size={15} fill="currentColor" />
                Overall rating: {review.overallRating}/5
              </p>
              {categoryRatings.length > 0 && (
                <div className="mt-2 flex flex-wrap gap-2">
                  {categoryRatings.map(([label, rating]) => (
                    <span
                      key={label}
                      className="rounded-full border border-white/[.08] px-2.5 py-1 text-[11px] text-white/50"
                    >
                      {label}: {rating}/5
                    </span>
                  ))}
                </div>
              )}
            </>
          )}

          <div className="mt-3 break-words whitespace-pre-wrap text-sm leading-6 text-white/70">
            {review.reviewText || (
              <span className="italic text-white/35">
                This legacy review contains no written feedback. Its numerical rating remains stored but is currently disabled.
              </span>
            )}
          </div>

          <div className="mt-4 flex flex-wrap gap-x-5 gap-y-2 text-xs text-white/40">
            <span className="inline-flex items-center gap-1.5">
              <CalendarDays size={13} /> Created {formatDateTime(review.createdAt)}
            </span>
            <span className="inline-flex items-center gap-1.5">
              <Clock3 size={13} /> Updated {formatDateTime(review.updatedAt)}
            </span>
          </div>

          <div className="mt-5 flex flex-wrap gap-2">
            <Link
              to={`/movie/${encodeURIComponent(review.movieId)}#reviews`}
              className="rounded-full bg-cyan-300 px-4 py-2 text-xs font-semibold text-slate-950 transition hover:bg-cyan-200 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-cyan-200"
            >
              View CinePass Vibe
            </Link>
            <button
              type="button"
              onClick={() => onRemove(review)}
              disabled={deleting}
              className="inline-flex items-center gap-1.5 rounded-full border border-rose-300/25 px-4 py-2 text-xs text-rose-100 transition hover:bg-rose-300/10 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-rose-200 disabled:cursor-wait disabled:opacity-50"
            >
              {deleting ? <Loader2 size={13} className="animate-spin" /> : <Trash2 size={13} />}
              Remove review
            </button>
          </div>
        </div>
      </div>
    </article>
  );
}

function MyVibeReviewCard({ review }) {
  const movieQuery = useQuery({
    queryKey: ["movies", "detail", review.movieId],
    queryFn: () => getMovie(review.movieId),
    enabled: Boolean(review.movieId),
  });
  const movie = movieQuery.data;
  const labels = { SKIP: "Skip", TIMEPASS: "Timepass", GO_FOR_IT: "Go For It", PERFECTION: "Perfection" };
  return (
    <article className="rounded-2xl border border-violet-300/20 bg-violet-300/[.035] p-4 sm:p-5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <p className="text-sm font-semibold text-white">{movie?.title || (movieQuery.isLoading ? "Loading movie…" : "Movie review")}</p>
          <p className="mt-1 text-[11px] text-white/45">CinePass Vibe · {labels[review.verdict] || review.verdict}</p>
        </div>
        <span className="rounded-full border border-violet-300/20 bg-violet-300/10 px-3 py-1 text-[10px] font-semibold text-violet-100">Ticket verified</span>
      </div>
      <p className="mt-3 whitespace-pre-wrap break-words text-sm leading-6 text-white/75">{review.reviewText}</p>
      <div className="mt-3 flex flex-wrap items-center justify-between gap-2 text-[10px] text-white/40">
        <span>Updated {formatDateTime(review.updatedAt)}</span>
        <Link to={`/movie/${encodeURIComponent(review.movieId)}#reviews`} className="font-semibold text-cyan-200 hover:text-cyan-100">View movie</Link>
      </div>
    </article>
  );
}

export default function MyReviews() {
  const { isAuthenticated } = useAuth();
  const queryClient = useQueryClient();
  const [page, setPage] = React.useState(0);

  const vibeReviewsQuery = useQuery({
    queryKey: ["my-vibe-reviews"],
    queryFn: getMyVibeReviews,
    enabled: isAuthenticated,
  });

  const reviewsQuery = useQuery({
    queryKey: ["my-reviews", page],
    queryFn: () => getMyReviews(page, PAGE_SIZE),
    enabled: isAuthenticated,
  });

  const deleteMutation = useMutation({
    mutationFn: (review) => deleteMovieReview(review.id),
    onSuccess: async (_result, review) => {
      toast.success("Your review was removed.");
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ["my-reviews"] }),
        queryClient.invalidateQueries({ queryKey: ["reviews", review.movieId] }),
      ]);
    },
    onError: (error) => toast.error(error.message || "Unable to remove review."),
  });

  const removeReview = (review) => {
    if (window.confirm("Remove your review? You can submit an updated review later.")) {
      deleteMutation.mutate(review);
    }
  };

  if (!isAuthenticated) {
    return (
      <main className="min-h-screen px-5 pb-20 pt-32 text-center">
        <MessageSquareText size={38} className="mx-auto text-cyan-300" />
        <h1 className="mt-5 text-2xl font-semibold text-white">Sign in to view your reviews</h1>
        <Link to="/login" className="mt-5 inline-block rounded-full bg-cyan-300 px-5 py-2.5 text-sm font-semibold text-slate-950">
          Sign in
        </Link>
      </main>
    );
  }

  const reviews = reviewsQuery.data?.reviews || [];

  return (
    <main className="min-h-screen px-4 pb-20 pt-32 sm:px-8 lg:px-12">
      <div className="mx-auto max-w-[1050px]">
        <header className="mb-7 flex flex-wrap items-end justify-between gap-4">
          <div>
            <p className="flex items-center gap-2 text-xs font-semibold uppercase tracking-[.2em] text-cyan-300">
              <MessageSquareText size={15} /> Your audience voice
            </p>
            <h1 className="mt-2 text-3xl font-semibold text-white">My Reviews</h1>
            <p className="mt-2 max-w-2xl text-sm leading-6 text-white/45">
              View and manage your movie reviews. Only your own reviews appear here.
            </p>
          </div>
          <button
            type="button"
            onClick={() => reviewsQuery.refetch()}
            disabled={reviewsQuery.isFetching}
            className="inline-flex items-center gap-2 rounded-full border border-white/10 px-4 py-2 text-xs text-white/65 transition hover:border-cyan-300/30 hover:text-cyan-100 disabled:opacity-50"
          >
            <RefreshCw size={13} className={reviewsQuery.isFetching ? "animate-spin" : ""} />
            Refresh
          </button>
        </header>

        <section className="mb-7">
          <div className="mb-3 flex items-center justify-between gap-3">
            <div>
              <h2 className="text-lg font-semibold text-white">CinePass Vibe reviews</h2>
              <p className="mt-1 text-xs text-white/45">Your ticket-verified verdicts with written feedback.</p>
            </div>
            <span className="text-xs text-white/45">{vibeReviewsQuery.data?.length || 0} saved</span>
          </div>
          {vibeReviewsQuery.isLoading ? (
            <p className="py-4 text-xs text-white/45">Loading your Vibe reviews…</p>
          ) : vibeReviewsQuery.isError ? (
            <p role="alert" className="rounded-xl border border-rose-300/20 p-3 text-xs text-rose-100">Could not load your Vibe reviews.</p>
          ) : (vibeReviewsQuery.data || []).length ? (
            <div className="grid gap-3">{vibeReviewsQuery.data.map((review) => <MyVibeReviewCard key={review.id} review={review} />)}</div>
          ) : (
            <p className="rounded-xl border border-white/10 bg-white/[.02] p-4 text-xs text-white/45">You haven’t saved a Vibe review yet. Book a ticket, wait until the show ends, choose a verdict and write your thoughts.</p>
          )}
        </section>

        {reviewsQuery.isLoading ? (
          <div role="status" className="flex min-h-52 items-center justify-center gap-2 text-sm text-white/45">
            <Loader2 size={17} className="animate-spin" /> Loading your reviews…
          </div>
        ) : reviewsQuery.isError ? (
          <div role="alert" className="rounded-2xl border border-rose-300/20 bg-rose-300/[.04] p-5 text-sm text-rose-100">
            <p>{reviewsQuery.error.message || "Unable to load your reviews."}</p>
            <button
              type="button"
              onClick={() => reviewsQuery.refetch()}
              className="mt-3 rounded-lg border border-rose-200/20 px-3 py-2 text-xs hover:bg-rose-200/10"
            >
              Try again
            </button>
          </div>
        ) : reviews.length === 0 ? (
          <section className="rounded-2xl border border-dashed border-white/15 bg-white/[.02] px-5 py-14 text-center">
            <MessageSquareText size={30} className="mx-auto text-white/25" />
            <h2 className="mt-4 text-lg font-semibold text-white">No reviews yet</h2>
            <p className="mt-2 text-sm text-white/45">Share your experience from a movie details page.</p>
            <Link
              to="/movies"
              className="mt-5 inline-block rounded-full bg-cyan-300 px-5 py-2.5 text-sm font-semibold text-slate-950 transition hover:bg-cyan-200"
            >
              Explore movies
            </Link>
          </section>
        ) : (
          <>
            <p className="mb-4 text-xs text-white/40">
              {reviewsQuery.data.totalElements} review{reviewsQuery.data.totalElements === 1 ? "" : "s"}
            </p>
            <div className="grid gap-4">
              {reviews.map((review) => (
                <MyReviewCard
                  key={review.id}
                  review={review}
                  deleting={deleteMutation.isPending && deleteMutation.variables?.id === review.id}
                  onRemove={removeReview}
                />
              ))}
            </div>

            {reviewsQuery.data.totalPages > 1 && (
              <nav
                aria-label="My reviews pages"
                className="mt-6 flex items-center justify-between border-t border-white/[.08] pt-4"
              >
                <button
                  type="button"
                  disabled={page <= 0}
                  onClick={() => setPage((value) => Math.max(0, value - 1))}
                  className="inline-flex items-center gap-1 rounded-lg border border-white/10 px-3 py-2 text-xs text-white/60 disabled:opacity-30"
                >
                  <ChevronLeft size={14} /> Previous
                </button>
                <span className="text-xs text-white/40">
                  Page {page + 1} of {reviewsQuery.data.totalPages}
                </span>
                <button
                  type="button"
                  disabled={page + 1 >= reviewsQuery.data.totalPages}
                  onClick={() => setPage((value) => value + 1)}
                  className="inline-flex items-center gap-1 rounded-lg border border-white/10 px-3 py-2 text-xs text-white/60 disabled:opacity-30"
                >
                  Next <ChevronRight size={14} />
                </button>
              </nav>
            )}
          </>
        )}
      </div>
    </main>
  );
}
