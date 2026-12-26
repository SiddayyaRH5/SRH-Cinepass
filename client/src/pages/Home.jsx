import React from "react";
import { Link } from "react-router-dom";
import {
  Armchair,
  ArrowRight,
  ChevronLeft,
  ChevronRight,
  MapPin,
  Play,
  QrCode,
  ShieldCheck,
  Star,
  Ticket,
  Zap,
} from "lucide-react";

import { getMovies, getRecommendationHome, getShows } from "../lib/api";
import { useQuery } from "@tanstack/react-query";
import { queryKeys } from "../lib/queryKeys";
import MovieCard from "../components/MovieCard";
import RecommendationCarousel from "../components/RecommendationCarousel";
import RecommendationPreferences from "../components/RecommendationPreferences";
import Loading from "../components/Loading";
import { useLocationContext } from "../lib/LocationContext";
import { useAuth } from "../context/AuthContext";
import { localDateISO } from "../lib/formatters";

const RECOMMENDATION_EYEBROWS = {
  "for-you": "Picked for you",
  "because-you-watched": "Continue the story",
  "favourite-genres": "Your taste",
  trending: "Popular now",
  "hidden-gems": "Under the radar",
};

/*
 * Only genres the catalogue actually uses are shown as filters. The order is
 * curated so the row stays short instead of listing every TMDB genre.
 */
const CORE_GENRES = [
  "Action",
  "Comedy",
  "Drama",
  "Thriller",
  "Romance",
  "Sci-Fi",
];

const GENRE_ALIASES = {
  "science fiction": "Sci-Fi",
  "sci fi": "Sci-Fi",
  "sci-fi": "Sci-Fi",
};

function canonicalGenre(name) {
  const key = String(name).trim().toLowerCase();
  return GENRE_ALIASES[key] || String(name).trim();
}

const HERO_BENEFITS = [
  { icon: Zap, label: "Instant Booking" },
  { icon: Armchair, label: "Choose Your Seats" },
  { icon: QrCode, label: "Digital Tickets" },
  { icon: ShieldCheck, label: "Secure Payments" },
];

const FEATURE_STRIP = [
  {
    icon: Zap,
    title: "Instant Booking",
    description: "Book in seconds",
  },
  {
    icon: Armchair,
    title: "Choose Your Seats",
    description: "Live seat availability",
  },
  {
    icon: QrCode,
    title: "Digital Tickets",
    description: "Scan and enter easily",
  },
  {
    icon: ShieldCheck,
    title: "Secure Payments",
    description: "Safe payment options",
  },
  {
    icon: Star,
    title: "Verified Reviews",
    description: "Genuine moviegoer reviews",
  },
];

/**
 * Normalise the many shapes the catalogue uses for genres into a list of
 * human-readable names. TMDB-backed movies expose `genres: [{ name }]` while
 * locally-created movies often use a comma-separated `genre` string.
 */
function getMovieGenres(movie) {
  if (!movie) return [];
  const names = new Set();

  if (movie.genre) {
    String(movie.genre)
      .split(",")
      .map((value) => value.trim())
      .filter(Boolean)
      .forEach((value) => names.add(canonicalGenre(value)));
  }

  if (Array.isArray(movie.genres)) {
    movie.genres.forEach((genre) => {
      if (genre?.name) names.add(canonicalGenre(genre.name));
    });
  }

  return Array.from(names);
}

function getMoviePoster(movie) {
  if (!movie) return "";
  return movie.posterUrl || movie.poster_path || movie.poster || "";
}

function getMovieId(movie) {
  return movie?.id ?? movie?._id;
}

function FeaturedSideCard({ movie, position, onSelect }) {
  const poster = getMoviePoster(movie);
  const title = movie?.title || "Untitled";
  const rating = Number(movie?.rating ?? movie?.vote_average ?? 0);

  return (
    <button
      type="button"
      onClick={onSelect}
      className={`cp-feat-side cp-feat-side--${position}`}
      aria-label={`Show ${title} as the featured movie`}
      title={title}
    >
      {poster ? (
        <img src={poster} alt={title} className="cp-feat-img" loading="lazy" decoding="async" />
      ) : (
        <span className="cp-feat-fallback">{title}</span>
      )}

      <span className="cp-feat-shade" aria-hidden="true" />

      {rating > 0 && (
        <span className="cp-feat-rating">
          <Star size={10} className="fill-current" />
          {rating.toFixed(1)}
        </span>
      )}

      <span className="cp-feat-side-title">{title}</span>
    </button>
  );
}

