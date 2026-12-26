import React from "react";
import { Link } from "react-router-dom";
import { CalendarDays, Clock3, Star } from "lucide-react";
import { formatDate, formatLanguage, formatTime } from "../lib/formatters";

function MovieCard({
  movie,
  index = 0,
  reason = "",
  className = "",
  quickShows = [],
  todayIso = "",
}) {
  const poster = movie.posterUrl || movie.poster_path;
  const [imageError, setImageError] = React.useState(false);
  const rating = Number(
    movie.rating ?? movie.vote_average ?? 0
  );

  const title = movie.title || "Untitled";
  const id = movie.id ?? movie._id;

  const genre =
    movie.genre ||
    movie.genres
      ?.slice(0, 3)
      ?.map((g) => g.name)
      .join(" • ");

  const cardBody = (
    <>
      {/* ====================================================
          POSTER
      ==================================================== */}

      <div
        className="
          relative
          aspect-[2/3]
          w-full
          shrink-0
          overflow-hidden
          bg-[var(--surface-soft)]
        "
      >
        {poster && !imageError ? (
          <img
            src={poster}
            alt={title}
            width={300}
            height={450}
            loading="lazy"
            decoding="async"
            onError={() => setImageError(true)}
            className="
              absolute
              inset-0
              h-full
              w-full
              object-cover
              object-center
              transition
              duration-700
              ease-out
              group-hover:scale-105
              brightness-105
            "
          />
        ) : (
          <div
            className="
              grid
              h-full
              place-items-center
              text-xs
              text-[var(--text-muted)]
            "
          >
            No poster
          </div>
        )}

        {/* POSTER GRADIENT */}
        <div
          className="
            absolute
            inset-0
            bg-gradient-to-t
            from-black/90
            via-black/10
            to-transparent
          "
        />

        {/* ==================================================
            RATING
        ================================================== */}

        <div
          className="
            absolute
            left-2
            top-2
            flex
            items-center
            gap-1
            rounded-full
            border
            border-[var(--border)]
            bg-[var(--elevated)]
            px-2
            py-1
            text-[10px]
            font-semibold
            backdrop-blur-md

            sm:left-3
            sm:top-3
            sm:px-2.5
            sm:text-xs
          "
        >
          <Star
            size={11}
            className="
              fill-yellow-300
              text-yellow-300

              sm:h-3
              sm:w-3
            "
          />

          {rating
            ? rating.toFixed(1)
            : "New"}
        </div>

        {/* ==================================================
            VIEW MOVIE
        ================================================== */}

        <div
          className="
            absolute
            inset-x-2
            bottom-2
            translate-y-2
            opacity-0
            transition
            duration-300

            group-hover:translate-y-0
            group-hover:opacity-100

            sm:inset-x-3
            sm:bottom-3
          "
        >
          <span
            className="
              block
              rounded-lg
              bg-cyan-400
              py-2
              text-center
              text-xs
              font-semibold
              text-slate-950

              sm:rounded-xl
              sm:py-2.5
              sm:text-sm
            "
          >
            View movie
          </span>
        </div>
      </div>

      {/* ====================================================
          MOVIE INFORMATION
      ==================================================== */}

      <div
        className="
          flex
          flex-1
          flex-col
          p-2.5

          sm:p-4
        ">

        {/* TITLE */}

        <h3
          className="
            line-clamp-2
            min-h-[2.5rem]
            text-sm
            font-semibold
            leading-tight
            text-[var(--text-primary)]

            sm:min-h-[3rem]
            sm:text-base
          "
        >
          {title}
        </h3>

        {/* GENRE */}

        <p
          className="
            mt-0.5
            truncate
            text-[10px]
            text-[var(--text-muted)]

            sm:mt-1
            sm:text-xs
          "
        >
          {genre ||
            formatLanguage(movie.language || movie.original_language) ||
            "Cinema"}
        </p>

        {reason && (
          <p
            className="
              mt-1.5
              line-clamp-2
              text-[10px]
              leading-4
              text-[var(--brand)]"
          >
            {reason}
          </p>
        )}

        {/* ==================================================
            DATE + DURATION
        ================================================== */}

        <div
          className="
            mt-auto
            flex
            items-center
            justify-between
            gap-1
            pt-2
            text-[9px]
            text-[var(--text-muted)]

            sm:pt-3
            sm:text-[11px]
          "
        >

          {movie.releaseDate ||
          movie.release_date ? (
            <span
              className="
                flex
                min-w-0
                items-center
                gap-1
              "
            >
              <CalendarDays
                size={10}
                className="shrink-0 sm:h-3 sm:w-3"
              />

              <span className="truncate">
                {formatDate(
                  movie.releaseDate ||
                    movie.release_date
                )}
              </span>
            </span>
          ) : (
            <span />
          )}

          {movie.duration ||
          movie.runtime ? (
            <span
              className="
                flex
                shrink-0
                items-center
                gap-1
              "
            >
              <Clock3
                size={10}
                className="sm:h-3 sm:w-3"
              />

              {movie.duration || movie.runtime}{" "}
              min
            </span>
          ) : null}
        </div>
      </div>
    </>
  );

  const visibleQuickShows = Array.isArray(quickShows)
    ? quickShows.filter((s) => s?.id != null && s?.showTime).slice(0, 3)
    : [];

  if (visibleQuickShows.length === 0) {
    return (
      <Link
        to={`/movie/${id}`}
        className={`group flex h-full min-w-0 flex-col animate-cine-rise ${className}`}
        style={{
          animationDelay: `${index * 60}ms`,
        }}
      >
        <article
          className="
            cine-card
            relative
            flex
            h-full
            flex-col
            overflow-hidden
            rounded-lg
            border
            border-[var(--border)]
            bg-[var(--surface)]
            transition
            duration-500

            hover:-translate-y-1
            hover:border-cyan-300/20
            hover:shadow-[0_12px_30px_rgba(0,0,0,.25)]

            sm:rounded-2xl
            sm:hover:-translate-y-1.5
            sm:hover:border-cyan-300/25
            sm:hover:shadow-[0_16px_40px_rgba(0,0,0,.3)]
          "
        >
          {cardBody}
        </article>
      </Link>
    );
  }

  return (
    <div
      className={`group flex h-full min-w-0 flex-col animate-cine-rise ${className}`}
      style={{
        animationDelay: `${index * 60}ms`,
      }}
    >
      <article
        className="
          cine-card
          relative
          flex
          h-full
          flex-col
          overflow-hidden
          rounded-lg
          border
          border-[var(--border)]
          bg-[var(--surface)]
          transition
          duration-500

          hover:-translate-y-1
          hover:border-cyan-300/20
          hover:shadow-[0_12px_30px_rgba(0,0,0,.25)]

          sm:rounded-2xl
          sm:hover:-translate-y-1.5
          sm:hover:border-cyan-300/25
          sm:hover:shadow-[0_16px_40px_rgba(0,0,0,.3)]
        "
      >
        <Link to={`/movie/${id}`} className="flex flex-1 flex-col">
          {cardBody}
        </Link>

        <div
          className="
            flex
            flex-wrap
            gap-1.5
            border-t
            border-[var(--border)]
            px-2.5
            py-2

            sm:px-3.5
            sm:py-2.5
          "
          aria-label={`Quick showtimes for ${title}`}
        >
          {visibleQuickShows.map((show) => {
            const showDay = show.showDate ? String(show.showDate).slice(0, 10) : "";
            const timeLabel = formatTime(show.showTime);
            const isToday = todayIso && showDay === todayIso;
            const ariaLabel = `Book ${title} at ${timeLabel}${isToday ? " today" : showDay ? ` on ${formatDate(showDay)}` : ""}`;

            return (
              <Link
                key={show.id}
                to={`/show/${show.id}`}
                aria-label={ariaLabel}
                className="
                  rounded-md
                  border
                  border-[var(--border)]
                  bg-[var(--surface-soft)]
                  px-2
                  py-1
                  text-[10px]
                  font-semibold
                  leading-none
                  text-[var(--brand-text)]
                  transition
                  hover:border-[var(--brand)]
                  hover:bg-[var(--brand-subtle)]

                  sm:text-[11px]
                "
              >
                {timeLabel}
              </Link>
            );
          })}
        </div>
      </article>
    </div>
  );
}

export default React.memo(MovieCard);