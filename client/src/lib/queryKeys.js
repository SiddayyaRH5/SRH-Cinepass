// Centralized query-key factories for TanStack Query.
// Use these consistently across all components to ensure cache
// reuse and correct invalidation.

export const queryKeys = {
  movies: {
    all: () => ["movies"],
    detail: (id) => ["movies", "detail", id],
    recommendations: (id) => ["movies", "recommendations", id],
  },
  showcase: {
    featured: () => ["showcase", "featured"],
  },
  theatres: {
    all: () => ["theatres"],
    detail: (id) => ["theatres", "detail", id],
    byLocation: (locationId) => ["theatres", "location", locationId],
  },
  shows: {
    all: () => ["shows"],
    upcoming: () => ["shows", "upcoming"],
    byMovie: (movieId) => ["shows", "movie", movieId],
    byTheatre: (theatreId) => ["shows", "theatre", theatreId],
    byDate: (date) => ["shows", "date", date],
    discovery: {
      cities: (movieId) => ["shows", "discover", "cities", movieId],
      theatres: (movieId, locationId) => ["shows", "discover", "theatres", movieId, locationId],
      dates: (movieId, theatreId) => ["shows", "discover", "dates", movieId, theatreId],
      showTimes: (movieId, theatreId, date) => ["shows", "discover", "showtimes", movieId, theatreId, date],
    },
  },
  bookings: {
    all: () => ["bookings"],
    byUser: (userId) => ["bookings", "user", userId],
    detail: (id) => ["bookings", "detail", id],
  },
  locations: {
    all: () => ["locations"],
  },
  admin: {
    movies: () => ["admin", "movies"],
    syncStatus: () => ["admin", "sync-status"],
    automationRuns: () => ["admin", "automation-runs"],
    automationConfig: () => ["admin", "automation-config"],
  },
  recommendations: {
    home: (userId) => ["recommendations", "home", userId ?? "anonymous"],
    forYou: (userId) => ["recommendations", "for-you", userId ?? "anonymous"],
    similar: (userId, movieId) => [
      "recommendations",
      "similar",
      userId ?? "anonymous",
      movieId,
    ],
    trending: () => ["recommendations", "trending"],
    options: () => ["recommendations", "options"],
    preferences: (userId) => ["recommendations", "preferences", userId ?? "anonymous"],
    interaction: (userId, movieId) => [
      "recommendations",
      "interaction",
      userId ?? "anonymous",
      movieId,
    ],
    watchlist: (userId) => ["recommendations", "watchlist", userId ?? "anonymous"],
  },
  rewards: {
    summary: (userId) => ["rewards", "summary", userId ?? "anonymous"],
    transactions: (userId) => ["rewards", "transactions", userId ?? "anonymous"],
    coupons: () => ["rewards", "coupons"],
    referral: (userId) => ["rewards", "referral", userId ?? "anonymous"],
  },
};
