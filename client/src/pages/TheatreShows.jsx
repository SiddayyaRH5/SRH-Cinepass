import React from "react";
import { useNavigate, useParams } from "react-router-dom";
import { AlertCircle, ArrowLeft, ChevronRight, Clock3, Film, MapPin, RefreshCw } from "lucide-react";
import { getShowsByTheatreAndDate, getTheatre } from "../lib/api";
import { useLocationContext } from "../lib/LocationContext";
import { formatDate, formatTime, money } from "../lib/formatters";
import { istToday } from "../lib/istCalendar";

function ShowRowsSkeleton({ count = 4 }) {
  return (
    <div className="space-y-4" role="status" aria-label="Loading today's shows">
      {Array.from({ length: count }).map((_, idx) => (
        <div
          key={idx}
          className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-[var(--border)] bg-[var(--surface)] p-5"
        >
          <div className="flex min-w-0 flex-1 items-center gap-4">
            <div className="cine-skeleton h-12 w-12 shrink-0 rounded-xl" />
            <div className="min-w-0 flex-1 space-y-2">
              <div className="cine-skeleton h-5 w-48 max-w-full rounded-md" />
              <div className="cine-skeleton h-3 w-32 rounded-md" />
            </div>
          </div>
          <div className="cine-skeleton h-10 w-28 rounded-xl" />
        </div>
      ))}
    </div>
  );
}

export default function TheatreShows() {
  const { theatreId } = useParams();
  const navigate = useNavigate();
  const { selectedLocation } = useLocationContext();
  const today = istToday();

  const [theatre, setTheatre] = React.useState(null);
  const [shows, setShows] = React.useState([]);
  const [loading, setLoading] = React.useState(true);
  const [error, setError] = React.useState("");
  const [retryCount, setRetryCount] = React.useState(0);

  React.useEffect(() => {
    let active = true;
    setLoading(true);
    setError("");
    Promise.all([getTheatre(theatreId), getShowsByTheatreAndDate(theatreId, today)])
      .then(([t, s]) => {
        if (!active) return;
        setTheatre(t);
        setShows(Array.isArray(s) ? s : []);
      })
      .catch((err) => {
        if (!active) return;
        setError(err?.message || "Unable to load showtimes for this theatre.");
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [theatreId, today, retryCount]);

  return (
    <main className="min-h-screen px-4 pb-20 pt-28 sm:px-8 sm:pt-32 lg:px-12">
      <div className="mx-auto max-w-[1100px]">
        <button
          type="button"
          onClick={() => navigate("/theaters")}
          className="mb-8 inline-flex items-center gap-2 text-sm text-[var(--text-muted)] transition hover:text-[var(--text-primary)]"
        >
          <ArrowLeft size={17} />
          Back to theatres
        </button>

        <div className="mb-10">
          <p className="flex items-center gap-2 text-xs font-semibold uppercase tracking-[.22em] text-cyan-400">
            <MapPin size={14} />
            {theatre?.location?.city || selectedLocation?.city || "Cinema"}
          </p>
          <h1 className="mt-2 text-3xl font-semibold text-[var(--text-primary)] sm:text-4xl">
            {loading && !theatre ? (
              <span className="cine-skeleton inline-block h-9 w-56 rounded-lg align-middle" />
            ) : (
              theatre?.name || "Theatre"
            )}
          </h1>
          <p className="mt-2 text-sm text-[var(--text-muted)]">
            {formatDate(today)} · Today&apos;s shows
          </p>
        </div>

        {loading ? (
          <ShowRowsSkeleton count={4} />
        ) : error ? (
          <div
            role="alert"
            className="flex flex-col items-center gap-4 rounded-2xl border border-red-400/25 bg-red-400/[.07] p-10 text-center text-sm text-red-200"
          >
            <span className="flex items-center gap-2">
              <AlertCircle size={18} className="shrink-0" />
              {error}
            </span>
            <button
              type="button"
              onClick={() => setRetryCount((n) => n + 1)}
              className="inline-flex items-center gap-1.5 rounded-lg border border-red-300/35 px-4 py-2 text-xs font-medium text-red-100 transition hover:bg-red-300/10"
            >
              <RefreshCw size={13} />
              Try again
            </button>
          </div>
        ) : shows.length ? (
          <div className="space-y-4">
            {shows.map((s, i) => (
              <button
                key={s.id}
                type="button"
                onClick={() => navigate(`/show/${s.id}`)}
                className="group flex w-full flex-wrap items-center justify-between gap-4 rounded-2xl border border-[var(--border)] bg-[var(--surface)] p-5 text-left transition hover:-translate-y-0.5 hover:border-cyan-300/35 motion-reduce:transition-none motion-reduce:hover:transform-none animate-cine-rise"
                style={{ animationDelay: `${Math.min(i, 8) * 60}ms` }}
              >
                <div className="flex min-w-0 items-center gap-4">
                  <span className="grid h-12 w-12 shrink-0 place-items-center rounded-xl bg-cyan-300/10 text-cyan-400">
                    <Film size={20} />
                  </span>
                  <div className="min-w-0">
                    <h2 className="truncate font-semibold text-[var(--text-primary)]">
                      {s.movie?.title || "Movie"}
                    </h2>
                    <p className="mt-1 text-xs text-[var(--text-muted)]">
                      {s.movie?.language || "Cinema"} · {money(s.ticketPrice)} / ticket
                    </p>
                  </div>
                </div>
                <div className="flex items-center gap-3">
                  <span className="inline-flex items-center gap-2 rounded-xl border border-cyan-300/20 bg-cyan-300/10 px-4 py-2.5 text-sm font-medium text-cyan-300">
                    <Clock3 size={15} />
                    {formatTime(s.showTime)}
                  </span>
                  <ChevronRight
                    size={18}
                    className="text-[var(--text-muted)] transition group-hover:translate-x-0.5 group-hover:text-cyan-400 motion-reduce:transition-none"
                  />
                </div>
              </button>
            ))}
          </div>
        ) : (
          <div className="rounded-3xl border border-[var(--border)] bg-[var(--surface)] p-12 text-center">
            <Film size={28} className="mx-auto text-[var(--text-muted)]" />
            <p className="mt-3 text-sm font-medium text-[var(--text-primary)]">
              No shows scheduled for today
            </p>
            <p className="mt-1 text-xs text-[var(--text-muted)]">
              Check another theatre nearby or browse movies currently playing.
            </p>
            <button
              type="button"
              onClick={() => navigate("/movies")}
              className="mt-5 inline-flex items-center gap-1.5 rounded-lg border border-cyan-300/30 bg-cyan-300/10 px-4 py-2 text-xs font-medium text-cyan-300 transition hover:bg-cyan-300/15"
            >
              Browse movies
            </button>
          </div>
        )}
      </div>
    </main>
  );
}