function FeaturedCenterCard({ movie }) {
  if (!movie) return null;

  const poster = getMoviePoster(movie);
  const title = movie?.title || "Untitled";
  const id = getMovieId(movie);
  const rating = Number(movie?.rating ?? movie?.vote_average ?? 0);
  const genreText =
    getMovieGenres(movie).slice(0, 2).join(" • ") ||
    movie?.language ||
    "Cinema";
  const tagline = String(movie?.tagline || movie?.description || "").trim();

  return (
    <article className="cp-feat-center">
      <Link
        to={`/movie/${id}`}
        className="absolute inset-0 z-[1]"
        aria-label={`View ${title}`}
      >
        {poster ? (
          <img
            src={poster}
            alt={title}
            className="cp-feat-img"
            loading="eager"
            fetchPriority="high"
          />
        ) : (
          <span className="cp-feat-fallback">{title}</span>
        )}
      </Link>

      <span className="cp-feat-shade" aria-hidden="true" />

      {rating > 0 && (
        <span className="cp-feat-rating">
          <Star size={11} className="fill-current" />
          {rating.toFixed(1)}
        </span>
      )}

      <div className="cp-feat-center-body">
        <h3 className="cp-feat-title">{title}</h3>
        <p className="cp-feat-genres">{genreText}</p>
        {tagline && <p className="cp-feat-tagline">{tagline}</p>}
        <Link to={`/movie/${id}`} className="cp-feat-book">
          Book Now
          <ArrowRight size={13} />
        </Link>
      </div>
    </article>
  );
}

