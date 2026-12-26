import React from "react";
import { useMutation, useQueries, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, useNavigate, useParams } from "react-router-dom";
import {
  AlertCircle,
  ArrowLeft,
  ArrowRight,
  Bookmark,
  BookmarkCheck,
  CalendarDays,
  Clock3,
  Globe,
  Loader2,
  MapPin,
  Play,
  RefreshCw,
  Star,
  ThumbsDown,
  ThumbsUp,
  Ticket,
} from "lucide-react";
import toast from "react-hot-toast";

import {
  getMovie,
  getMovieCities,
  getMovieInteractionState,
  getMovieShowTimes,
  getMovieTheatres,
  getSimilarRecommendations,
  recordMovieInteraction,
} from "../lib/api";
import Loading from "../components/Loading";
import CinePassVibe from "../components/CinePassVibe";
import RecommendationCarousel from "../components/RecommendationCarousel";
import MovieGallery from "../components/MovieGallery";
import TrailerModal from "../components/TrailerModal";
import { useLocationContext } from "../lib/LocationContext";
import { useAuth } from "../context/AuthContext";
import { queryKeys } from "../lib/queryKeys";
import {
  formatDate,
  formatDuration,
  formatLanguage,
  formatTime,
  money,
} from "../lib/formatters";
import {
  getMovieGenres,
  getReleaseDate,
  getTrailerKey,
  getYouTubeThumbnail,
  getYouTubeWatchUrl,
} from "../lib/movieMedia";
import { computeSevenDayDates } from "../lib/istCalendar";

// ---------------------------------------------------------------------------
// Small presentational helpers. Kept local so the booking panel stays readable
// and reuses the existing SRH CinePass electric-blue visual language.
// ---------------------------------------------------------------------------

function StepHeader({ number, title, hint }) {
  return (
    <div className="mb-2 flex items-center gap-2.5">
      <span className="grid h-6 w-6 shrink-0 place-items-center rounded-full bg-[var(--brand-subtle)] text-[10px] font-semibold text-[var(--brand-text)]">
        {number}
      </span>

      <div className="min-w-0">
        <h3 className="text-sm font-semibold text-[var(--text-primary)]">
          {title}
        </h3>

        {hint && (
          <p className="mt-0 text-[11px] text-[var(--text-muted)]">{hint}</p>
        )}
      </div>
    </div>
  );
}

function InlineLoading({ label }) {
  return (
    <div className="flex items-center gap-2 rounded-xl border border-[var(--border)] bg-[var(--surface-soft)] px-4 py-3 text-sm text-[var(--text-muted)]">
      <Loader2 size={15} className="animate-spin" />
      {label}
    </div>
  );
}

function EmptyState({ children }) {
  return (
    <div className="rounded-xl border border-[var(--border)] bg-[var(--surface-soft)] px-4 py-5 text-sm text-[var(--text-muted)]">
      {children}
    </div>
  );
}

function ErrorState({ message, onRetry }) {
  return (
    <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-red-400/25 bg-red-400/[.07] px-4 py-3 text-sm text-red-200">
      <span className="flex items-center gap-2">
        <AlertCircle size={15} className="shrink-0" />
        {message || "Something went wrong."}
      </span>

      {onRetry && (
        <button
          type="button"
          onClick={onRetry}
          className="flex items-center gap-1.5 rounded-lg border border-red-300/30 px-2.5 py-1 text-xs text-red-100 transition hover:bg-red-300/10"
        >
          <RefreshCw size={12} />
          Retry
        </button>
      )}
    </div>
  );
}

function SelectChip({ active, onClick, children }) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-pressed={active}
      className={`
        rounded-full border px-3 py-1.5 text-xs transition
        ${
          active
            ? "border-[var(--brand)] bg-[var(--brand-subtle)] text-[var(--brand-text)]"
            : "border-[var(--border)] bg-[var(--surface)] text-[var(--text-secondary)] hover:border-[var(--brand)] hover:text-[var(--text-primary)]"
        }
      `}
    >
      {children}
    </button>
  );
}

function ReactionButton({
  active,
  onClick,
  disabled,
  icon: Icon,
  label,
  activeLabel,
  ariaLabel,
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      aria-pressed={active}
      aria-label={ariaLabel}
      className={`
        flex items-center gap-1.5 rounded-full border px-3 py-1.5 text-xs transition
        ${
          active
            ? "border-[var(--brand)] bg-[var(--brand-subtle)] text-[var(--brand-text)]"
            : "border-[var(--border)] bg-[var(--surface)] text-[var(--text-secondary)] hover:border-[var(--brand)] hover:text-[var(--text-primary)]"
        }
        disabled:cursor-wait disabled:opacity-60
      `}
    >
      <Icon size={14} className="shrink-0" />
      {active ? activeLabel : label}
    </button>
  );
}

/**
 * Shown instead of the booking flow when a movie has been retired from the
 * active catalogue. The movie page itself still works, so an old bookmark or
 * a shared link explains what happened instead of failing.
 */
function ArchivedNotice() {
  return (
    <div
      role="status"
      className="rounded-2xl border border-amber-300/25 bg-amber-300/[.07] px-5 py-6 text-sm text-amber-100/80"
    >
      <p className="font-semibold text-amber-100">
        This movie is no longer in theatres.
      </p>

      <p className="mt-2 leading-6 text-amber-100/60">
        It has been retired from the active catalogue, so new bookings are
        closed. Existing tickets, bookings and payment records are unaffected.
      </p>
    </div>
  );
}

function parseCast(movie) {
  if (!movie?.castJson) return [];

  try {
    const cast = JSON.parse(movie.castJson);
    if (!Array.isArray(cast)) return [];
    return cast.filter((member) => member && member.name);
  } catch {
    return [];
  }
}

/**
 * In-page section navigation. Every section stays mounted and readable (the
 * page content is never hidden behind a tab), while the tab strip tracks the
 * section in view and supports Left/Right arrow keys.
 */
function MovieSectionNav({ sections, activeId, onSelect }) {
  if (sections.length < 2) return null;

  const moveFocus = (event, index) => {
    if (event.key !== "ArrowRight" && event.key !== "ArrowLeft") return;

    event.preventDefault();
    const direction = event.key === "ArrowRight" ? 1 : -1;
    const next = (index + direction + sections.length) % sections.length;

    onSelect(sections[next].id);
    document.getElementById(`cine-section-tab-${sections[next].id}`)?.focus();
  };

  return (
    <div className="cine-detail-tabs-wrap">
      <nav aria-label="Movie sections" className="cine-detail-tabs">
        {sections.map((section, index) => {
          const active = activeId === section.id;

          return (
            <button
              key={section.id}
              id={`cine-section-tab-${section.id}`}
              type="button"
              aria-current={active ? "location" : undefined}
              onClick={() => onSelect(section.id)}
              onKeyDown={(event) => moveFocus(event, index)}
              className={`cine-detail-tab ${active ? "is-active" : ""}`}
            >
              {section.label}
            </button>
          );
        })}
      </nav>
    </div>
  );
}

