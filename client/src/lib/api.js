
export function resolveApiBase(raw = import.meta.env.VITE_API_BASE_URL) {
  const trimmed = String(raw || "").trim().replace(/\/+$/, "");
  if (!trimmed) return "";

  const lower = trimmed.toLowerCase();
  if (
    lower.includes("your-render-service") ||
    lower.includes("example.com") ||
    lower.includes("placeholder") ||
    lower === "http://localhost:8080" ||
    lower === "http://127.0.0.1:8080"
  ) {
    return "";
  }

  return trimmed;
}

const API_BASE = resolveApiBase();

export const apiUrl = (path) => `${API_BASE}${path}`;

/*
 * A 401 from an authenticated endpoint means the stored token is no longer
 * valid (expired, signed with a rotated secret, or the account changed). Keeping
 * the stale token would make every subsequent request fail with the same
 * "Authentication required" message, so clear it and let AuthContext/AdminRoute
 * redirect to the login page. This never weakens server-side authorisation.
 */
function clearStaleSession() {
  try {
    localStorage.removeItem("cinepassToken");
    localStorage.removeItem("cinepassUser");
  } catch {
    // Storage can be unavailable in private/embedded contexts.
  }
  window.dispatchEvent(new Event("cinepass-auth"));
}

const PUBLIC_API_PATHS = [
  "/api/auth/login",
  "/api/auth/signup",
  "/api/auth/signup/verify",
  "/api/auth/signup/resend",
  "/api/auth/password-reset/request",
  "/api/auth/password-reset/verify",
  "/api/auth/oauth/google",
];

export async function apiFetch(path, options = {}) {
  const token = localStorage.getItem("cinepassToken");

  const headers = new Headers(options.headers || {});
  if (!headers.has("X-Requested-With")) {
    headers.set("X-Requested-With", "XMLHttpRequest");
  }

  if (
    options.body &&
    !(options.body instanceof FormData) &&
    !headers.has("Content-Type")
  ) {
    headers.set("Content-Type", "application/json");
  }

  // Attach JWT only for protected endpoints; public OTP routes must work
  // without an existing login session so that unauthenticated users can
  // initiate password recovery and registration.
  if (token && !PUBLIC_API_PATHS.includes(path)) {
    headers.set("Authorization", `Bearer ${token}`);
  }

  const { timeoutMs = 15000, signal: externalSignal, ...fetchOptions } = options;
  const controller = new AbortController();
  const onExternalAbort = () => controller.abort(externalSignal?.reason);

  if (externalSignal) {
    if (externalSignal.aborted) {
      controller.abort(externalSignal.reason);
    } else {
      externalSignal.addEventListener("abort", onExternalAbort, { once: true });
    }
  }

  const timeoutId =
    timeoutMs > 0 ? setTimeout(() => controller.abort(), timeoutMs) : null;

  let response;
  try {
    response = await fetch(apiUrl(path), {
      ...fetchOptions,
      credentials: fetchOptions.credentials ?? "include",
      headers,
      signal: controller.signal,
    });
  } finally {
    if (timeoutId) clearTimeout(timeoutId);
    if (externalSignal) {
      externalSignal.removeEventListener("abort", onExternalAbort);
    }
  }

  if (response.status === 204) {
    if (!response.ok) {
      throw new Error(`Request failed (${response.status})`);
    }
    return null;
  }

  const contentType = response.headers.get("content-type") || "";

  const data = contentType.includes("application/json")
    ? await response.json().catch(() => null)
    : await response.text().catch(() => "");

  if (!response.ok) {
    /*
     * Do not clear a valid session when a signed-in user simply mistypes
     * credentials on the login form. Every other authenticated endpoint that
     * returns 401 is treated as a stale session.
     */
    if (response.status === 401 && token && path !== "/api/auth/login") {
      clearStaleSession();
    }

    const message =
      typeof data === "string" && data
        ? data
        : data?.message ||
        data?.error ||
        `Request failed (${response.status})`;

    const error = new Error(message);
    error.status = response.status;
    throw error;
  }

  return data;
}

