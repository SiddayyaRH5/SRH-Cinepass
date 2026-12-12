/**
 * Shared movie / trailer mapping helpers.
 *
 * The catalogue API is the single source of truth for trailer data. Every
 * helper below only reads fields the backend actually returns; nothing here
 * invents a trailer key, video duration, certification or cast credit.
 */

const GENRE_ALIASES = {
  "science fiction": "Sci-Fi",
  "sci fi": "Sci-Fi",
  "sci-fi": "Sci-Fi",
};

export function canonicalGenre(name) {
  const value = String(name || "").trim();
  return GENRE_ALIASES[value.toLowerCase()] || value;
}

export function getMovieId(movie) {
  return movie?.id ?? movie?._id ?? null;
}

export function getReleaseDate(movie) {
  return movie?.releaseDate || movie?.release_date || "";
}

export function getMovieGenres(movie) {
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

export function getMovieLanguage(movie) {
  return movie?.language || movie?.original_language || "";
}

export function isEnglishMovie(movie) {
  const language = String(getMovieLanguage(movie)).trim().toLowerCase();
  return language === "en" || language === "english";
}

export function isReleasedMovie(movie, today) {
  const releaseDate = getReleaseDate(movie);
  if (!releaseDate) return false;
  return releaseDate <= today;
}

export function isUpcomingMovie(movie, today) {
  const releaseDate = getReleaseDate(movie);
  if (!releaseDate) return false;
  return releaseDate > today;
}

export function getTrailerKey(movie) {
  const key = movie?.trailerKey;
  return typeof key === "string" && key.trim() ? key.trim() : "";
}

export function getYouTubeThumbnail(trailerKey) {
  return trailerKey
    ? `https://img.youtube.com/vi/${trailerKey}/hqdefault.jpg`
    : "";
}

export function getYouTubeEmbedUrl(trailerKey, { autoplay = true } = {}) {
  if (!trailerKey) return "";
  const params = ["rel=0"];
  if (autoplay) params.unshift("autoplay=1");
  return `https://www.youtube-nocookie.com/embed/${trailerKey}?${params.join("&")}`;
}

export function getYouTubeWatchUrl(trailerKey) {
  return trailerKey
    ? `https://www.youtube.com/watch?v=${trailerKey}`
    : "";
}

/**
 * Normalise the catalogue into trailer records.
 *
 * Only active movies with a real backend-supplied `trailerKey` survive. The
 * returned objects keep the original fields and add a normalised id, trailer
 * key and genre list so search and filters never re-parse the same data.
 */
export function getTrailerRecords(movies) {
  if (!Array.isArray(movies)) return [];

  return movies
    .filter((movie) => movie && movie.status !== "ARCHIVED")
    .map((movie) => {
      const trailerKey = getTrailerKey(movie);
      if (!trailerKey) return null;

      return {
        ...movie,
        id: getMovieId(movie),
        title: movie.title || "Untitled",
        trailerKey,
        genres: getMovieGenres(movie),
        releaseDate: getReleaseDate(movie),
      };
    })
    .filter(Boolean);
}
