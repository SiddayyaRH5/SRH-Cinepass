import { apiFetch } from "./api";

export const getMovieReviewSummary = (movieId) =>
  apiFetch(`/api/reviews/movies/${encodeURIComponent(movieId)}/summary`);

export const getMovieReviews = (movieId, page = 0, size = 10) =>
  apiFetch(
    `/api/reviews/movies/${encodeURIComponent(movieId)}?page=${page}&size=${size}`
  );

export const getMyMovieReview = (movieId) =>
  apiFetch(`/api/reviews/movies/${encodeURIComponent(movieId)}/mine`);

export const getMyReviews = (page = 0, size = 10) =>
  apiFetch(`/api/reviews/mine?page=${page}&size=${size}`);

export const getReviewEligibility = (movieId) =>
  apiFetch(`/api/reviews/eligibility/movies/${encodeURIComponent(movieId)}`);

export const submitMovieReview = (movieId, payload, reviewId) =>
  apiFetch(
    reviewId
      ? `/api/reviews/${encodeURIComponent(reviewId)}`
      : `/api/reviews/movies/${encodeURIComponent(movieId)}`,
    {
      method: reviewId ? "PUT" : "POST",
      body: JSON.stringify(payload),
    }
  );

export const deleteMovieReview = (reviewId) =>
  apiFetch(`/api/reviews/${encodeURIComponent(reviewId)}`, {
    method: "DELETE",
  });

export const toggleReviewHelpful = (reviewId) =>
  apiFetch(`/api/reviews/${encodeURIComponent(reviewId)}/helpful`, {
    method: "POST",
  });

export const reportMovieReview = (reviewId, payload) =>
  apiFetch(`/api/reviews/${encodeURIComponent(reviewId)}/reports`, {
    method: "POST",
    body: JSON.stringify(payload),
  });

export const getAdminReviews = (status, page = 0, size = 25) =>
  apiFetch(
    `/api/admin/reviews?status=${encodeURIComponent(status)}&page=${page}&size=${size}`
  );

export const moderateMovieReview = (reviewId, payload) =>
  apiFetch(`/api/admin/reviews/${encodeURIComponent(reviewId)}`, {
    method: "PATCH",
    body: JSON.stringify(payload),
  });

export const getAdminReviewReports = (status = "OPEN", page = 0, size = 25) =>
  apiFetch(
    `/api/admin/reviews/reports?status=${encodeURIComponent(status)}&page=${page}&size=${size}`
  );

export const resolveMovieReviewReport = (reportId, status) =>
  apiFetch(`/api/admin/reviews/reports/${encodeURIComponent(reportId)}`, {
    method: "PATCH",
    body: JSON.stringify({ status }),
  });


export const getMovieVibe = (movieId) =>
  apiFetch(`/api/vibes/movies/${encodeURIComponent(movieId)}`);

export const submitMovieVibe = (movieId, payload) =>
  apiFetch(`/api/vibes/movies/${encodeURIComponent(movieId)}`, {
    method: "POST",
    body: JSON.stringify(payload),
  });

export const getMyVibeReviews = () => apiFetch("/api/vibes/movies/mine");