// AUTH (social)
export const loginWithGoogle = (payload) =>
  apiFetch("/api/auth/oauth/google", {
    method: "POST",
    body: JSON.stringify(payload),
  });

// MOVIES
export const getMovies = () => apiFetch("/api/movies");

/**
 * Public featured-movie list for the login and signup brand panel.
 *
 * Served from a backend snapshot that a scheduler refreshes, so this request
 * is cheap and never touches TMDB directly.
 */
export const getAuthShowcase = () => apiFetch("/api/showcase/featured");

export const getMovie = (id) =>
  apiFetch(`/api/movies/${id}`);

// LOCATIONS
export const getLocations = () =>
  apiFetch("/api/locations");

// THEATRES
export const getTheatresByLocation = (id) =>
  apiFetch(`/api/theatres/location/${id}`);

export const getTheatre = (id) =>
  apiFetch(`/api/theatres/${id}`);

export const getAllTheatres = () =>
  apiFetch("/api/theatres");

export const getMyTheatres = () =>
  apiFetch("/api/theatres/my");

export const createTheatre = (payload) =>
  apiFetch("/api/theatres", {
    method: "POST",
    body: JSON.stringify(payload),
  });

export const updateTheatre = (id, payload) =>
  apiFetch(`/api/theatres/${id}`, {
    method: "PUT",
    body: JSON.stringify(payload),
  });

export const deleteTheatre = (id) =>
  apiFetch(`/api/theatres/${id}`, {
    method: "DELETE",
  });

// SHOWS
export const getShows = ({ upcomingOnly = false } = {}) =>
  apiFetch(upcomingOnly ? "/api/shows?upcomingOnly=true" : "/api/shows");

export const getShow = (id) =>
  apiFetch(`/api/shows/${id}`);

export const getShowsByTheatre = (theatreId) =>
  apiFetch(`/api/shows/theatre/${theatreId}`);

// Archived shows are retained for history and inspected separately.
export const getArchivedShows = () =>
  apiFetch("/api/admin/shows/archived");

export const getShowRetentionStatus = () =>
  apiFetch("/api/admin/shows/retention");

// Movie-based discovery: city -> theatre -> date -> showtime.
export const getMovieCities = (movieId) =>
  apiFetch(`/api/shows/discover/movies/${movieId}/cities`);

export const getMovieTheatres = (movieId, locationId) =>
  apiFetch(
    `/api/shows/discover/movies/${movieId}/cities/${locationId}/theatres`
  );

export const getMovieShowDates = (movieId, theatreId) =>
  apiFetch(
    `/api/shows/discover/movies/${movieId}/theatres/${theatreId}/dates`
  );

export const getMovieShowTimes = (movieId, theatreId, date) =>
  apiFetch(
    `/api/shows/discover/movies/${movieId}/theatres/${theatreId}/dates/${date}`
  );

// Live lifecycle + seat availability for a single show. Called immediately
// before creating an order so a stale page cannot book a closed show.
export const getShowAvailability = (showId) =>
  apiFetch(`/api/shows/${showId}/availability`);

export const getShowsByTheatreAndDate = (theatreId, date) =>
  apiFetch(`/api/shows/theatre/${theatreId}/date/${date}`);

export const createShow = (payload) =>
  apiFetch("/api/shows", {
    method: "POST",
    body: JSON.stringify(payload),
  });

export const updateShow = (id, payload) =>
  apiFetch(`/api/shows/${id}`, {
    method: "PUT",
    body: JSON.stringify(payload),
  });

export const deleteShow = (id) =>
  apiFetch(`/api/shows/${id}`, {
    method: "DELETE",
  });

// SEATS
export const getSeats = (showId) =>
  apiFetch(`/api/shows/${showId}/seats`);