export default function Home() {
  const { selectedLocation } = useLocationContext();
  const { user } = useAuth();

  const [activeFeatured, setActiveFeatured] = React.useState(0);
  const [activeGenre, setActiveGenre] = React.useState("All Movies");

  const { data: moviesData, isLoading: moviesLoading } = useQuery({
    queryKey: queryKeys.movies.all(),
    queryFn: async () => {
      const data = await getMovies();
      return Array.isArray(data) ? data : [];
    },
    staleTime: 1000 * 60 * 5,
  });

  const { data: showsData, isLoading: showsLoading } = useQuery({
    queryKey: queryKeys.shows.all(),
    queryFn: async () => {
      const data = await getShows();
      return Array.isArray(data) ? data : [];
    },
    staleTime: 1000 * 60 * 1,
  });

  const loading = moviesLoading || showsLoading;

  const { data: recommendationData, isLoading: recommendationsLoading } = useQuery({
    queryKey: queryKeys.recommendations.home(user?.id),
    queryFn: getRecommendationHome,
    staleTime: 1000 * 60,
  });

  const trendingSection = (recommendationData?.sections || []).find(
    (s) => s.key === "trending"
  );
  const trendingData = trendingSection?.items || [];

  const recommendationSections = (recommendationData?.sections || [])
    .filter(
      (section) =>
        Array.isArray(section.items) && section.items.length > 0 && section.key !== "trending"
    )
    .sort((a, b) => (a.key || "").localeCompare(b.key || ""));

  const movies = (moviesData || [])
    .filter((m) => {
      const hasPosterField =
        "posterUrl" in m || "poster_path" in m || "poster" in m;
      if (!hasPosterField) return true;
      const p = m.posterUrl || m.poster_path || m.poster;
      return p && String(p).trim() !== "";
    })
    .sort((a, b) => {
      const dateA = a.releaseDate || a.release_date;
      const dateB = b.releaseDate || b.release_date;
      if (!dateA && !dateB) return 0;
      if (!dateA) return 1;
      if (!dateB) return -1;
      return new Date(dateB).getTime() - new Date(dateA).getTime();
    });

  const today = localDateISO();

  /*
   * "Now Showing" means the title can actually be booked: it is released and
   * has at least one non-expired, non-cancelled show from today onwards.
   * Expired rows are kept by the API for history, so filtering on status
   * alone would advertise movies that can no longer be watched.
   */
  const nowShowing = movies.filter((m) => {
    const releaseDate = m.releaseDate || m.release_date;
    if (releaseDate && releaseDate > today) return false;

    return (
      showsData?.some((show) => {
        if (show.movie?.id?.toString() !== m.id?.toString()) return false;
        if (["ARCHIVED", "CANCELLED", "EXPIRED"].includes(show.status)) return false;
        return !show.showDate || show.showDate >= today;
      }) ?? false
    );
  });

  const comingSoon = movies.filter((m) => {
    const d = m.releaseDate || m.release_date;
    if (!d) return false;
    return d > today;
  });

  // Featured hero movies (up to 5). Priority uses real available signals only:
  // 1) released + has bookable non-expired/non-cancelled show now (strongest)
  // 2) number of active bookable shows (real demand/supply proxy)
  // 3) rating / vote_average (real quality signal)
  // 4) release date (recency tie-breaker)
  // No popularity/voteCount/featured backend fields exist in the movie DTO.
  const featuredMovies = React.useMemo(() => {
    const bookableShowCount = (movie) =>
      (showsData || []).filter((show) => {
        if (show.movie?.id?.toString() !== movie.id?.toString()) return false;
        if (["ARCHIVED", "CANCELLED", "EXPIRED"].includes(show.status)) return false;
        return !show.showDate || show.showDate >= today;
      }).length;

    const uniqueById = (list) => {
      const seen = new Set();
      const out = [];
      for (const movie of list) {
        const id = String(getMovieId(movie) ?? "");
        if (!id || seen.has(id)) continue;
        seen.add(id);
        out.push(movie);
      }
      return out;
    };

    const ranked = uniqueById(movies)
      .filter((movie) => {
        const poster = getMoviePoster(movie);
        return Boolean(poster && String(poster).trim());
      })
      .map((movie) => {
        const releaseDate = movie.releaseDate || movie.release_date;
        const released = !releaseDate || releaseDate <= today;
        const shows = bookableShowCount(movie);
        const bookableNow = released && shows > 0;
        const ratingRaw = Number(movie?.rating ?? movie?.vote_average ?? 0);
        const rating = Number.isFinite(ratingRaw) ? ratingRaw : 0;
        const releaseTs = releaseDate ? new Date(releaseDate).getTime() : 0;
        return { movie, bookableNow, shows, rating, releaseTs: Number.isFinite(releaseTs) ? releaseTs : 0 };
      })
      .sort((a, b) => {
        if (a.bookableNow !== b.bookableNow) return a.bookableNow ? -1 : 1;
        if (a.shows !== b.shows) return b.shows - a.shows;
        if (a.rating !== b.rating) return b.rating - a.rating;
        return b.releaseTs - a.releaseTs;
      })
      .map((entry) => entry.movie);

    // Prefer bookable-now titles first; keep ranked fallback when catalogue is sparse.
    const bookableFirst = ranked.filter((movie) => {
      const releaseDate = movie.releaseDate || movie.release_date;
      const released = !releaseDate || releaseDate <= today;
      return released && bookableShowCount(movie) > 0;
    });
    const source = bookableFirst.length ? [...bookableFirst, ...ranked.filter((m) => !bookableFirst.includes(m))] : ranked;

    return uniqueById(source).slice(0, 5);
  }, [movies, showsData, today]);

  const genreFilters = React.useMemo(() => {
    const preferred = CORE_GENRES.filter((name) =>
      nowShowing.some((movie) =>
        getMovieGenres(movie).some(
          (genre) => genre.toLowerCase() === name.toLowerCase()
        )
      )
    );

    return ["All Movies", ...preferred];
  }, [nowShowing]);

  const filteredNowShowing = React.useMemo(() => {
    if (activeGenre === "All Movies") return nowShowing;

    const target = activeGenre.toLowerCase();
    return nowShowing.filter((movie) =>
      getMovieGenres(movie).some((name) => name.toLowerCase() === target)
    );
  }, [nowShowing, activeGenre]);

  // The homepage shows a curated row; the full catalogue lives on /movies.
  const visibleNowShowing = filteredNowShowing.slice(0, 10);

  React.useEffect(() => {
    if (activeFeatured >= featuredMovies.length) {
      setActiveFeatured(0);
    }
  }, [featuredMovies.length, activeFeatured]);

  // Automatically advance the featured hero carousel every 6 seconds.
  // Recreate the timer when the available movie count changes and clean it
  // up on unmount so navigation never leaves a stale interval behind.
  React.useEffect(() => {
    if (featuredMovies.length < 2) return undefined;

    const rotationTimer = window.setInterval(() => {
      setActiveFeatured((current) => (current + 1) % featuredMovies.length);
    }, 6000);

    return () => window.clearInterval(rotationTimer);
  }, [featuredMovies.length]);

  React.useEffect(() => {
    if (!genreFilters.includes(activeGenre)) {
      setActiveGenre("All Movies");
    }
  }, [genreFilters, activeGenre]);

  if (loading) {
    return (
      <div className="min-h-screen pt-28">
        <Loading label="Preparing your cinema..." />
      </div>
    );
  }

  const featuredCount = featuredMovies.length;
  const safeActive = featuredCount ? activeFeatured % featuredCount : 0;
  const centerMovie = featuredMovies[safeActive] || null;
  const leftMovie =
    featuredCount >= 3
      ? featuredMovies[(safeActive + featuredCount - 1) % featuredCount]
      : null;
  const rightMovie =
    featuredCount >= 3
      ? featuredMovies[(safeActive + 1) % featuredCount]
      : null;
  const farLeftMovie =
    featuredCount >= 5
      ? featuredMovies[(safeActive + featuredCount - 2) % featuredCount]
      : null;
  const farRightMovie =
    featuredCount >= 5
      ? featuredMovies[(safeActive + 2) % featuredCount]
      : null;

  const goPrevious = () =>
    setActiveFeatured((index) =>
      featuredCount ? (index - 1 + featuredCount) % featuredCount : 0
    );
  const goNext = () =>
    setActiveFeatured((index) =>
      featuredCount ? (index + 1) % featuredCount : 0
    );

  const heroPrimaryHref = centerMovie
    ? `/movie/${getMovieId(centerMovie)}`
    : "/movies";

  return (
    <main className="min-h-screen bg-[var(--page)]">
      {/* ============================================================
          CINEMATIC HERO — LEFT promo, RIGHT featured movie carousel
      ============================================================ */}
      <section className="home-hero relative overflow-hidden pt-[var(--cine-nav-offset)] pb-10 sm:pb-14">
        <picture>
          <source srcSet="/backgroundImage.webp" type="image/webp" />
          <img
            src="/backgroundImage.png"
            alt=""
            aria-hidden="true"
            loading="eager"
            fetchPriority="high"
            className="home-hero__backdrop absolute inset-0 h-full w-full object-cover"
          />
        </picture>
        <div className="home-hero__overlay home-hero__overlay--horizontal absolute inset-0" />
        <div className="home-hero__overlay home-hero__overlay--vertical absolute inset-0" />
        <div
          aria-hidden="true"
          className="home-hero__glow pointer-events-none absolute -right-32 top-0 h-[420px] w-[420px] rounded-full bg-cyan-500/20 blur-[130px]"
        />
        <div
          aria-hidden="true"
          className="home-hero__glow pointer-events-none absolute -left-24 bottom-0 h-[320px] w-[320px] rounded-full bg-blue-600/20 blur-[120px]"
        />
        <div className="home-hero__noise cine-noise absolute inset-0" />

        <div className="relative mx-auto max-w-[1440px] px-4 sm:px-8 lg:px-12">
          <div className="grid items-center gap-8 sm:gap-10 lg:grid-cols-[minmax(0,0.92fr)_minmax(0,1.08fr)] lg:gap-10 xl:gap-14">
            {/* ---------------- LEFT: promotional copy ---------------- */}
            <div className="order-1">
              <p className="home-hero__eyebrow inline-flex items-center rounded-full px-3.5 py-1.5 text-[11px] font-semibold uppercase tracking-[0.32em] backdrop-blur-md">
                BOOK · WATCH · ENJOY
              </p>

              <h1 className="home-hero__title mt-4 text-4xl font-bold leading-[1.05] tracking-tight sm:text-5xl lg:text-[3.25rem] xl:text-6xl">
                Book Movie Tickets in{" "}
                <span className="cine-gradient-text">Just a Few Clicks!</span>
              </h1>

              <p className="home-hero__description mt-4 max-w-xl text-sm leading-6 sm:text-base">
                Discover the latest movies, choose your favourite theatre,
                select your seats and book instantly.
              </p>

              <div className="mt-6 flex flex-wrap items-center gap-3">
                <Link
                  to={heroPrimaryHref}
                  className="cine-button-primary inline-flex min-w-[170px] items-center justify-center gap-2 px-6 py-3 text-sm font-semibold"
                >
                  <Ticket size={16} />
                  <span className="whitespace-nowrap">Book Tickets Now</span>
                  <ArrowRight size={16} />
                </Link>

                <Link
                  to="/trailers"
                  className="cine-button-secondary inline-flex min-w-[150px] items-center justify-center gap-2 px-6 py-3 text-sm font-medium"
                >
                  <Play size={15} className="fill-current" />
                  <span className="whitespace-nowrap">Watch Trailers</span>
                </Link>
              </div>

              <ul className="home-hero__benefits mt-6 grid grid-cols-2 gap-x-4 gap-y-2.5 text-[12px] sm:flex sm:flex-wrap sm:gap-x-5">
                {HERO_BENEFITS.map(({ icon: Icon, label }) => (
                  <li key={label} className="flex items-center gap-2">
                    <span className="home-hero__benefit-icon grid h-6 w-6 shrink-0 place-items-center rounded-md">
                      <Icon size={13} />
                    </span>
                    <span className="whitespace-nowrap">{label}</span>
                  </li>
                ))}
              </ul>
            </div>

            {/* ---------------- RIGHT: featured carousel ---------------- */}
            <div className="order-2">
              {featuredCount ? (
                <div
                  className="cp-feat-carousel"
                  role="group"
                  aria-roledescription="carousel"
                  aria-label="Featured movies"
                  tabIndex={0}
                  onKeyDown={(event) => {
                    if (event.key === "ArrowLeft") {
                      event.preventDefault();
                      goPrevious();
                    }
                    if (event.key === "ArrowRight") {
                      event.preventDefault();
                      goNext();
                    }
                  }}
                >
                  <div className={`cp-feat-stage ${featuredCount >= 5 ? "cp-feat-stage--five" : ""}`}>
                    {farLeftMovie && (
                      <FeaturedSideCard
                        movie={farLeftMovie}
                        position="far-left"
                        onSelect={() =>
                          setActiveFeatured(
                            (safeActive - 2 + featuredCount) % featuredCount
                          )
                        }
                      />
                    )}

                    {leftMovie && (
                      <FeaturedSideCard
                        movie={leftMovie}
                        position={featuredCount >= 5 ? "left" : "left"}
                        onSelect={() =>
                          setActiveFeatured(
                            (safeActive - 1 + featuredCount) % featuredCount
                          )
                        }
                      />
                    )}

                    <FeaturedCenterCard movie={centerMovie} />

                    {rightMovie && (
                      <FeaturedSideCard
                        movie={rightMovie}
                        position={featuredCount >= 5 ? "right" : "right"}
                        onSelect={() =>
                          setActiveFeatured((safeActive + 1) % featuredCount)
                        }
                      />
                    )}

                    {farRightMovie && (
                      <FeaturedSideCard
                        movie={farRightMovie}
                        position="far-right"
                        onSelect={() =>
                          setActiveFeatured((safeActive + 2) % featuredCount)
                        }
                      />
                    )}

                    {featuredCount > 1 && (
                      <>
                        <button
                          type="button"
                          className="cp-feat-arrow cp-feat-arrow--prev"
                          onClick={goPrevious}
                          aria-label="Previous featured movie"
                        >
                          <ChevronLeft size={18} />
                        </button>
                        <button
                          type="button"
                          className="cp-feat-arrow cp-feat-arrow--next"
                          onClick={goNext}
                          aria-label="Next featured movie"
                        >
                          <ChevronRight size={18} />
                        </button>
                      </>
                    )}
                  </div>

                  {featuredCount > 1 && (
                    <div className="cp-feat-dots" role="tablist" aria-label="Featured movie selection">
                      {featuredMovies.map((movie, index) => (
                        <button
                          key={getMovieId(movie) ?? `featured-${index}`}
                          type="button"
                          role="tab"
                          aria-selected={index === safeActive}
                          aria-label={`Go to featured movie ${index + 1}: ${
                            movie.title || "Untitled"
                          }`}
                          className={index === safeActive ? "is-active" : ""}
                          onClick={() => setActiveFeatured(index)}
                        />
                      ))}
                    </div>
                  )}
                </div>
              ) : (
                <div className="flex h-[360px] items-center justify-center rounded-2xl border border-[var(--border)] bg-[var(--surface)] text-sm text-[var(--text-muted)]">
                  Featured movies are coming soon.
                </div>
              )}
            </div>

          </div>
        </div>
      </section>

      {/* ============================================================
          BOOKING BENEFITS STRIP
      ============================================================ */}
      <section className="mx-auto max-w-[1440px] px-4 pb-2 pt-6 sm:px-8 lg:px-12">
        <ul className="home-feature-strip grid grid-cols-2 gap-3 rounded-2xl border border-[var(--border)] bg-[var(--surface)]/70 p-3 backdrop-blur-md sm:grid-cols-3 xl:grid-cols-5 sm:p-4">
          {FEATURE_STRIP.map(({ icon: Icon, title, description }) => (
            <li
              key={title}
              className="group flex items-center gap-3 rounded-xl px-2 py-2 transition-colors hover:bg-[var(--brand-subtle)] last:col-span-2 sm:last:col-span-1"
            >
              <span className="home-feature-icon grid h-10 w-10 shrink-0 place-items-center rounded-lg">
                <Icon size={18} />
              </span>
              <span className="min-w-0">
                <span className="block text-[13px] font-semibold leading-tight text-[var(--text-primary)] sm:text-sm">
                  {title}
                </span>
                <span className="mt-0.5 hidden truncate text-[11px] text-[var(--text-muted)] xl:block">
                  {description}
                </span>
              </span>
            </li>
          ))}
        </ul>
      </section>

      {/* ============================================================
          NOW SHOWING + GENRE FILTERS
      ============================================================ */}
      <section className="mx-auto max-w-[1440px] px-4 pb-6 pt-8 sm:px-8 lg:px-12">
        <div className="mb-4 flex flex-wrap items-end justify-between gap-3">
          <div>
            <h2 className="text-3xl font-semibold tracking-tight text-[var(--text-primary)] sm:text-4xl">
              Now Showing
            </h2>
            <p className="mt-1 text-sm text-[var(--text-muted)]">
              Big stories. Better seats. One place.
            </p>
          </div>

          <Link
            to="/movies"
            className="group inline-flex items-center gap-1.5 text-sm font-medium text-[var(--brand-text)] transition hover:text-[var(--brand-hover)]"
          >
            View All
            <ArrowRight
              size={16}
              className="transition-transform group-hover:translate-x-0.5"
            />
          </Link>
        </div>

        {nowShowing.length > 0 && (
          <div
            className="mb-5 flex flex-nowrap gap-2 overflow-x-auto pb-1 cine-hscroll sm:flex-wrap sm:overflow-visible"
            role="tablist"
            aria-label="Filter movies by genre"
          >
            {genreFilters.map((genre) => (
              <button
                key={genre}
                type="button"
                role="tab"
                aria-selected={activeGenre === genre}
                onClick={() => setActiveGenre(genre)}
                className={`shrink-0 rounded-full border px-4 py-2 text-xs font-semibold transition ${
                  activeGenre === genre
                    ? "border-transparent bg-gradient-to-r from-[#08b9f5] to-[#2563eb] text-[#041018] shadow-[0_8px_20px_rgba(8,145,245,0.28)]"
                    : "border-[var(--border)] bg-[var(--surface)] text-[var(--text-secondary)] hover:border-[var(--brand)] hover:text-[var(--brand-text)]"
                }`}
              >
                {genre}
              </button>
            ))}
          </div>
        )}

        {visibleNowShowing.length ? (
          <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 sm:gap-4 lg:grid-cols-5">
            {visibleNowShowing.map((movie, index) => (
              <MovieCard
                key={getMovieId(movie) ?? `now-${index}`}
                movie={movie}
                index={index}
              />
            ))}
          </div>
        ) : (
          <div className="rounded-2xl border border-[var(--border)] bg-[var(--surface)] px-6 py-10 text-center text-sm text-[var(--text-muted)]">
            {nowShowing.length
              ? "No movies match this genre right now."
              : "No movies are available right now."}
          </div>
        )}
      </section>

      {/* ============================================================
          COMING SOON
      ============================================================ */}
      {comingSoon.length > 0 && (
        <section className="mx-auto max-w-[1440px] px-4 pb-10 pt-6 sm:px-8 lg:px-12">
          <div className="mb-4 flex flex-wrap items-end justify-between gap-3">
            <div>
              <h2 className="text-2xl font-semibold tracking-tight text-[var(--text-primary)] sm:text-3xl">
                Coming Soon
              </h2>
              <p className="mt-1 text-sm text-[var(--text-muted)]">
                Movies releasing soon.
              </p>
            </div>

            <Link
              to="/movies?availability=upcoming"
              className="group inline-flex items-center gap-1.5 text-sm font-medium text-[var(--brand-text)] transition hover:text-[var(--brand-hover)]"
            >
              View All
              <ArrowRight
                size={16}
                className="transition-transform group-hover:translate-x-0.5"
              />
            </Link>
          </div>

          <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 sm:gap-4 lg:grid-cols-5">
            {comingSoon.slice(0, 10).map((movie, index) => (
              <MovieCard
                key={getMovieId(movie) ?? `soon-${index}`}
                movie={movie}
                index={index}
              />
            ))}
          </div>
        </section>
      )}

      {/* ============================================================
          TRENDING (single distinct collection — no duplicate heading)
      ============================================================ */}
      {trendingData.length > 0 && (
        <RecommendationCarousel
          id="home-trending"
          eyebrow="Popular now"
          title="Trending For You"
          subtitle="What SRH CinePass viewers are engaging with right now."
          items={trendingData}
          isLoading={recommendationsLoading}
        />
      )}

      {/* ============================================================
          PERSONALISED RECOMMENDATIONS
      ============================================================ */}
      {recommendationsLoading ? (
        <RecommendationCarousel
          id="home-loading"
          title="Recommended For You"
          subtitle="Learning what you love..."
          isLoading
        />
      ) : recommendationSections.length ? (
        <>
          {recommendationData?.personalized &&
            recommendationData?.preferences && (
            <div className="mx-auto max-w-[1440px] px-5 pt-3 sm:px-8 lg:px-12">
              <RecommendationPreferences
                preferences={recommendationData.preferences}
                defaultOpen={!recommendationData.hasPreferences}
              />
            </div>
          )}

          {recommendationSections.map((section) => (
            <RecommendationCarousel
              key={section.key}
              id={section.key}
              eyebrow={RECOMMENDATION_EYEBROWS[section.key] || "Picked for you"}
              title={section.title}
              subtitle={section.subtitle}
              items={section.items}
            />
          ))}
        </>
      ) : null}

      {/* ============================================================
          THEATRE PROMO
      ============================================================ */}
      <section className="mx-auto max-w-[1440px] px-4 pb-16 pt-6 sm:px-8 lg:px-12">
        <div className="home-theatre relative overflow-hidden rounded-3xl p-5 sm:p-8">
          <div
            aria-hidden="true"
            className="absolute -right-10 -top-10 h-48 w-48 rounded-full bg-cyan-300/10 blur-3xl"
          />

          <div className="relative flex flex-col items-start justify-between gap-5 md:flex-row md:items-center">
            <div>
              <p className="home-theatre__eyebrow text-xs font-semibold uppercase tracking-[.25em]">
                Your city, your screen
              </p>

              <h2 className="mt-1 text-2xl font-semibold sm:text-3xl">
                Find the best theatre near you.
              </h2>

              <p className="mt-1 flex items-center gap-2 text-sm text-[var(--text-muted)]">
                <MapPin size={15} className="text-[var(--brand-text)]" />
                {selectedLocation?.city || "Choose a location to begin"}
              </p>
            </div>

            <Link
              to="/theaters"
              className="home-theatre__cta rounded-full px-5 py-2.5 text-sm font-medium transition"
            >
              Explore theatres
              <ArrowRight className="ml-2 inline" size={16} />
            </Link>
          </div>
        </div>
      </section>
    </main>
  );
}