export default function MovieDetails() {
  const { id } = useParams();
  const navigate = useNavigate();
  const { selectedLocation } = useLocationContext();
  const { user, isAuthenticated } = useAuth();
  const queryClient = useQueryClient();

  const {
    data: movie,
    isLoading: movieLoading,
    isError: movieError,
    refetch: refetchMovie,
  } = useQuery({
    queryKey: ["movies", "detail", id],
    queryFn: async () => {
      const data = await getMovie(id);
      return data;
    },
    staleTime: 1000 * 60 * 5,
    enabled: !!id,
  });

  const [showAllCast, setShowAllCast] = React.useState(false);
  const [playingTrailer, setPlayingTrailer] = React.useState(false);
  const [readMore, setReadMore] = React.useState(false);
  const [activeSection, setActiveSection] = React.useState("overview");

  const [cities, setCities] = React.useState([]);
  const [citiesLoading, setCitiesLoading] = React.useState(true);
  const [citiesError, setCitiesError] = React.useState("");
  const [selectedCityId, setSelectedCityId] = React.useState(null);

  const [theatres, setTheatres] = React.useState([]);
  const [theatresLoading, setTheatresLoading] = React.useState(false);
  const [theatresError, setTheatresError] = React.useState("");
  const [selectedTheatreId, setSelectedTheatreId] = React.useState(null);

  // Seven-day calendar starting from today (IST). Each entry:
  // { dateStr, dayLabel, dayNumber, month, isToday, isPast }
  const [sevenDayDates, _setSevenDayDates] = React.useState(
    computeSevenDayDates()
  );

  const [selectedDate, setSelectedDate] = React.useState(null);
  const [selectedShowId, setSelectedShowId] = React.useState(null);
  const dateStripRef = React.useRef(null);
  const showtimeStripRef = React.useRef(null);

  const [showtimes, setShowtimes] = React.useState([]);
  const [showtimesLoading, setShowtimesLoading] = React.useState(false);
  const [showtimesError, setShowtimesError] = React.useState("");

  const retry = React.useCallback(() => {
    refetchMovie();
  }, [refetchMovie]);

  const movieLoaded = movieLoading === false;

  // Derived directly from the loaded movie so discovery effects can never
  // start against a retired title while a separate state update is pending.
  const archived = movie?.status === "ARCHIVED";

  // Similar movies come from the backend scoring engine, which only returns
  // active, poster-backed catalogue titles and explains every match.
  const { data: similarMovies = [], isLoading: recsLoading } = useQuery({
    queryKey: queryKeys.recommendations.similar(user?.id, id),
    queryFn: () => getSimilarRecommendations(id),
    enabled: Boolean(id) && Boolean(movie) && !archived,
    staleTime: 1000 * 60 * 5,
  });

  // The signed-in customer's own like/dislike/watchlist state. The query key
  // includes the user id so an account switch can never reuse another
  // customer's state.
  const interactionKey = queryKeys.recommendations.interaction(user?.id, id);

  const { data: interaction, isLoading: interactionLoading } = useQuery({
    queryKey: interactionKey,
    queryFn: () => getMovieInteractionState(id),
    enabled: isAuthenticated && Boolean(id) && !archived,
    staleTime: 1000 * 30,
  });

  const interactionMutation = useMutation({
    mutationFn: (payload) => recordMovieInteraction(payload),
    onMutate: async (payload) => {
      await queryClient.cancelQueries({ queryKey: interactionKey });
      const previous = queryClient.getQueryData(interactionKey);
      if (previous) {
        const next = { ...previous };
        if (payload.type === "LIKE") {
          next.liked = Boolean(payload.active);
          if (next.liked) next.disliked = false;
        } else if (payload.type === "DISLIKE") {
          next.disliked = Boolean(payload.active);
          if (next.disliked) next.liked = false;
        } else if (payload.type === "WATCHLIST") {
          next.inWatchlist = Boolean(payload.active);
        }
        queryClient.setQueryData(interactionKey, next);
      }
      return { previous };
    },
    onSuccess: (state) => {
      queryClient.setQueryData(interactionKey, state);

      queryClient.invalidateQueries({
        queryKey: queryKeys.recommendations.home(user?.id),
      });
      queryClient.invalidateQueries({
        queryKey: queryKeys.recommendations.forYou(user?.id),
      });
      queryClient.invalidateQueries({
        queryKey: queryKeys.recommendations.watchlist(user?.id),
      });
    },
    onError: (error, _payload, context) => {
      if (context?.previous) {
        queryClient.setQueryData(interactionKey, context.previous);
      }
      toast.error(error?.message || "Unable to update this movie.");
    },
  });

  const viewTracked = React.useRef(null);

  React.useEffect(() => {
    // Track each (customer, movie) pair once. The key also changes when the
    // route id or the signed-in account changes, so both a detail-page
    // navigation and an account switch are recorded correctly.
    const trackingKey = user?.id ? `${user.id}:${id}` : null;

    if (
      !isAuthenticated ||
      !trackingKey ||
      !movie ||
      archived ||
      viewTracked.current === trackingKey
    ) {
      return;
    }

    viewTracked.current = trackingKey;

    // View tracking is best-effort. A failed request must never block the
    // detail page or the booking flow.
    recordMovieInteraction({
      movieId: Number(id),
      type: "VIEW",
      active: true,
    })
      .then(() => {
        queryClient.invalidateQueries({
          queryKey: queryKeys.recommendations.home(user?.id),
        });
        queryClient.invalidateQueries({
          queryKey: queryKeys.recommendations.forYou(user?.id),
        });
      })
      .catch(() => {});
  }, [archived, id, isAuthenticated, movie, queryClient, user?.id]);

  const toggleInteraction = (type) => {
    const current = interaction ?? queryClient.getQueryData(interactionKey);
    if (!current) return;

    const active =
      type === "LIKE"
        ? current?.liked
        : type === "DISLIKE"
          ? current?.disliked
          : current?.inWatchlist;

    interactionMutation.mutate({
      movieId: Number(id),
      type,
      active: !active,
    });
  };

  // Cities that currently have bookable shows for this movie.
  React.useEffect(() => {
    let active = true;

    // The lifecycle state decides whether a discovery request is made at
    // all, so the movie has to be loaded first.
    if (!movieLoaded) {
      return undefined;
    }

    // A retired movie never has bookable shows, so no discovery request is
    // made for it at all.
    if (archived) {
      setCities([]);
      setSelectedCityId(null);
      setCitiesError("");
      setCitiesLoading(false);
      return undefined;
    }

    setCitiesLoading(true);
    setCitiesError("");

    getMovieCities(id)
      .then((data) => {
        if (!active) return;

        const list = Array.isArray(data) ? data : [];
        setCities(list);

        const preferred =
          selectedLocation &&
          list.find(
            (city) => String(city.id) === String(selectedLocation.id)
          );

        setSelectedCityId(preferred ? preferred.id : list[0]?.id ?? null);
      })
      .catch((error) => {
        if (!active) return;

        setCities([]);
        setSelectedCityId(null);
        setCitiesError(error.message || "Unable to load cities.");
      })
      .finally(() => {
        if (active) setCitiesLoading(false);
      });

    return () => {
      active = false;
    };
  }, [id, selectedLocation, refetchMovie, archived, movieLoaded]);

  // Theatres for the selected city.
  React.useEffect(() => {
    let active = true;

    if (archived || !selectedCityId) {
      setTheatres([]);
      setSelectedTheatreId(null);
      setTheatresError("");
      setTheatresLoading(false);
      return undefined;
    }

    setTheatresLoading(true);
    setTheatresError("");

    getMovieTheatres(id, selectedCityId)
      .then((data) => {
        if (!active) return;

        const list = Array.isArray(data) ? data : [];
        setTheatres(list);

        setSelectedTheatreId((previous) =>
          list.some((theatre) => String(theatre.id) === String(previous))
            ? previous
            : list[0]?.id ?? null
        );
      })
      .catch((error) => {
        if (!active) return;

        setTheatres([]);
        setSelectedTheatreId(null);
        setTheatresError(error.message || "Unable to load theatres.");
      })
      .finally(() => {
        if (active) setTheatresLoading(false);
      });

    return () => {
      active = false;
    };
  }, [id, selectedCityId, refetchMovie, archived]);

  // A theatre change invalidates the previously selected date.
  React.useEffect(() => {
    setSelectedDate(null);
  }, [selectedTheatreId]);

  /*
   * Availability for the rolling seven-day window comes from real showtime
   * data. The backend already excludes expired, cancelled and unapproved
   * shows, and returns only days inside the booking window, so a day is
   * offered only when its query returns at least one showtime. One query per
   * day also feeds the showtime list, so the availability count and the
   * displayed cards can never disagree.
   */
  const showtimeQueries = useQueries({
    queries: sevenDayDates.map((day) => ({
      queryKey: ["movie-showtimes", id, selectedTheatreId, day.dateStr],
      queryFn: () => getMovieShowTimes(id, selectedTheatreId, day.dateStr),
      enabled: !archived && Boolean(selectedTheatreId) && !day.isPast,
      staleTime: 30_000,
    })),
  });

  const dateAvailability = sevenDayDates.map((day, index) => {
    const query = showtimeQueries[index];
    const list = Array.isArray(query?.data) ? query.data : [];
    const bookable = list.filter((show) => Number(show.availableSeats || 0) > 0);

    return {
      ...day,
      isLoading: Boolean(query?.isLoading),
      isError: Boolean(query?.isError),
      showtimes: list,
      bookableCount: bookable.length,
    };
  });

  const selectableDates = dateAvailability.filter(
    (day) => !day.isPast && day.showtimes.length > 0
  );
  const preferredDate =
    selectableDates.find((day) => day.bookableCount > 0) || selectableDates[0];
  const availabilityKey = selectableDates.map((day) => day.dateStr).join("|");
  const availabilityLoading =
    Boolean(selectedTheatreId) && dateAvailability.some((day) => day.isLoading);

  // Keep a still-valid date; otherwise fall back to the earliest available one.
  React.useEffect(() => {
    if (archived || !selectedTheatreId || availabilityLoading) return;

    if (selectedDate && availabilityKey.split("|").includes(selectedDate)) {
      return;
    }

    setSelectedDate(preferredDate?.dateStr ?? null);
  }, [
    archived,
    selectedTheatreId,
    availabilityLoading,
    availabilityKey,
    selectedDate,
    preferredDate?.dateStr,
  ]);

  // The selected date's cards come from the same query that decided availability.
  const selectedIndex = sevenDayDates.findIndex(
    (day) => day.dateStr === selectedDate
  );
  const selectedQuery =
    selectedIndex >= 0 ? showtimeQueries[selectedIndex] : null;
  const selectedDay =
    selectedIndex >= 0 ? dateAvailability[selectedIndex] : null;

  React.useEffect(() => {
    setShowtimes(
      selectedDate && Array.isArray(selectedQuery?.data)
        ? selectedQuery.data
        : []
    );
    setShowtimesLoading(Boolean(selectedDate && selectedQuery?.isLoading));
    setShowtimesError(
      selectedDate && selectedQuery?.isError
        ? selectedQuery.error?.message || "Unable to load showtimes."
        : ""
    );
  }, [
    selectedDate,
    selectedQuery?.data,
    selectedQuery?.isLoading,
    selectedQuery?.isError,
    selectedQuery?.error,
  ]);

  React.useEffect(() => {
    if (!selectedDate || !dateStripRef.current) return;
    const el = dateStripRef.current.querySelector('[data-selected-date="true"]');
    if (el && typeof el.scrollIntoView === "function") {
      el.scrollIntoView({ behavior: "smooth", inline: "center", block: "nearest" });
    }
  }, [selectedDate, availabilityKey]);

  React.useEffect(() => {
    if (!selectedShowId || !showtimeStripRef.current) return;
    const el = showtimeStripRef.current.querySelector('[data-selected-show="true"]');
    if (el && typeof el.scrollIntoView === "function") {
      el.scrollIntoView({ behavior: "smooth", inline: "center", block: "nearest" });
    }
  }, [selectedShowId]);

  const retryShowtimes = () => {
    showtimeQueries.forEach((query) => {
      if (query.isError) query.refetch();
    });
  };

  // Refresh re-reads the movie, recomputes the rolling IST window and
  // re-checks availability, reconciling dates that appeared or disappeared.
  const refreshBookingData = () => {
    _setSevenDayDates(computeSevenDayDates());
    showtimeQueries.forEach((query) => {
      if (query.enabled !== false) query.refetch();
    });
    refetchMovie();
  };

  const cast = React.useMemo(() => parseCast(movie), [movie]);
  const trailerKey = getTrailerKey(movie);

  const sections = React.useMemo(() => {
    const list = [{ id: "overview", label: "Overview" }];

    if (!archived) list.push({ id: "showtimes", label: "Showtimes" });
    if (cast.length) list.push({ id: "cast", label: "Cast & Crew" });
    if (!archived) list.push({ id: "reviews", label: "CinePass Vibe" });
    if (!archived) list.push({ id: "similar", label: "Similar Movies" });

    return list;
  }, [archived, cast.length]);

  // Keep the tab strip in sync with the section in view. The page itself is
  // never hidden; this is purely a navigation aid.
  React.useEffect(() => {
    if (
      !movie ||
      typeof IntersectionObserver === "undefined" ||
      sections.length < 2
    ) {
      return undefined;
    }

    const elements = sections
      .map((section) => document.getElementById(section.id))
      .filter(Boolean);

    if (elements.length === 0) return undefined;

    const observer = new IntersectionObserver(
      (entries) => {
        const visible = entries
          .filter((entry) => entry.isIntersecting)
          .sort((a, b) => b.intersectionRatio - a.intersectionRatio);

        if (visible[0]?.target?.id) {
          setActiveSection(visible[0].target.id);
        }
      },
      { rootMargin: "-28% 0px -58% 0px", threshold: [0, 0.15, 0.4] }
    );

    elements.forEach((element) => observer.observe(element));

    return () => observer.disconnect();
  }, [movie, sections]);

  if (movieLoading) {
    return (
      <main className="pt-28">
        <Loading label="Loading movie..." />
      </main>
    );
  }

  if (!movie) {
    return (
      <main className="px-5 pt-40 text-center text-[var(--text-muted)]">
        {movieError || "Movie not found."}

        <div className="mt-5">
          <button
            type="button"
            onClick={retry}
            className="rounded-full border border-[var(--brand)] px-4 py-2 text-sm text-[var(--brand-text)] transition hover:bg-[var(--brand-subtle)]"
          >
            Try again
          </button>
        </div>
      </main>
    );
  }

  const backdrop = movie.backdropUrl || movie.posterUrl;
  const genres = getMovieGenres(movie).slice(0, 4);
  const rating = Number(movie.rating || 0);
  const runtime = movie.duration || movie.runtime;
  const language = formatLanguage(movie.language || movie.original_language);
  const releaseDate = getReleaseDate(movie);
  const originalTitle = movie.originalTitle || movie.original_title;
  const synopsis =
    movie.description ||
    movie.overview ||
    "A synopsis for this movie is not available yet.";

  const infoItems = [];

  if (rating > 0) {
    infoItems.push({
      label: "Rating",
      value: `${rating.toFixed(1)} / 10`,
      icon: Star,
    });
  }

  if (runtime) {
    infoItems.push({
      label: "Runtime",
      value: formatDuration(runtime),
      icon: Clock3,
    });
  }

  if (language) {
    infoItems.push({ label: "Language", value: language, icon: Globe });
  }

  if (releaseDate) {
    infoItems.push({
      label: "Release",
      value: formatDate(releaseDate),
      icon: CalendarDays,
    });
  }

  const inWatchlist = Boolean(interaction?.inWatchlist);
  const synopsisIsLong = String(synopsis).length > 280;

  const jumpToSection = (sectionId) => {
    const element = document.getElementById(sectionId);
    if (!element) return;

    setActiveSection(sectionId);
    element.scrollIntoView({ behavior: "smooth", block: "start" });
  };

  return (
    <main className="min-h-screen bg-[var(--page)] pb-24 md:pb-0">
      {/* =====================================================
          CINEMATIC MOVIE HERO
      ===================================================== */}
      <section className="cine-detail-hero relative overflow-hidden pb-8 pt-[calc(var(--cine-nav-offset)+6px)] sm:pb-10">
        {backdrop && (
          <img
            src={backdrop}
            alt=""
            aria-hidden="true"
            className="cine-detail-hero__backdrop absolute inset-0 h-full w-full object-cover"
          />
        )}

        <div className="cine-detail-hero__veil absolute inset-0" aria-hidden="true" />
        <div className="cine-detail-hero__glow absolute inset-0" aria-hidden="true" />

        <div className="relative mx-auto max-w-[1440px] px-4 sm:px-8 lg:px-12">
          <button
            type="button"
            onClick={() => navigate(-1)}
            className="mb-4 flex items-center gap-2 text-sm text-[var(--text-secondary)] transition hover:text-[var(--text-primary)] sm:mb-6"
          >
            <ArrowLeft size={18} />
            Back
          </button>

          <div className="grid gap-5 md:grid-cols-[210px_minmax(0,1fr)] md:items-end lg:grid-cols-[250px_minmax(0,1fr)] lg:gap-8">
            <div className="flex items-start gap-4 md:block">
              <div className="cine-detail-poster aspect-[2/3] w-[116px] shrink-0 overflow-hidden rounded-2xl border border-[var(--border)] bg-[var(--surface-soft)] sm:w-[150px] md:w-full">
                {movie.posterUrl ? (
                  <img
                    src={movie.posterUrl}
                    alt={movie.title}
                    className="h-full w-full object-cover"
                  />
                ) : (
                  <div className="grid h-full place-items-center text-xs text-[var(--text-muted)]">
                    No poster
                  </div>
                )}
              </div>

              <div className="min-w-0 md:hidden">
                <div className="flex flex-wrap gap-1.5">
                  {genres.slice(0, 2).map((genre) => (
                    <span key={genre} className="cine-detail-badge">
                      {genre}
                    </span>
                  ))}
                </div>

                {rating > 0 && (
                  <span className="cine-detail-rating mt-2 inline-flex">
                    <Star size={12} className="fill-current" />
                    {rating.toFixed(1)}
                  </span>
                )}
              </div>
            </div>

            <div className="min-w-0">
              <div className="flex flex-wrap items-center gap-2">
                {genres.map((genre) => (
                  <span key={genre} className="cine-detail-badge hidden md:inline-flex">
                    {genre}
                  </span>
                ))}

                {rating > 0 && (
                  <span className="cine-detail-rating hidden md:inline-flex">
                    <Star size={13} className="fill-current" />
                    {rating.toFixed(1)}
                  </span>
                )}
              </div>

              <h1 className="mt-2 text-2xl font-bold leading-[1.08] tracking-tight text-[var(--text-primary)] sm:text-3xl md:mt-3 md:text-4xl md:leading-[1.04] lg:text-6xl">
                {movie.title}
              </h1>

              {originalTitle && originalTitle !== movie.title && (
                <p className="mt-1.5 text-xs italic text-[var(--text-muted)] md:text-sm">
                  {originalTitle}
                </p>
              )}

              {movie.tagline && (
                <p className="mt-3 text-sm italic text-[var(--brand-text)] sm:text-base">
                  {movie.tagline}
                </p>
              )}

              {!archived && (
                <div className="mt-5 flex flex-wrap items-center gap-2.5">
                  <button
                    type="button"
                    onClick={() => jumpToSection("showtimes")}
                    className="cine-button-primary inline-flex items-center justify-center gap-2 px-5 py-3 text-sm font-semibold"
                  >
                    <Ticket size={17} />
                    Book Tickets Now
                  </button>

                  {trailerKey && (
                    <button
                      type="button"
                      onClick={() => setPlayingTrailer(true)}
                      className="cine-button-secondary inline-flex items-center justify-center gap-2 px-5 py-3 text-sm font-medium"
                    >
                      <Play size={16} className="fill-current" />
                      Watch Trailer
                    </button>
                  )}

                  {isAuthenticated && (
                    <button
                      type="button"
                      onClick={() => toggleInteraction("WATCHLIST")}
                      disabled={
                        interactionMutation.isPending || interactionLoading
                      }
                      aria-label={
                        inWatchlist
                          ? `Remove ${movie.title} from watchlist`
                          : `Add ${movie.title} to watchlist`
                      }
                      className="cine-button-secondary inline-flex items-center justify-center gap-2 px-5 py-3 text-sm font-medium disabled:cursor-wait disabled:opacity-60"
                    >
                      {inWatchlist ? (
                        <BookmarkCheck size={17} />
                      ) : (
                        <Bookmark size={17} />
                      )}
                      {inWatchlist ? "Remove from Watchlist" : "Add to Watchlist"}
                    </button>
                  )}

                  {!isAuthenticated && (
                    <Link
                      to="/login"
                      className="flex items-center gap-1.5 rounded-full border border-[var(--brand)] bg-[var(--brand-subtle)] px-4 py-2.5 text-xs text-[var(--brand-text)] transition hover:bg-[var(--brand)]/15"
                    >
                      Sign in to like, save and personalise
                      <ArrowRight size={14} />
                    </Link>
                  )}
                </div>
              )}

              {!archived && isAuthenticated && (
                <div className="mt-3 flex flex-wrap items-center gap-2">
                  <ReactionButton
                    active={Boolean(interaction?.liked)}
                    onClick={() => toggleInteraction("LIKE")}
                    disabled={
                      interactionMutation.isPending || interactionLoading
                    }
                    icon={ThumbsUp}
                    label="Like"
                    activeLabel="Liked"
                    ariaLabel={
                      interaction?.liked
                        ? `Remove like from ${movie.title}`
                        : `Like ${movie.title}`
                    }
                  />

                  <ReactionButton
                    active={Boolean(interaction?.disliked)}
                    onClick={() => toggleInteraction("DISLIKE")}
                    disabled={
                      interactionMutation.isPending || interactionLoading
                    }
                    icon={ThumbsDown}
                    label="Dislike"
                    activeLabel="Disliked"
                    ariaLabel={
                      interaction?.disliked
                        ? `Remove dislike from ${movie.title}`
                        : `Dislike ${movie.title}`
                    }
                  />

                  {interaction?.viewCount > 0 && (
                    <span className="text-[11px] text-[var(--text-muted)]">
                      Viewed {interaction.viewCount}{" "}
                      {interaction.viewCount === 1 ? "time" : "times"}
                    </span>
                  )}
                </div>
              )}
            </div>
          </div>

          {infoItems.length > 0 && (
            <div className="cine-detail-info-strip mt-6 grid grid-cols-2 gap-2.5 sm:mt-8 sm:grid-cols-4">
              {infoItems.map(({ label, value, icon: Icon }) => (
                <div key={label} className="cine-detail-info">
                  <Icon size={15} className="shrink-0 text-[var(--brand-text)]" />
                  <div className="min-w-0">
                    <p className="text-[10px] font-medium uppercase tracking-[0.14em] text-[var(--text-muted)]">
                      {label}
                    </p>
                    <p className="mt-0.5 truncate text-sm font-semibold text-[var(--text-primary)]">
                      {value}
                    </p>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </section>

      <MovieSectionNav
        sections={sections}
        activeId={activeSection}
        onSelect={jumpToSection}
      />

      {/* =====================================================
          OVERVIEW
      ===================================================== */}
      <section
        id="overview"
        className="cine-detail-section mx-auto max-w-[1280px] px-4 py-8 sm:px-8 sm:py-10 lg:px-12"
      >
        <div className="grid gap-8 lg:grid-cols-[minmax(0,0.95fr)_minmax(0,1.05fr)] lg:gap-10">
          <div className="min-w-0">
            <p className="cine-section-eyebrow">The story</p>
            <h2 className="mt-1.5 text-2xl font-semibold tracking-tight text-[var(--text-primary)] sm:text-3xl">
              Storyline
            </h2>

            <p className="mt-3 whitespace-pre-wrap text-sm leading-7 text-[var(--text-secondary)]">
              {synopsis}
            </p>

            {synopsisIsLong && (
              <button
                type="button"
                onClick={() => setReadMore((value) => !value)}
                className="mt-2 text-xs font-medium text-[var(--brand-text)] transition hover:text-[var(--brand-hover)]"
              >
                {readMore ? "Read less" : "Read more"}
              </button>
            )}

            <div className="mt-8">
              <MovieGallery movie={movie} />
            </div>
          </div>

          <div className="min-w-0">
            <div className="mb-4 flex flex-wrap items-end justify-between gap-3">
              <div>
                <p className="cine-section-eyebrow">Watch</p>
                <h2 className="mt-1.5 text-2xl font-semibold tracking-tight text-[var(--text-primary)] sm:text-3xl">
                  Trailers &amp; Clips
                </h2>
              </div>

              <Link
                to={`/trailers${movie.id ? `?movie=${movie.id}` : ""}`}
                className="group inline-flex items-center gap-1.5 text-sm font-medium text-[var(--brand-text)] transition hover:text-[var(--brand-hover)]"
              >
                View All Trailers
                <ArrowRight
                  size={15}
                  className="transition-transform group-hover:translate-x-0.5"
                />
              </Link>
            </div>

            {trailerKey ? (
              <div>
                <div className="cine-trailer-feature relative aspect-video w-full overflow-hidden">
                  <button
                    type="button"
                    onClick={() => setPlayingTrailer(true)}
                    aria-label={`Play ${movie.title} trailer`}
                    className="group absolute inset-0 h-full w-full"
                  >
                    <img
                      src={getYouTubeThumbnail(trailerKey)}
                      alt={`${movie.title} trailer thumbnail`}
                      className="absolute inset-0 h-full w-full object-cover opacity-80 transition group-hover:opacity-100"
                      onError={(event) => {
                        const image = event.currentTarget;

                        if (image.dataset.fallback === "poster") {
                          return;
                        }

                        if (image.dataset.fallback !== "hd") {
                          image.dataset.fallback = "hd";
                          image.src = `https://img.youtube.com/vi/${trailerKey}/hqdefault.jpg`;
                          return;
                        }

                        if (movie.backdropUrl) {
                          image.dataset.fallback = "poster";
                          image.src = movie.backdropUrl;
                        }
                      }}
                    />

                    <span className="absolute inset-0 bg-gradient-to-t from-black/65 via-black/10 to-transparent" />

                    <span className="absolute inset-0 grid place-items-center">
                      <span className="cine-trailer-feature__play">
                        <Play size={28} className="ml-1 fill-current" />
                      </span>
                    </span>

                    <span className="absolute inset-x-0 bottom-0 flex items-center justify-between gap-3 p-4 text-left">
                      <span className="min-w-0">
                        <span className="block text-[10px] font-semibold uppercase tracking-[0.22em] text-cyan-200">
                          Trailer
                        </span>
                        <span className="mt-1 block truncate text-sm font-semibold text-white">
                          {movie.title} · Official trailer
                        </span>
                      </span>

                      <span className="shrink-0 rounded-full border border-white/20 bg-black/40 px-3 py-1.5 text-[11px] font-medium text-white backdrop-blur">
                        Play
                      </span>
                    </span>
                  </button>
                </div>

                <p className="mt-3 text-xs text-[var(--text-muted)]">
                  Trailer provided by TMDB.{" "}
                  <a
                    href={getYouTubeWatchUrl(trailerKey)}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="text-[var(--brand-text)] underline transition hover:text-[var(--brand-hover)]"
                  >
                    Open on YouTube
                  </a>
                </p>
              </div>
            ) : (
              <div className="flex flex-col items-center justify-center rounded-2xl border border-dashed border-[var(--border)] bg-[var(--surface)] px-5 py-12 text-center">
                <Play size={22} className="text-[var(--text-muted)]" />
                <p className="mt-3 text-sm font-medium text-[var(--text-primary)]">
                  No trailer is available for this movie yet.
                </p>
                <p className="mt-1 text-xs text-[var(--text-muted)]">
                  Browse the full trailer collection while you wait.
                </p>
                <Link
                  to="/trailers"
                  className="cine-button-secondary mt-4 inline-flex items-center gap-2 px-4 py-2.5 text-xs font-medium"
                >
                  Browse all trailers
                  <ArrowRight size={14} />
                </Link>
              </div>
            )}
          </div>
        </div>
      </section>

      {/* =====================================================
          SHOWTIMES
      ===================================================== */}
      {archived ? (
        <section
          id="showtimes"
          className="cine-detail-section mx-auto max-w-[1050px] px-4 py-6 sm:px-8 sm:py-8"
        >
          <p className="cine-section-eyebrow">Retired</p>
          <h2 className="mt-1.5 mb-4 text-2xl font-semibold text-[var(--text-primary)]">
            No longer bookable
          </h2>
          <ArchivedNotice />
        </section>
      ) : (
        <section
          id="showtimes"
          className="cine-detail-section mx-auto max-w-[1100px] scroll-mt-28 px-4 py-6 pb-28 sm:px-8 sm:py-8 md:pb-8"
        >
          <div className="mb-3 flex flex-wrap items-end justify-between gap-3 sm:mb-4">
            <div>
              <p className="cine-section-eyebrow">Choose your experience</p>
              <h2 className="mt-1.5 text-2xl font-semibold tracking-tight text-[var(--text-primary)] sm:text-3xl">
                Book tickets
              </h2>
            </div>

            <button
              type="button"
              onClick={refreshBookingData}
              className="flex items-center gap-2 rounded-full border border-[var(--border)] bg-[var(--surface)] px-3.5 py-2 text-xs text-[var(--text-secondary)] transition hover:border-[var(--brand)] hover:text-[var(--text-primary)]"
            >
              <RefreshCw size={13} />
              Refresh
            </button>
          </div>

          <div className="space-y-3">
            {/* CITY */}
            <div>
              <StepHeader
                number="1"
                title="Select city"
                hint="Cities with bookable shows for this movie"
              />

              {citiesLoading ? (
                <InlineLoading label="Finding cities..." />
              ) : citiesError ? (
                <ErrorState message={citiesError} onRetry={retry} />
              ) : cities.length === 0 ? (
                <EmptyState>
                  No shows are scheduled for this movie yet. Please check back
                  soon.
                </EmptyState>
              ) : (
                <div className="flex flex-wrap gap-2">
                  {cities.map((city) => (
                    <SelectChip
                      key={city.id}
                      active={String(selectedCityId) === String(city.id)}
                      onClick={() => {
                        setSelectedCityId(city.id);
                        // A new city invalidates the previous theatre and date.
                        setSelectedTheatreId(null);
                        setSelectedDate(null);
                      }}
                    >
                      {city.city}
                    </SelectChip>
                  ))}
                </div>
              )}
            </div>

            {/* THEATRE */}
            {selectedCityId && (
              <div>
                <StepHeader
                  number="2"
                  title="Select theatre"
                  hint="Theatres offering this movie in the selected city"
                />

                {theatresLoading ? (
                  <InlineLoading label="Finding theatres..." />
                ) : theatresError ? (
                  <ErrorState message={theatresError} onRetry={retry} />
                ) : theatres.length === 0 ? (
                  <EmptyState>
                    No theatres in this city have bookable shows right now.
                  </EmptyState>
                ) : (
                  <div className="grid gap-2.5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
                    {theatres.map((theatre) => {
                      const active = String(selectedTheatreId) === String(theatre.id);

                      return (
                        <div
                          key={theatre.id}
                          className={`
                          group min-h-[88px] w-full cursor-pointer rounded-xl border bg-[var(--surface)] px-3.5 py-3 transition-[transform,border-color,box-shadow,background-color] duration-200 ease-out
                          motion-reduce:transition-none motion-reduce:hover:transform-none
                          focus:outline-none focus-visible:ring-2 focus-visible:ring-[var(--brand)] focus-visible:ring-offset-0
                          ${active
                            ? "border-[var(--brand)] bg-[var(--brand-subtle)] shadow-[0_10px_24px_-18px_rgba(8,185,245,0.55)]"
                            : "border-[var(--border)] hover:-translate-y-[2px] hover:border-[#08b9f5] hover:shadow-[0_10px_24px_-18px_rgba(8,185,245,0.45)]"}
                        `}
                          onClick={() => setSelectedTheatreId(theatre.id)}
                          onKeyDown={(e) => {
                            if (e.key === "Enter" || e.key === " ") {
                              e.preventDefault();
                              setSelectedTheatreId(theatre.id);
                            }
                          }}
                          role="button"
                          aria-pressed={active}
                          tabIndex={0}
                        >
                          <p className="truncate text-[14px] font-semibold leading-5 text-[var(--text-primary)]">
                            {theatre.name}
                          </p>

                          <p className="mt-1.5 line-clamp-1 text-[12px] leading-4 text-[var(--text-secondary)]">
                            {theatre.city || "City"}
                          </p>

                          {theatre.totalSeats ? (
                            <p className="mt-1 text-[11px] leading-4 text-[var(--text-muted)]">
                              {theatre.totalSeats} seats
                            </p>
                          ) : null}
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>
            )}

            {/* DATE SEVEN-DAY CALENDAR */}
            {selectedTheatreId && (
              <div className="space-y-3">
                <StepHeader
                  number="3"
                  title="Select date"
                  hint="Dates with at least one bookable showtime"
                />

                {/* Seven-day horizontal selector */}
                {availabilityLoading ? (
                  <InlineLoading label="Checking the next seven days..." />
                ) : selectableDates.length === 0 ? (
                  <EmptyState>
                    No showtimes are available for the next seven days at this
                    theatre. Try another theatre or city.
                  </EmptyState>
                ) : (
                <div
                  ref={dateStripRef}
                  className="flex snap-x snap-mandatory gap-2 overflow-x-auto px-1 py-2 sm:gap-3 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
                  role="region"
                  aria-label="Seven day date selector"
                >
                  {selectableDates.map((d) => (
                    <button
                      type="button"
                      key={d.dateStr}
                      data-selected-date={selectedDate === d.dateStr ? "true" : undefined}
                      aria-pressed={selectedDate === d.dateStr}
                      aria-label={`${d.dayLabel} ${d.dayNumber} ${d.month}${d.isToday ? " (today)" : ""} - ${d.bookableCount} bookable showtime${d.bookableCount !== 1 ? "s" : ""}`}
                      className={`
                        flex h-[98px] w-[84px] min-w-[84px] flex-shrink-0 snap-center flex-col items-center justify-center
                        rounded-xl border px-2 py-2 text-center
                        transition-[transform,border-color,box-shadow,background-color] duration-200 ease-out
                        motion-reduce:transition-none motion-reduce:hover:transform-none
                        focus:outline-none focus-visible:ring-2 focus-visible:ring-[var(--brand)] focus-visible:ring-offset-0
                        ${selectedDate === d.dateStr
                            ? "scale-[1.02] border-[var(--brand)] bg-[var(--brand-subtle)] text-[var(--text-primary)] shadow-[0_10px_24px_-18px_rgba(8,185,245,0.65)]"
                            : d.isToday
                              ? "border-[rgba(8,185,245,0.7)] bg-[var(--surface)] shadow-[0_0_0_1px_rgba(8,185,245,0.22)] hover:-translate-y-[1px] hover:border-[#08b9f5] hover:bg-[var(--brand-subtle)]"
                              : "border-[var(--border)] bg-[var(--surface)] hover:-translate-y-[1px] hover:border-[#08b9f5] hover:bg-[var(--brand-subtle)]"}
                      `}
                      onClick={() => setSelectedDate(d.dateStr)}
                    >
                      <p className="mb-0.5 text-[9px] font-medium uppercase tracking-[0.14em] text-[var(--text-muted)]">
                        {d.dayLabel.slice(0, 3)}
                      </p>

                      <p className="text-[24px] font-bold leading-none text-[var(--text-primary)]">
                        {d.dayNumber}
                      </p>

                      <p className="mt-1 text-[10px] leading-4 text-[var(--text-muted)]">
                        {d.month}
                      </p>
                      {d.isToday ? (
                        <span className="mt-0.5 text-[8px] font-semibold uppercase tracking-[0.12em] text-[var(--brand-text)]">
                          Today
                        </span>
                      ) : <span className="mt-0.5 h-[11px]" aria-hidden="true" />}
                      <span className="mt-0.5 text-[8px] font-medium uppercase tracking-[0.08em] text-[var(--text-muted)]">
                        {d.bookableCount > 0
                          ? `${d.bookableCount} show${d.bookableCount !== 1 ? "s" : ""}`
                          : "Sold out"}
                      </span>
                    </button>
                  ))}
                </div>
                )}

                {/* Availability indicator below the selector */}
                {selectedDate && selectedDay ? (
                  <div className="text-xs text-[var(--text-muted)]">
                    {selectedDay.bookableCount > 0
                      ? `${selectedDay.bookableCount} bookable showtime${selectedDay.bookableCount !== 1 ? "s" : ""} on this date`
                      : "All showtimes on this date are sold out. Pick another date."}
                  </div>
                ) : null}
              </div>
            )}

            {/* SHOWTIME */}
            {selectedDate && (
              <div>
                <StepHeader
                  number="4"
                  title="Select showtime"
                  hint="Expired and cancelled shows are never listed"
                />

                {showtimesLoading ? (
                  <InlineLoading label="Finding showtimes..." />
                ) : showtimesError ? (
                  <ErrorState message={showtimesError} onRetry={retryShowtimes} />
                ) : showtimes.length === 0 ? (
                  <EmptyState>
                    No bookable showtimes are left for this date. Pick another
                    date or theatre.
                  </EmptyState>
                ) : (
                  <div className="space-y-4">
                    {(() => {
                      const groups = [
                        { key: "morning", label: "Morning", from: 0, to: 12 },
                        { key: "afternoon", label: "Afternoon", from: 12, to: 17 },
                        { key: "evening", label: "Evening", from: 17, to: 21 },
                        { key: "night", label: "Night", from: 21, to: 24 },
                      ];

                      const getHour = (timeStr) => {
                        if (!timeStr) return 0;
                        const [h] = String(timeStr).split(":");
                        return Number(h) || 0;
                      };

                      const grouped = groups
                        .map((g) => ({
                          ...g,
                          items: showtimes.filter((s) => {
                            const hour = getHour(s.showTime);
                            return hour >= g.from && hour < g.to;
                          }),
                        }))
                        .filter((g) => g.items.length > 0);

                      const sections = grouped.length > 0
                        ? grouped
                        : [{ key: "all", label: "Showtimes", items: showtimes }];

                      return sections.map((section) => (
                        <div key={section.key}>
                          {sections.length > 1 && (
                            <p className="mb-2 text-[11px] font-semibold uppercase tracking-[0.16em] text-[var(--text-muted)]">
                              {section.label}
                            </p>
                          )}
                          <div ref={showtimeStripRef} className="flex snap-x snap-mandatory gap-3 overflow-x-auto pb-2 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden sm:grid sm:overflow-visible sm:pb-0 sm:grid-cols-2 xl:grid-cols-[repeat(3,minmax(320px,360px))]">
                            {section.items.map((show) => {
                              const soldOut = Number(show.availableSeats || 0) === 0;

                              return (
                                <button
                                  type="button"
                                  key={show.id}
                                  disabled={soldOut}
                                  data-selected-show={String(selectedShowId) === String(show.id) ? "true" : undefined}
                                  aria-pressed={String(selectedShowId) === String(show.id)}
                                  onClick={() => { setSelectedShowId(show.id); navigate(`/show/${show.id}`); }}
                                  className={`
                                    group min-h-[84px] w-[min(72vw,280px)] shrink-0 snap-center rounded-xl border px-3 py-2.5 text-left sm:w-full sm:shrink
                                    transition-[transform,border-color,box-shadow,background-color] duration-200 ease-out
                                    motion-reduce:transition-none motion-reduce:hover:transform-none
                                    focus:outline-none focus-visible:ring-2 focus-visible:ring-[var(--brand)] focus-visible:ring-offset-0
                                    ${soldOut
                                      ? "cursor-not-allowed border-[var(--border)] bg-[var(--surface-soft)] text-[var(--text-muted)] opacity-75"
                                      : String(selectedShowId) === String(show.id)
                                        ? "scale-[1.02] border-[var(--brand)] bg-[var(--brand-subtle)] shadow-[0_12px_28px_-18px_rgba(8,185,245,0.65)]"
                                        : "cursor-pointer border-[var(--border)] bg-[var(--surface)] hover:-translate-y-[1px] hover:border-[#08b9f5] hover:bg-[var(--brand-subtle)] hover:shadow-[0_10px_24px_-18px_rgba(8,185,245,0.45)]"}
                                  `}
                                >
                                  <div className="flex items-start justify-between gap-2.5">
                                    <p
                                      className={`flex items-center gap-2 text-[14px] font-semibold leading-5 ${soldOut ? "text-[var(--text-muted)]" : "text-[var(--brand-text)]"}`}
                                    >
                                      <Clock3 size={14} />
                                      {formatTime(show.showTime)}
                                    </p>

                                    <span
                                      className={`
                                        shrink-0 rounded-full px-2 py-0.5 text-[9px] font-semibold uppercase tracking-wide
                                        ${soldOut
                                          ? "bg-[var(--surface-soft)] text-[var(--text-muted)]"
                                          : "bg-emerald-400/10 text-emerald-300"}
                                      `}
                                    >
                                      {soldOut ? "Sold out" : `${show.availableSeats} left`}
                                    </span>
                                  </div>

                                  <p className="mt-2 flex items-center justify-between gap-2 border-t border-[var(--border)] pt-2 text-[11px] leading-4 text-[var(--text-muted)]">
                                    <span>{money(show.ticketPrice)} / ticket</span>

                                    {!soldOut && (
                                      <span className="flex items-center gap-1 font-medium text-[var(--brand-text)]">
                                        Pick seats
                                        <Play
                                          size={12}
                                          className="transition-transform duration-200 group-hover:translate-x-0.5 motion-reduce:transition-none"
                                        />
                                      </span>
                                    )}
                                  </p>
                                </button>
                              );
                            })}
                          </div>
                        </div>
                      ));
                    })()}
                  </div>
                )}
              </div>
            )}
          </div>
        </section>
      )}

      {/* =====================================================
          CAST & CREW — only rendered when the catalogue supplies cast
      ===================================================== */}
      {cast.length > 0 && (
      <section
        id="cast"
        className="cine-detail-section mx-auto max-w-[1280px] px-4 py-6 sm:px-8 sm:py-8"
      >
        <div className="mb-4">
          <p className="cine-section-eyebrow">Cast &amp; Crew</p>
          <h2 className="mt-1.5 text-2xl font-semibold tracking-tight text-[var(--text-primary)] sm:text-3xl">
            Top billed cast
          </h2>
        </div>

        {(
          <>
            <div className="grid grid-cols-2 gap-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-6 xl:grid-cols-8">
              {(showAllCast ? cast : cast.slice(0, 8)).map((member, index) => {
                const photo = member.profilePath
                  ? `https://image.tmdb.org/t/p/w185${member.profilePath}`
                  : null;

                return (
                  <div
                    key={`${member.name}-${index}`}
                    className="cine-cast-card overflow-hidden rounded-xl border border-[var(--border)] bg-[var(--surface)]"
                  >
                    <div className="flex h-[180px] w-full items-center justify-center overflow-hidden bg-[var(--surface-soft)] sm:h-[200px]">
                      {photo ? (
                        <img
                          src={photo}
                          alt={member.name}
                          loading="lazy"
                          decoding="async"
                          className="h-full w-full object-cover"
                          onError={(event) => {
                            event.currentTarget.style.display = "none";
                          }}
                        />
                      ) : (
                        <div className="grid h-full place-items-center text-[10px] text-[var(--text-muted)]">
                          No photo
                        </div>
                      )}
                    </div>
                    <div className="p-2">
                      <p className="truncate text-xs font-semibold text-[var(--text-primary)]">
                        {member.name}
                      </p>
                      <p className="truncate text-[10px] text-[var(--text-muted)]">
                        {member.character || "—"}
                      </p>
                    </div>
                  </div>
                );
              })}
            </div>

            {cast.length > 8 && (
              <button
                type="button"
                onClick={() => setShowAllCast((value) => !value)}
                className="mt-4 text-xs font-medium text-[var(--brand-text)] transition hover:text-[var(--brand-hover)]"
              >
                {showAllCast ? "Show less" : `Show all (${cast.length})`}
              </button>
            )}
          </>
        )}
      </section>
      )}

      {/* =====================================================
          CINEPASS VIBE
      ===================================================== */}
      {!archived && (
        <section id="reviews" className="cine-detail-section">
          <CinePassVibe movieId={id} />
        </section>
      )}

      {/* =====================================================
          SIMILAR MOVIES
      ===================================================== */}
      {!archived && (
        <div id="similar" className="cine-detail-section">
          <RecommendationCarousel
            id="similar"
            eyebrow="Discover"
            title="You May Also Like"
            subtitle="More movies worth watching, chosen from the active catalogue."
            items={similarMovies}
            isLoading={recsLoading}
            showEmpty
            emptyText="No recommendations available right now."
          />
        </div>
      )}

      {!archived && (
        <div className="fixed inset-x-0 bottom-[calc(4.9rem+env(safe-area-inset-bottom))] z-[85] px-4 md:hidden">
          <div className="mx-auto max-w-[1100px] rounded-2xl border border-[var(--border)] bg-[color-mix(in_srgb,var(--elevated)_94%,transparent)] p-3 shadow-[0_18px_40px_-24px_rgba(0,0,0,0.75)] backdrop-blur-xl">
            <div className="flex items-center gap-3">
              <div className="min-w-0 flex-1">
                <p className="text-[10px] font-semibold uppercase tracking-[0.16em] text-[var(--brand-text)]">Book tickets</p>
                <p className="mt-0.5 truncate text-sm text-[var(--text-primary)]">
                  {selectedDate ? formatDate(selectedDate) : "Select a date"}
                  {selectedDate && !showtimesLoading
                    ? " · " + showtimes.filter((s) => Number(s.availableSeats || 0) > 0).length + " showtime" + (showtimes.filter((s) => Number(s.availableSeats || 0) > 0).length === 1 ? "" : "s") + " available"
                    : ""}
                </p>
              </div>
              <button
                type="button"
                onClick={() => document.getElementById('showtimes')?.scrollIntoView({ behavior: 'smooth', block: 'start' })}
                disabled={!selectedTheatreId || !selectedDate || (!showtimesLoading && showtimes.filter((s) => Number(s.availableSeats || 0) > 0).length === 0)}
                className="inline-flex min-h-11 shrink-0 items-center justify-center rounded-xl bg-[var(--brand)] px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-[var(--brand-strong)] disabled:cursor-not-allowed disabled:opacity-45"
              >
                {showtimesLoading ? "Loading..." : "Choose Showtime"}
              </button>
            </div>
          </div>
        </div>
      )}

      <TrailerModal
        open={playingTrailer}
        onClose={() => setPlayingTrailer(false)}
        trailerKey={trailerKey}
        title={movie.title}
      />
    </main>
  );
}