// SEAT RECOMMENDATIONS
export const getSeatRecommendations = (showId, params) => {
  const searchParams = new URLSearchParams();
  if (params?.numberOfSeats) searchParams.set("numberOfSeats", params.numberOfSeats);
  if (params?.experienceType) searchParams.set("experienceType", params.experienceType);
  if (params?.maxBudget) searchParams.set("maxBudget", params.maxBudget);
  if (params?.preferredSeatCategory) searchParams.set("preferredSeatCategory", params.preferredSeatCategory);
  if (params?.accessibilityNeeded !== undefined) searchParams.set("accessibilityNeeded", params.accessibilityNeeded);
  if (params?.allowAdjacent !== undefined) searchParams.set("allowAdjacent", params.allowAdjacent);
  if (params?.allowSameRow !== undefined) searchParams.set("allowSameRow", params.allowSameRow);
  if (params?.allowNearby !== undefined) searchParams.set("allowNearby", params.allowNearby);
  if (params?.preferredViewingArea) searchParams.set("preferredViewingArea", params.preferredViewingArea);
  return apiFetch(`/api/seats/${showId}/recommendations?${searchParams.toString()}`);
};

export const getSeatPreferences = () =>
  apiFetch("/api/seats/preferences");

export const updateSeatPreferences = (payload) =>
  apiFetch("/api/seats/preferences", {
    method: "PUT",
    body: JSON.stringify(payload),
  });

// BOOKINGS
export const getMyBookings = () =>
  apiFetch("/api/bookings/me");

export const getOwnerBookings = () =>
  apiFetch("/api/bookings/owner/me");

export const getAllBookings = () =>
  apiFetch("/api/bookings");

export const createBooking = (payload) =>
  apiFetch("/api/bookings", {
    method: "POST",
    body: JSON.stringify(payload),
  });

// THEATRE VERIFICATION
export const submitTheatreVerification = (data) =>
  apiFetch("/api/theatre-verification", {
    method: "POST",
    body: JSON.stringify(data),
  });

export const getMyTheatreVerification = () =>
  apiFetch("/api/theatre-verification/my");

export const getPendingTheatreVerifications = () =>
  apiFetch("/api/theatre-verification/pending");

export const approveTheatreVerification = (id) =>
  apiFetch(`/api/theatre-verification/${id}/approve`, {
    method: "PUT",
  });

export const rejectTheatreVerification = (id, reason) =>
  apiFetch(`/api/theatre-verification/${id}/reject`, {
    method: "PUT",
    body: JSON.stringify({ reason }),
  });

// ADMIN AUTOMATION
export const getAdminMovies = () =>
  apiFetch("/api/admin/movies");

export const getAdminImportedMovies = () =>
  apiFetch("/api/admin/movies/imported");

export const getAdminSyncStatus = () =>
  apiFetch("/api/admin/movies/sync-status");

export const refreshMovieCatalogueFromTmdb = () =>
  apiFetch("/api/admin/movies/refresh", { method: "POST" });

export const excludeMovie = (id, excluded, reason) =>
  apiFetch(`/api/admin/movies/${id}/exclude`, {
    method: "POST",
    body: JSON.stringify({ excluded, reason }),
  });

export const protectMovie = (id, protectedMovie) =>
  apiFetch(`/api/admin/movies/${id}/protect`, {
    method: "POST",
    body: JSON.stringify({ protectedMovie }),
  });

export const extendMovie = (id, activeUntil) =>
  apiFetch(`/api/admin/movies/${id}/extend`, {
    method: "POST",
    body: JSON.stringify({ activeUntil }),
  });

export const reactivateMovie = (id) =>
  apiFetch(`/api/admin/movies/${id}/reactivate`, {
    method: "POST",
  });

export const archiveMovie = (id) =>
  apiFetch(`/api/admin/movies/${id}/archive`, {
    method: "POST",
  });

export const getAutomationRuns = () =>
  apiFetch("/api/admin/automation/runs");

export const getAutomationConfig = () =>
  apiFetch("/api/admin/automation/config");

export const runAutomation = () =>
  apiFetch("/api/admin/automation/run", {
    method: "POST",
  });

export const executeRetentionBackfill = (confirm = true) =>
  apiFetch("/api/admin/retention/backfill/execute", {
    method: "POST",
    body: JSON.stringify({ confirm }),
  });

export const getRetentionBackfillStatus = () =>
  apiFetch("/api/admin/retention/backfill/status");

