import React from "react";
import {
  AudioLines,
  CalendarDays,
  Clock3,
  Film,
  Languages,
  MapPin,
  Monitor,
  Star,
} from "lucide-react";

import {
  formatDate,
  formatDuration,
  formatLanguage,
  formatTime,
} from "../../lib/formatters";

function splitGenres(genre) {
  if (!genre) return [];
  return String(genre)
    .split(/[,/|]/)
    .map((item) => item.trim())
    .filter(Boolean)
    .slice(0, 4);
}

export default function MovieShowHeader({ show }) {
  const movie = show?.movie || {};
  const theatre = show?.theatre || {};
  const city = theatre?.location?.city || theatre?.location?.name || "";

  const screenLabel =
    show?.screenNumber ||
    show?.screen ||
    show?.auditorium ||
    theatre?.screenNumber ||
    "";
  const audioFormat =
    show?.audioFormat || show?.soundFormat || show?.format || "";
  const certification =
    movie?.certification ||
    movie?.certificate ||
    movie?.ageRating ||
    movie?.rated ||
    "";
  const language = formatLanguage(movie?.language);
  const duration = movie?.duration ? formatDuration(movie.duration) : "";
  const genres = splitGenres(movie?.genre);
  const posterUrl = movie?.posterUrl || "";
  const backdropUrl = movie?.backdropUrl || "";

  const [posterFailed, setPosterFailed] = React.useState(false);

  React.useEffect(() => {
    setPosterFailed(false);
  }, [posterUrl]);

  return (
    <header className="premium-movie-card">
      {backdropUrl && (
        <span
          className="premium-movie-card__backdrop"
          style={{ backgroundImage: `url("${backdropUrl}")` }}
          aria-hidden="true"
        />
      )}
      <span className="premium-movie-card__sheen" aria-hidden="true" />

      <div className="premium-movie-card__poster" aria-hidden="true">
        {posterUrl && !posterFailed ? (
          <img
            src={posterUrl}
            alt=""
            loading="lazy"
            decoding="async"
            onError={() => setPosterFailed(true)}
          />
        ) : (
          <span className="premium-movie-card__poster-fallback">
            <Film size={30} />
          </span>
        )}
      </div>

      <div className="premium-movie-card__body">
        <p className="premium-eyebrow">
          <span className="premium-live-dot" aria-hidden="true" />
          Select your seats
        </p>

        <h1>{movie.title || "Movie"}</h1>

        <div className="premium-movie-card__chips">
          {certification && (
            <span className="premium-chip premium-chip--cert">
              {certification}
            </span>
          )}
          {genres.map((genre) => (
            <span key={genre} className="premium-chip">
              {genre}
            </span>
          ))}
          {language && (
            <span className="premium-chip premium-chip--quiet">
              <Languages size={12} aria-hidden="true" />
              {language}
            </span>
          )}
          {duration && (
            <span className="premium-chip premium-chip--quiet">{duration}</span>
          )}
          {Number(movie.rating) > 0 && (
            <span className="premium-chip premium-chip--rating">
              <Star size={12} aria-hidden="true" />
              {Number(movie.rating).toFixed(1)}
            </span>
          )}
        </div>

        <dl className="premium-show-facts">
          <div>
            <dt>
              <CalendarDays size={14} aria-hidden="true" /> Date
            </dt>
            <dd>{formatDate(show?.showDate)}</dd>
          </div>
          <div>
            <dt>
              <Clock3 size={14} aria-hidden="true" /> Showtime
            </dt>
            <dd>{formatTime(show?.showTime)}</dd>
          </div>
          <div className="premium-show-facts__venue">
            <dt>
              <MapPin size={14} aria-hidden="true" /> Venue
            </dt>
            <dd>
              {theatre.name || "Theatre"}
              {city && <small>{city}</small>}
            </dd>
          </div>
          {screenLabel && (
            <div>
              <dt>
                <Monitor size={14} aria-hidden="true" /> Screen
              </dt>
              <dd>{screenLabel}</dd>
            </div>
          )}
          {audioFormat && (
            <div>
              <dt>
                <AudioLines size={14} aria-hidden="true" /> Audio
              </dt>
              <dd>{audioFormat}</dd>
            </div>
          )}
        </dl>
      </div>
    </header>
  );
}
