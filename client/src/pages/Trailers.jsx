import React from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, useSearchParams } from "react-router-dom";
import {
  AlertCircle,
  ArrowRight,
  Film,
  Play,
  RefreshCw,
  Search,
  Sparkles,
  X,
} from "lucide-react";

import { getMovies, refreshMovieCatalogueFromTmdb } from "../lib/api";
import { useAuth } from "../context/AuthContext";
import TrailerCard from "../components/TrailerCard";
import TrailerModal from "../components/TrailerModal";
import {
  getTrailerRecords,
  isReleasedMovie,
  isUpcomingMovie,
} from "../lib/movieMedia";
import { useDebouncedValue } from "../hooks/useDebouncedValue";

const CATEGORIES = [
  { id: "all", label: "All Trailers" },
  { id: "now", label: "Now Playing" },
  { id: "upcoming", label: "Coming Soon" },
];

const ALL_GENRES = "all";

/** ISO date (YYYY-MM-DD) for "today" in the viewer's own timezone. */
function todayIso() {
  const now = new Date();
  const month = String(now.getMonth() + 1).padStart(2, "0");
  const day = String(now.getDate()).padStart(2, "0");
  return `${now.getFullYear()}-${month}-${day}`;
}

function matchesSearch(record, query) {
  if (!query) return true;

  const haystack = [
    record.title,
    record.originalTitle,
    record.original_title,
    ...(record.genres || []),
  ]
    .filter(Boolean)
    .join(" ")
    .toLowerCase();

  return haystack.includes(query);
}

function matchesCategory(record, category, today) {
  if (category === "now") return isReleasedMovie(record, today);
  if (category === "upcoming") return isUpcomingMovie(record, today);
  return true;
}

function matchesGenre(record, genre) {
  if (genre === ALL_GENRES) return true;
  return (record.genres || []).some(
    (value) => value.toLowerCase() === genre.toLowerCase()
  );
}

function SkeletonGrid() {
  return (
    <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-3">
      {Array.from({ length: 9 }).map((_, index) => (
        <div
          key={index}
          className="cine-trailer-skeleton rounded-2xl border border-[var(--border)] bg-[var(--surface)] p-3"
          aria-hidden="true"
        >
          <div className="cine-trailer-skeleton__media animate-cine-shimmer" />
          <div className="mt-3 h-4 w-3/4 animate-cine-shimmer rounded bg-[var(--surface-soft)]" />
          <div className="mt-2 h-3 w-1/2 animate-cine-shimmer rounded bg-[var(--surface-soft)]" />
        </div>
      ))}
    </div>
  );
}

