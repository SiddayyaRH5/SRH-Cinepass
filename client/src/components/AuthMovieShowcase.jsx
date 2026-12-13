import React from "react";
import { useQuery } from "@tanstack/react-query";
import { ChevronLeft, ChevronRight, Film, Star } from "lucide-react";

import { getAuthShowcase } from "../lib/api";
import { queryKeys } from "../lib/queryKeys";

const MAX_FEATURED = 6;
const ROTATE_MS = 7000;

function usePrefersReducedMotion() {
  const [reduced, setReduced] = React.useState(false);

  React.useEffect(() => {
    if (typeof window === "undefined" || !window.matchMedia) return undefined;

    const media = window.matchMedia("(prefers-reduced-motion: reduce)");
    const update = () => setReduced(media.matches);

    update();
    media.addEventListener?.("change", update);
    return () => media.removeEventListener?.("change", update);
  }, []);

  return reduced;
}

function readableGenres(genres) {
  if (!Array.isArray(genres)) return [];
  return genres.filter((genre) => typeof genre === "string" && genre.trim());
}

function releaseYear(releaseDate) {
  if (typeof releaseDate !== "string") return null;
  const match = releaseDate.match(/^(\d{4})/);
  return match ? match[1] : null;
}

/**
 * Cinematic "feature presentation" screen for the auth brand panel.
 *
 * Artwork comes from the public `/api/showcase/featured` endpoint. The
 * backend decides which movies are featured and refreshes that list on a
 * schedule, so this component only presents: it never ranks movies, never
 * claims a title is trending and never contacts TMDB itself.
 *
 * Presentation rules:
 * - a 16:9 backdrop fills the frame with `object-fit: cover`; when a movie has
 *   no backdrop its poster is used instead,
 * - `object-position` adapts to the artwork's real aspect ratio once the image
 *   has loaded, keeping faces in view,
 * - slides cross-fade, the first backdrop loads eagerly and the next one is
 *   preloaded; every other image is lazy,
 * - auto-rotation pauses on hover, keyboard focus or after any manual choice,
 * - a missing or broken image never leaves a broken <img> behind.
 */