export const getRetentionBackfillPreview = (limit = 100) =>
  apiFetch(`/api/admin/retention/backfill/preview?limit=${limit}`);

export const getRetentionBackfillRuns = () =>
  apiFetch("/api/admin/retention/backfill/runs");

// RECOMMENDATIONS
export const getRecommendationHome = () =>
  apiFetch("/api/recommendations/home");

export const getForYouRecommendations = (limit = 12) =>
  apiFetch(`/api/recommendations/for-you?limit=${limit}`);

export const getSimilarRecommendations = (movieId, limit = 12) =>
  apiFetch(`/api/recommendations/similar/${movieId}?limit=${limit}`);

export const getTrendingRecommendations = (limit = 12) =>
  apiFetch(`/api/recommendations/trending?limit=${limit}`);

export const getRecommendationOptions = () =>
  apiFetch("/api/recommendations/genres");

export const getRecommendationPreferences = () =>
  apiFetch("/api/recommendations/preferences");

export const updateRecommendationPreferences = (payload) =>
  apiFetch("/api/recommendations/preferences", {
    method: "PUT",
    body: JSON.stringify(payload),
  });

export const recordMovieInteraction = (payload) =>
  apiFetch("/api/recommendations/interactions", {
    method: "POST",
    body: JSON.stringify(payload),
  });

export const getMovieInteractionState = (movieId) =>
  apiFetch(`/api/recommendations/interactions/${movieId}`);

export const getWatchlist = () =>
  apiFetch("/api/recommendations/watchlist");

// REWARDS
export const getRewardSummary = () => apiFetch("/api/rewards/summary");
export const getRewardTransactions = (limit = 20) =>
  apiFetch(`/api/rewards/transactions?limit=${limit}`);
export const getRewardCoupons = () => apiFetch("/api/rewards/coupons");
export const redeemReward = (payload) =>
  apiFetch("/api/rewards/redeem", {
    method: "POST",
    body: JSON.stringify(payload),
  });

export const previewReward = (payload) =>
  apiFetch("/api/rewards/preview", {
    method: "POST",
    body: JSON.stringify(payload),
  });
export const getReferral = () => apiFetch("/api/rewards/referral");
export const applyReferralCode = (payload) =>
  apiFetch("/api/rewards/referral/apply", {
    method: "POST",
    body: JSON.stringify(payload),
  });

// PROFILE (always the signed-in customer - no user id is ever sent)
export const getMyProfile = () => apiFetch("/api/users/me");

export const updateMyProfile = (payload) =>
  apiFetch("/api/users/me", {
    method: "PUT",
    body: JSON.stringify(payload),
  });

export const changeMyPassword = (payload) =>
  apiFetch("/api/users/me/password", {
    method: "POST",
    body: JSON.stringify(payload),
  });

export const deleteMyAccount = (payload) =>
  apiFetch("/api/users/me", {
    method: "DELETE",
    body: JSON.stringify(payload),
  });

// NOTIFICATIONS (always the signed-in customer)
export const getNotifications = ({ page = 0, size = 20, category, unreadOnly } = {}) => {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (category) params.set("category", category);
  if (unreadOnly) params.set("unreadOnly", "true");
  return apiFetch(`/api/notifications?${params.toString()}`);
};

export const getUnreadNotificationCount = () =>
  apiFetch("/api/notifications/unread-count");

export const getNotificationPreferences = () =>
  apiFetch("/api/notifications/preferences");

export const updateNotificationPreferences = (payload) =>
  apiFetch("/api/notifications/preferences", {
    method: "PUT",
    body: JSON.stringify(payload),
  });

export const markNotificationRead = (id) =>
  apiFetch(`/api/notifications/${id}/read`, { method: "PATCH" });

export const markAllNotificationsRead = () =>
  apiFetch("/api/notifications/read-all", { method: "PATCH" });

export const deleteNotification = (id) =>
  apiFetch(`/api/notifications/${id}`, { method: "DELETE" });

export const clearNotifications = () =>
  apiFetch("/api/notifications", { method: "DELETE" });

export { API_BASE };
