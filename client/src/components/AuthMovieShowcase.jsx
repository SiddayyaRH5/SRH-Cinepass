import React from "react";
import { useQuery } from "@tanstack/react-query";
import { Film, Star } from "lucide-react";

import { useAuth } from "../context/AuthContext";
import { getRecommendationHome } from "../lib/api";
import { queryKeys } from "../lib/queryKeys";

const MAX_FEATURED = 4;
const ROTATE_MS = 6200;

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

/**
 * Cinematic "feature presentation" screen for the auth brand panel.
 *
 * Uses real trending movie artwork from the recommendations endpoint. When a
 * backdrop is available it cross-fades between catalogue backdrops; when it is
 * not, the matching poster is used behind the frame and a fully CSS-rendered
 * cinema screen remains visible. No invented trailer keys, no embedded video
 * and no external media beyond the catalogue's own poster/backdrop URLs.
 */
export default function AuthMovieShowcase() {
  const { user } = useAuth();
  const prefersReducedMotion = usePrefersReducedMotion();
  const [activeIndex, setActiveIndex] = React.useState(0);
  const [failedImages, setFailedImages] = React.useState({});

  const { data: recommendationData, isLoading } = useQuery({
    queryKey: queryKeys.recommendations.home(user?.id),
    queryFn: getRecommendationHome,
    staleTime: 1000 * 60 * 5,
  });

  const trendingSection = (recommendationData?.sections || []).find(
    (section) => section.key === "trending"
  );

  const movies = React.useMemo(
    () =>
      (trendingSection?.items || [])
        .filter((movie) => movie?.posterUrl || movie?.backdropUrl)
        .slice(0, MAX_FEATURED),
    [trendingSection]
  );

  const hasMovies = movies.length > 0;
  const safeIndex = hasMovies ? activeIndex % movies.length : 0;
  const activeMovie = hasMovies ? movies[safeIndex] : null;

  React.useEffect(() => {
    if (activeIndex < movies.length) return;
    setActiveIndex(0);
  }, [activeIndex, movies.length]);

  React.useEffect(() => {
    if (prefersReducedMotion || movies.length < 2) return undefined;

    const timer = window.setInterval(() => {
      setActiveIndex((current) => (current + 1) % movies.length);
    }, ROTATE_MS);

    return () => window.clearInterval(timer);
  }, [movies.length, prefersReducedMotion]);

  const markFailed = React.useCallback((movieId) => {
    setFailedImages((current) =>
      current[movieId] ? current : { ...current, [movieId]: true }
    );
  }, []);

  return (
    <div className="cine-auth-cinema" data-testid="auth-cinema-screen">
      <div className="cine-auth-cinema__topline">
        <span className={`cine-auth-showing ${hasMovies ? "is-live" : ""}`}>
          <span className="cine-auth-showing__dot" aria-hidden="true" />
          {hasMovies ? "Now Showing" : "Feature Presentation"}
        </span>

        <span className="cine-auth-cinema__label">SRH CinePass</span>
      </div>

      <div className="cine-screen">
        <div className="cine-screen__glow" aria-hidden="true" />

        <div className="cine-screen__frame">
          <div className="cine-screen__canvas">
            {hasMovies ? (
              movies.map((movie, index) => {
                const movieId = movie.id ?? movie._id ?? index;
                const poster = movie.posterUrl;
                const backdrop = movie.backdropUrl;
                const isActive = index === safeIndex;
                const imageFailed = failedImages[movieId];

                return (
                  <div
                    key={movieId}
                    className={`cine-screen__slide ${isActive ? "is-active" : ""}`}
                    aria-hidden={isActive ? "false" : "true"}
                    style={
                      poster
                        ? { backgroundImage: `url("${poster}")` }
                        : undefined
                    }
                  >
                    {!imageFailed && (backdrop || poster) && (
                      <img
                        src={backdrop || poster}
                        alt=""
                        aria-hidden="true"
                        loading={index === 0 ? "eager" : "lazy"}
                        fetchPriority={index === 0 ? "high" : "auto"}
                        decoding="async"
                        onError={() => markFailed(movieId)}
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
                <span className="cine-screen__fallback-copy">
                  {isLoading ? "Preparing tonight's feature" : "The big screen is waiting"}
                </span>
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
                    {(activeMovie.genre || activeMovie.language || "Now in cinemas")
                      .split(/[|,]/)[0]
                      .trim()}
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
            const movieId = movie.id ?? movie._id ?? index;
            const poster = movie.posterUrl;

            return (
              <button
                key={movieId}
                type="button"
                className={`cine-auth-reel__thumb ${index === safeIndex ? "is-active" : ""}`}
                aria-pressed={index === safeIndex}
                aria-label={`Show ${movie.title || "featured movie"}`}
                onClick={() => setActiveIndex(index)}
              >
                {poster ? (
                  <img
                    src={poster}
                    alt=""
                    loading="eager"
                    decoding="async"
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