export default function Trailers() {
  const { user } = useAuth();
  const queryClient = useQueryClient();
  const isAdmin = user?.role === "ADMIN";
  const [searchParams, setSearchParams] = useSearchParams();
  const featuredId = searchParams.get("movie");

  const {
    data: movies,
    isLoading,
    isError,
    error,
    refetch,
    isFetching,
  } = useQuery({
    queryKey: ["movies", "trailers-catalogue"],
    queryFn: () => getMovies(),
    staleTime: 1000 * 60 * 5,
  });

  const [isRefreshing, setIsRefreshing] = React.useState(false);
  const [refreshSuccess, setRefreshSuccess] = React.useState(false);
  const [refreshError, setRefreshError] = React.useState("");

  const [query, setQuery] = React.useState("");
  const [category, setCategory] = React.useState("all");
  const [genre, setGenre] = React.useState(ALL_GENRES);
  const [activeTrailer, setActiveTrailer] = React.useState(null);

  const today = React.useMemo(() => todayIso(), []);

  const records = React.useMemo(() => {
    const list = getTrailerRecords(Array.isArray(movies) ? movies : []);

    // A trailer opened from a movie page is surfaced first so the visitor can
    // pick up exactly where they came from, without hiding the rest.
    if (featuredId) {
      return [...list].sort((a, b) => {
        if (String(a.id) === String(featuredId)) return -1;
        if (String(b.id) === String(featuredId)) return 1;
        return 0;
      });
    }

    return list;
  }, [movies, featuredId]);

  const genres = React.useMemo(() => {
    const set = new Set();
    records.forEach((record) => {
      (record.genres || []).forEach((value) => set.add(value));
    });
    return Array.from(set).sort((a, b) => a.localeCompare(b));
  }, [records]);

  const debouncedQuery = useDebouncedValue(query, 300);
  const normalizedQuery = debouncedQuery.trim().toLowerCase();

  const filtered = React.useMemo(
    () =>
      records.filter(
        (record) =>
          matchesSearch(record, normalizedQuery) &&
          matchesCategory(record, category, today) &&
          matchesGenre(record, genre)
      ),
    [records, normalizedQuery, category, genre, today]
  );

  const hasFilters =
    normalizedQuery !== "" || category !== "all" || genre !== ALL_GENRES;

  const clearFilters = () => {
    setQuery("");
    setCategory("all");
    setGenre(ALL_GENRES);
    if (featuredId) {
      const next = new URLSearchParams(searchParams);
      next.delete("movie");
      setSearchParams(next, { replace: true });
    }
  };

  const handleRefresh = async () => {
    setIsRefreshing(true);
    setRefreshSuccess(false);
    setRefreshError("");

    try {
      if (isAdmin) {
        const report = await refreshMovieCatalogueFromTmdb();
        await queryClient.invalidateQueries({ queryKey: ["movies"] });
        setRefreshSuccess(`${report?.inserted ?? 0} added, ${report?.updated ?? 0} updated, ${report?.skipped ?? 0} skipped`);
        setRefreshError(Array.isArray(report?.errors) && report.errors.length
          ? report.errors.slice(0, 2).join("; ") : "");
      } else {
        await refetch();
        setRefreshSuccess("Trailer catalogue reloaded.");
      }
    } catch (err) {
      setRefreshError(err instanceof Error ? err.message : "Failed to refresh trailers");
    } finally {
      setIsRefreshing(false);
    }
  };

  const featuredRecord = featuredId
    ? records.find((record) => String(record.id) === String(featuredId))
    : null;

  return (
    <main className="cine-trailers-page min-h-screen bg-[var(--page)] pt-[var(--cine-nav-offset)]">
      {/* =====================================================
          HERO
      ===================================================== */}
      <section className="cine-trailers-hero relative overflow-hidden">
        <div className="cine-trailers-hero__glow" aria-hidden="true" />
        <div className="cine-trailers-hero__grid" aria-hidden="true" />

        <div className="relative mx-auto max-w-[1440px] px-4 py-10 sm:px-8 sm:py-14 lg:px-12">
          <p className="cine-trailers-eyebrow">
            <Sparkles size={13} />
            WATCH &middot; DISCOVER &middot; EXPERIENCE
          </p>

          <h1 className="cine-trailers-title mt-4">All Movie Trailers</h1>

          <p className="cine-trailers-lede">
            Step inside the story before the lights go down. Explore official
            trailers from the SRH CinePass catalogue, search by movie, and find
            your next big-screen obsession.
          </p>

          <div className="cine-trailers-hero__stats">
            <div className="cine-trailers-stat">
              <Film size={16} className="text-[var(--brand-text)]" />
              <span>
                <strong>{records.length}</strong> trailers available
              </span>
            </div>

            {records.length > 0 && (
              <div className="cine-trailers-stat">
                <Play size={16} className="text-[var(--brand-text)]" />
                <span>Official YouTube trailers</span>
              </div>
            )}
          </div>

          {featuredRecord && (
            <div className="cine-trailers-featured">
              <span className="cine-trailers-featured__tag">
                Opening from {featuredRecord.title}
              </span>

              <button
                type="button"
                onClick={() => setActiveTrailer(featuredRecord)}
                className="cine-trailers-featured__play"
                aria-label={`Play ${featuredRecord.title} trailer`}
              >
                <Play size={15} className="fill-current" />
                Play now
              </button>

              <button
                type="button"
                onClick={() => {
                  const next = new URLSearchParams(searchParams);
                  next.delete("movie");
                  setSearchParams(next, { replace: true });
                }}
                aria-label="Dismiss featured trailer"
                className="cine-trailers-featured__dismiss"
              >
                <X size={14} />
              </button>
            </div>
          )}
        </div>
      </section>

      {/* =====================================================
          SEARCH + FILTERS
      ===================================================== */}
      <section
        className="mx-auto max-w-[1440px] px-4 pb-14 sm:px-8 lg:px-12"
        aria-labelledby="trailer-catalogue-heading"
      >
        <div className="cine-trailers-controls">
          <div className="cine-trailers-search">
            <Search
              size={18}
              className="pointer-events-none absolute left-4 top-1/2 -translate-y-1/2 text-[var(--text-muted)]"
              aria-hidden="true"
            />

            <input
              type="search"
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              placeholder="Search trailers by movie name..."
              aria-label="Search trailers by movie name"
              className="cine-trailers-search__input"
            />

            {query && (
              <button
                type="button"
                onClick={() => setQuery("")}
                aria-label="Clear trailer search"
                className="cine-trailers-search__clear"
              >
                <X size={15} />
              </button>
            )}
          </div>

          <div
            className="cine-trailers-categories"
            role="group"
            aria-label="Filter trailers by release window"
          >
            {CATEGORIES.map((entry) => (
              <button
                key={entry.id}
                type="button"
                aria-pressed={category === entry.id}
                onClick={() => setCategory(entry.id)}
                className={`cine-trailers-chip ${
                  category === entry.id ? "is-active" : ""
                }`}
              >
                {entry.label}
              </button>
            ))}
          </div>

          {genres.length > 0 && (
            <div className="cine-trailers-genres">
              <label
                htmlFor="trailer-genre-filter"
                className="sr-only"
              >
                Filter trailers by genre
              </label>

              <select
                id="trailer-genre-filter"
                value={genre}
                onChange={(event) => setGenre(event.target.value)}
                className="cine-trailers-select"
              >
                <option value={ALL_GENRES}>All genres</option>
                {genres.map((name) => (
                  <option key={name} value={name}>
                    {name}
                  </option>
                ))}
              </select>

              <button
                type="button"
                onClick={handleRefresh}
                disabled={isFetching || isRefreshing}
                className="cine-trailers-refresh"
              >
                <RefreshCw
                  size={14}
                  className={isRefreshing ? "animate-spin" : ""}
                />
                {isRefreshing ? "Refreshing..." : isAdmin ? "Refresh from TMDB" : "Reload"}
              </button>
            </div>
          )}
        </div>

        {(isRefreshing || refreshSuccess || Boolean(refreshError)) && (
          <div
            className="cine-trailers-refresh-status"
            role="status"
            aria-live="polite"
          >
            {isRefreshing && (
              <span className="cine-trailers-refresh-status__success">
                <RefreshCw size={12} className="me-2 animate-spin" /> Refreshing trailers…
              </span>
            )}
            {!isRefreshing && refreshSuccess && (
              <span className="cine-trailers-refresh-status__success">
                <RefreshCw size={12} className="me-2" /> Trailers refreshed successfully
              </span>
            )}
            {!isRefreshing && refreshError && (
              <span className="cine-trailers-refresh-status__error">
                <AlertCircle size={12} className="me-2" /> {refreshError}
              </span>
            )}
          </div>
        )}

        <div className="mb-5 flex flex-wrap items-end justify-between gap-3">
          <div>
            <p className="cine-section-eyebrow">Trailer collection</p>
            <h2
              id="trailer-catalogue-heading"
              className="mt-1.5 text-2xl font-semibold tracking-tight text-[var(--text-primary)] sm:text-3xl"
            >
              {isLoading
                ? "Loading trailers"
                : `${filtered.length} trailer${filtered.length === 1 ? "" : "s"}`}
            </h2>
          </div>

          {hasFilters && !isLoading && (
            <button
              type="button"
              onClick={clearFilters}
              className="text-xs font-medium text-[var(--brand-text)] transition hover:text-[var(--brand-hover)]"
            >
              Clear filters
            </button>
          )}
        </div>

        {/* ---------------- ERROR ---------------- */}
        {isError && (
          <div
            role="alert"
            className="flex flex-col items-start gap-4 rounded-2xl border border-red-400/25 bg-red-400/[.07] px-5 py-6 text-sm text-red-200 sm:flex-row sm:items-center sm:justify-between"
          >
            <span className="flex items-start gap-2.5">
              <AlertCircle size={18} className="mt-0.5 shrink-0" />
              <span>
                <strong className="block font-semibold text-red-100">
                  We could not load the trailer catalogue.
                </strong>
                <span className="mt-1 block text-red-200/80">
                  {error?.message || "Please check your connection and try again."}
                </span>
              </span>
            </span>

            <button
              type="button"
              onClick={() => refetch()}
              className="flex items-center gap-1.5 rounded-full border border-red-300/30 px-3 py-1.5 text-xs font-medium text-red-100 transition hover:bg-red-300/10"
            >
              <RefreshCw size={13} />
              Try again
            </button>
          </div>
        )}

        {/* ---------------- LOADING ---------------- */}
        {!isError && isLoading && <SkeletonGrid />}

        {/* ---------------- EMPTY CATALOGUE ---------------- */}
        {!isError && !isLoading && records.length === 0 && (
          <div className="cine-trailers-empty">
            <span className="cine-trailers-empty__icon">
              <Film size={22} />
            </span>
            <h3 className="mt-3 text-lg font-semibold text-[var(--text-primary)]">
              No trailers are available yet
            </h3>
            <p className="mt-1 max-w-md text-sm text-[var(--text-muted)]">
              Official trailers will appear here as soon as they are added to
              the catalogue. In the meantime, browse the movies that are playing.
            </p>
            <Link to="/movies" className="cine-button-primary mt-5 inline-flex items-center gap-2 px-5 py-2.5 text-sm font-semibold">
              Browse movies
              <ArrowRight size={15} />
            </Link>
          </div>
        )}

        {/* ---------------- NO RESULTS ---------------- */}
        {!isError && !isLoading && records.length > 0 && filtered.length === 0 && (
          <div className="cine-trailers-empty">
            <span className="cine-trailers-empty__icon">
              <Search size={22} />
            </span>
            <h3 className="mt-3 text-lg font-semibold text-[var(--text-primary)]">
              No trailers match your search
            </h3>
            <p className="mt-1 max-w-md text-sm text-[var(--text-muted)]">
              Try a different movie name, release window or genre — or clear the
              filters to see the full collection.
            </p>
            <button
              type="button"
              onClick={clearFilters}
              className="cine-button-secondary mt-5 inline-flex items-center gap-2 px-5 py-2.5 text-sm font-medium"
            >
              Clear filters
            </button>
          </div>
        )}

        {/* ---------------- GRID ---------------- */}
        {!isError && !isLoading && filtered.length > 0 && (
          <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-3">
            {filtered.map((record, index) => (
              <TrailerCard
                key={record.id}
                movie={record}
                index={index}
                onPlay={setActiveTrailer}
              />
            ))}
          </div>
        )}

        {/* Explore link back into the catalogue */}
        {!isError && !isLoading && filtered.length > 0 && (
          <div className="mt-10 flex justify-center">
            <Link
              to="/movies"
              className="group inline-flex items-center gap-2 text-sm font-medium text-[var(--brand-text)] transition hover:text-[var(--brand-hover)]"
            >
              Explore the full movie catalogue
              <ArrowRight
                size={15}
                className="transition-transform group-hover:translate-x-0.5"
              />
            </Link>
          </div>
        )}
      </section>

      <TrailerModal
        open={Boolean(activeTrailer)}
        onClose={() => setActiveTrailer(null)}
        trailerKey={activeTrailer?.trailerKey}
        title={activeTrailer?.title}
      />
    </main>
  );
}
