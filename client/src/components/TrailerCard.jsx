import React from "react";
import { Link } from "react-router-dom";
import { Play } from "lucide-react";

import { formatLanguage } from "../lib/formatters";
import { getYouTubeThumbnail } from "../lib/movieMedia";

/**
 * A real trailer card. The thumbnail is the YouTube poster for the catalogue's
 * own `trailerKey`; if YouTube does not serve it, the movie's TMDB artwork is
 * used instead so the grid never shows a broken image.
 */
export default function TrailerCard({ movie, onPlay, index = 0 }) {
  const title = movie.title || "Untitled";
  const thumbnail = getYouTubeThumbnail(movie.trailerKey);
  const [imageSrc, setImageSrc] = React.useState(
    thumbnail || movie.backdropUrl || movie.posterUrl || ""
  );

  React.useEffect(() => {
    setImageSrc(thumbnail || movie.backdropUrl || movie.posterUrl || "");
  }, [thumbnail, movie.backdropUrl, movie.posterUrl]);

  const genreText = (movie.genres || []).slice(0, 2).join(" • ");
  const language = formatLanguage(movie.language);
  const year = movie.releaseDate ? String(movie.releaseDate).slice(0, 4) : "";

  const handleImageError = (event) => {
    const image = event.currentTarget;

    if (image.dataset.fallback === "poster") return;

    const fallback = movie.backdropUrl || movie.posterUrl;

    if (fallback && image.src !== fallback) {
      image.dataset.fallback = "poster";
      image.src = fallback;
    }
  };

  return (
    <article
      className="cine-trailer-card animate-cine-rise"
      style={{ animationDelay: `${Math.min(index, 8) * 45}ms` }}
    >
      <button
        type="button"
        onClick={() => onPlay?.(movie)}
        aria-label={`Play ${title} trailer`}
        className="cine-trailer-card__media group"
      >
        {imageSrc ? (
          <img
            src={imageSrc}
            alt={`${title} trailer thumbnail`}
            width={480}
            height={270}
            loading="lazy"
            decoding="async"
            onError={handleImageError}
            className="cine-trailer-card__image"
          />
        ) : (
          <span className="cine-trailer-card__fallback" aria-hidden="true">
            {title}
          </span>
        )}

        <span className="cine-trailer-card__shade" aria-hidden="true" />
        <span className="cine-trailer-card__play" aria-hidden="true">
          <Play size={20} className="fill-current" />
        </span>
        <span className="cine-trailer-card__type">Trailer</span>
      </button>

      <div className="cine-trailer-card__body">
        <h3 className="cine-trailer-card__title" title={title}>
          {title}
        </h3>

        <p className="cine-trailer-card__meta">
          {[genreText || language, year].filter(Boolean).join(" · ") ||
            "Cinema"}
        </p>

        <div className="cine-trailer-card__actions">
          <button
            type="button"
            onClick={() => onPlay?.(movie)}
            className="cine-trailer-card__watch"
            aria-label={`Watch ${title} trailer`}
          >
            <Play size={13} className="fill-current" />
            Watch Trailer
          </button>

          <Link to={`/movie/${movie.id}`} className="cine-trailer-card__link">
            Details
          </Link>
        </div>
      </div>
    </article>
  );
}