export default function AuthMovieShowcase() {
  const prefersReducedMotion = usePrefersReducedMotion();
  const [activeIndex, setActiveIndex] = React.useState(0);
  const [failedImages, setFailedImages] = React.useState({});
  const [imagePositions, setImagePositions] = React.useState({});
  const [paused, setPaused] = React.useState(false);
  const [interacting, setInteracting] = React.useState(false);

  const { data, isLoading, isError } = useQuery({
    queryKey: queryKeys.showcase.featured(),
    queryFn: getAuthShowcase,
    staleTime: 1000 * 60 * 30,
    retry: 1,
    refetchOnWindowFocus: false,
  });

  const movies = React.useMemo(() => {
    const items = Array.isArray(data?.movies) ? data.movies : [];

    return items
      .filter((movie) => movie && (movie.backdropUrl || movie.posterUrl))
      .slice(0, MAX_FEATURED);
  }, [data]);

  const hasMovies = movies.length > 0;
  const safeIndex = hasMovies ? activeIndex % movies.length : 0;
  const activeMovie = hasMovies ? movies[safeIndex] : null;

  React.useEffect(() => {
    if (activeIndex < movies.length) return;
    setActiveIndex(0);
  }, [activeIndex, movies.length]);

  const rotationBlocked =
    prefersReducedMotion || paused || interacting || movies.length < 2;

  React.useEffect(() => {
    if (rotationBlocked) return undefined;

    const timer = window.setInterval(() => {
      setActiveIndex((current) => (current + 1) % movies.length);
    }, ROTATE_MS);

    return () => window.clearInterval(timer);
  }, [movies.length, rotationBlocked]);

  // Preload the next backdrop so a rotation never shows an empty frame.
  React.useEffect(() => {
    if (movies.length < 2) return;

    const next = movies[(safeIndex + 1) % movies.length];
    const source = next?.backdropUrl || next?.posterUrl;

    if (!source || typeof Image === "undefined") return;

    const preload = new Image();
    preload.src = source;
  }, [movies, safeIndex]);

  const selectMovie = React.useCallback((index) => {
    setActiveIndex(index);
    setPaused(true);
  }, []);

  const step = React.useCallback(
    (direction) => {
      if (!hasMovies) return;

      setActiveIndex((current) => {
        const next = (current + direction + movies.length) % movies.length;
        return next;
      });
      setPaused(true);
    },
    [hasMovies, movies.length]
  );

  const handleKeyDown = React.useCallback(
    (event) => {
      if (event.key === "ArrowLeft") {
        event.preventDefault();
        step(-1);
      } else if (event.key === "ArrowRight") {
        event.preventDefault();
        step(1);
      }
    },
    [step]
  );

  const handleFocus = React.useCallback((event) => {
    if (!event.currentTarget.contains(event.relatedTarget)) {
      setInteracting(true);
    }
  }, []);

  const handleBlur = React.useCallback((event) => {
    if (!event.currentTarget.contains(event.relatedTarget)) {
      setInteracting(false);
    }
  }, []);

  const markImageFailed = React.useCallback((key) => {
    setFailedImages((current) =>
      current[key] ? current : { ...current, [key]: true }
    );
  }, []);

  const handleImageLoad = React.useCallback((key, event) => {
    const { naturalWidth, naturalHeight } = event.currentTarget;

    if (!naturalWidth || !naturalHeight) return;

    const ratio = naturalWidth / naturalHeight;
    // Wide artwork keeps more of its centre; tall artwork is anchored nearer
    // the top, where faces usually are in 2:3 posters.
    const position = ratio >= 1.5 ? "center 45%" : "center 20%";

    setImagePositions((current) =>
      current[key] === position ? current : { ...current, [key]: position }
    );
  }, []);

  const fallbackCopy = isLoading
    ? "Preparing tonight's feature"
    : isError
      ? "The big screen is waiting"
      : "The big screen is waiting";

  return (
    <div
      className="cine-auth-cinema"
      data-testid="auth-cinema-screen"
      onPointerEnter={() => setInteracting(true)}
      onPointerLeave={() => setInteracting(false)}
      onFocus={handleFocus}
      onBlur={handleBlur}
      onKeyDown={handleKeyDown}
      role="region"
      aria-roledescription="carousel"
      aria-label="Featured movie showcase"
    >
      <div className="cine-auth-cinema__topline">
        <span className={`cine-auth-showing ${hasMovies ? "is-live" : ""}`}>
          <span className="cine-auth-showing__dot" aria-hidden="true" />
          {hasMovies ? "Feature Presentation" : "SRH CinePass"}
        </span>

        <span className="cine-auth-cinema__label">SRH CinePass</span>
      </div>

      <div className="cine-screen">
        <div className="cine-screen__glow" aria-hidden="true" />

        <div className="cine-screen__frame">
          <div
            className="cine-screen__canvas"
            data-testid="auth-showcase-frame"
            style={{ aspectRatio: "16 / 9" }}
          >
            {hasMovies ? (
              movies.map((movie, index) => {
                const movieKey = movie.id ?? index;
                const backdropKey = `${movieKey}:backdrop`;
                const posterKey = `${movieKey}:poster`;

                const backdrop =
                  movie.backdropUrl && !failedImages[backdropKey]
                    ? movie.backdropUrl
                    : null;
                const poster =
                  movie.posterUrl && !failedImages[posterKey]
                    ? movie.posterUrl
                    : null;

                const source = backdrop || poster;
                const isActive = index === safeIndex;

                return (
                  <div
                    key={movieKey}
                    className={`cine-screen__slide ${isActive ? "is-active" : ""}`}
                    aria-hidden={isActive ? "false" : "true"}
                  >
                    {source && (
                      <img
                        src={source}
                        alt=""
                        aria-hidden="true"
                        loading={index === 0 ? "eager" : "lazy"}
                        fetchPriority={index === 0 ? "high" : "auto"}
                        decoding="async"
                        style={{
                          objectPosition:
                            imagePositions[source] || "center 35%",
                        }}
                        onLoad={(event) => handleImageLoad(source, event)}
                        onError={() =>
                          markImageFailed(
                            backdrop ? backdropKey : posterKey
                          )
                        }
                      />
                    )}

                    {!source && (
                      <span
                        className="cine-screen__empty-art"
                        aria-hidden="true"
                      />
                    )}

                    <span className="cine-screen__grade" aria-hidden="true" />
                  </div>
                );
              })
            ) : (
              <div className="cine-screen__fallback">
                <span className="cine-screen__fallback-ring" aria-hidden="true" />
                <Film size={30} aria-hidden="true" />
                <span className="cine-screen__fallback-title">SRH CinePass</span>
                <span className="cine-screen__fallback-copy">{fallbackCopy}</span>
              </div>
            )}

            <span className="cine-screen__scanlines" aria-hidden="true" />
            <span className="cine-screen__sheen" aria-hidden="true" />

            <div className="cine-screen__meta">
              <div className="cine-screen__meta-copy">
                <span className="cine-screen__kicker">
                  {hasMovies ? "Featured movie" : "Tonight at CinePass"}
                </span>
                <p className="cine-screen__title">
                  {activeMovie?.title || "Cinema without friction"}
                </p>

                {activeMovie && (
                  <p className="cine-screen__sub">
                    {[
                      readableGenres(activeMovie.genres).slice(0, 2).join(" · "),
                      releaseYear(activeMovie.releaseDate),
                    ]
                      .filter(Boolean)
                      .join(" · ")}
                  </p>
                )}

                {activeMovie?.overview && (
                  <p className="cine-screen__overview">
                    {activeMovie.overview}
                  </p>
                )}
              </div>

              {Number(activeMovie?.rating) > 0 && (
                <span className="cine-screen__rating">
                  <Star size={12} aria-hidden="true" />
                  {Number(activeMovie.rating).toFixed(1)}
                </span>
              )}
            </div>

            {hasMovies && movies.length > 1 && (
              <div className="cine-screen__nav">
                <button
                  type="button"
                  className="cine-screen__nav-btn"
                  aria-label="Previous featured movie"
                  onClick={() => step(-1)}
                >
                  <ChevronLeft size={15} aria-hidden="true" />
                </button>
                <button
                  type="button"
                  className="cine-screen__nav-btn"
                  aria-label="Next featured movie"
                  onClick={() => step(1)}
                >
                  <ChevronRight size={15} aria-hidden="true" />
                </button>
              </div>
            )}

            <span className="cine-screen__beam" aria-hidden="true" />
          </div>

          <span className="cine-screen__perf cine-screen__perf--top" aria-hidden="true" />
          <span className="cine-screen__perf cine-screen__perf--bottom" aria-hidden="true" />
        </div>
      </div>

      {hasMovies && movies.length > 1 && (
        <div
          className="cine-auth-reel"
          role="group"
          aria-label="Featured movies"
        >
          {movies.map((movie, index) => {
            const movieKey = movie.id ?? index;
            const poster =
              movie.posterUrl && !failedImages[`${movieKey}:poster`]
                ? movie.posterUrl
                : null;
            const isActive = index === safeIndex;

            return (
              <button
                key={movieKey}
                type="button"
                className={`cine-auth-reel__thumb ${isActive ? "is-active" : ""}`}
                aria-pressed={isActive}
                aria-label={`Show ${movie.title || "featured movie"}`}
                onClick={() => selectMovie(index)}
              >
                {poster ? (
                  <img
                    src={poster}
                    alt=""
                    loading="lazy"
                    decoding="async"
                    onError={() =>
                      markImageFailed(`${movieKey}:poster`)
                    }
                  />
                ) : (
                  <Film size={14} aria-hidden="true" />
                )}
              </button>
            );
          })}
        </div>
      )}
    </div>
  );
}
