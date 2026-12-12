import React from "react";
import { Sparkles } from "lucide-react";

import MovieCard from "./MovieCard";

/**
 * A horizontally scrollable row of recommendation cards.
 *
 * The explanation supplied by the backend is rendered on each card, so a
 * customer only ever sees a reason that is backed by their own signals or by
 * the public catalogue. Empty rows are hidden by default; the movie detail
 * page opts into an explicit empty state instead.
 */
export default function RecommendationCarousel({
  id = "recommendations",
  eyebrow = "Picked for you",
  title,
  subtitle,
  items = [],
  isLoading = false,
  showEmpty = false,
  emptyText = "No recommendations available right now.",
}) {
  const headingId = React.useId();
  const movies = Array.isArray(items) ? items : [];

  if (!isLoading && movies.length === 0 && !showEmpty) {
    return null;
  }

  return (
    <section
      className="mx-auto w-full max-w-[1440px] px-5 py-4 sm:px-8 sm:py-5 lg:px-12"
      aria-labelledby={headingId}
      data-testid={`recommendation-${id}`}
    >
      <div className="mb-4 flex items-end justify-between gap-3">
        <div className="min-w-0">
          <p className="flex items-center gap-1.5 text-[11px] font-semibold uppercase tracking-[.25em] text-[var(--brand)] sm:text-xs">
            <Sparkles size={13} className="shrink-0" />
            {eyebrow}
          </p>

          <h2
            id={headingId}
            className="mt-1.5 text-2xl font-semibold tracking-tight sm:text-3xl"
          >
            {title}
          </h2>

          {subtitle && (
            <p className="mt-1 text-xs leading-5 text-[var(--text-muted)] sm:text-sm">
              {subtitle}
            </p>
          )}
        </div>
      </div>

      {isLoading ? (
        <div
          className="flex gap-3 overflow-hidden pb-3 sm:gap-4"
          role="status"
          aria-live="polite"
        >
          <span className="sr-only">Loading recommendations</span>

          {Array.from({ length: 6 }).map((_, index) => (
            <div
              key={index}
              aria-hidden="true"
              className="w-[150px] shrink-0 animate-pulse sm:w-40 lg:w-44"
            >
              <div className="aspect-[2/3] rounded-xl border border-[var(--border)] bg-[var(--surface-soft)]" />
              <div className="mt-2 h-3 rounded bg-[var(--surface-soft)]" />
              <div className="mt-1.5 h-2 w-2/3 rounded bg-[var(--surface-soft)]" />
            </div>
          ))}
        </div>
      ) : movies.length === 0 ? (
        <div className="rounded-2xl border border-[var(--border)] bg-[var(--surface)] px-5 py-8 text-center text-sm text-[var(--text-muted)]">
          {emptyText}
        </div>
      ) : (
        <div className="relative">
          <div className="cine-hscroll flex snap-x snap-mandatory gap-3 overflow-x-auto pb-4 scroll-smooth sm:gap-4">
            {movies.map((movie, index) => (
              <div
                key={movie.id ?? movie._id ?? `${movie.title}-${index}`}
                className="w-[150px] shrink-0 snap-start sm:w-40 lg:w-44"
              >
                <MovieCard
                  movie={movie}
                  index={index}
                  reason={movie.reason}
                  className="cine-h-card w-full"
                />
              </div>
            ))}
          </div>

          {/* Subtle hint that more cards exist off-screen. */}
          {movies.length > 2 && (
            <div
              aria-hidden="true"
              className="pointer-events-none absolute inset-y-0 right-0 w-10 bg-gradient-to-l from-[var(--page)] to-transparent"
            />
          )}
        </div>
      )}
    </section>
  );
}
