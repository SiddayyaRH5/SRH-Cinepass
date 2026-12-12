import React from "react";
import { useQuery } from "@tanstack/react-query";
import { useAuth } from "../context/AuthContext";
import { getRecommendationHome } from "../lib/api";
import { queryKeys } from "../lib/queryKeys";
import MovieCard from "./MovieCard";

const MAX_SHOWCASE_MOVIES = 3;

/**
 * Reusable trending movie showcase for authentication pages.
 * Fetches real trending data from the recommendations home endpoint
 * and displays a curated selection of movie posters with titles,
 * genres, and ratings. Shared between Login and Signup via
 * AuthBrandPanel to deduplicate React Query requests.
 */
export default function AuthMovieShowcase() {
  const { user } = useAuth();

  const { data: recommendationData, isLoading: recommendationsLoading } = useQuery({
    queryKey: queryKeys.recommendations.home(user?.id),
    queryFn: getRecommendationHome,
    staleTime: 1000 * 60 * 5,
  });

  // Extract trending section data
  const trendingSection = (recommendationData?.sections || []).find(
    (s) => s.key === "trending"
  );
  const trendingMovies = trendingSection?.items || [];

  if (recommendationsLoading) {
    return (
      <div
        className="cAuthSkeleton grid grid-cols-2 gap-3 py-8 sm:grid-cols-3"
      >
        {Array(MAX_SHOWCASE_MOVIES).fill(null).map((_, skeletonIndex) => (
          <div
            key={skeletonIndex}
            className="cAuthSkeletonItem aspect-[2/3] w-full animate-pulse rounded-lg border border-white/10 bg-white/[.03]"
          />
        ))}
      </div>
    );
  }

  if (!trendingMovies.length) {
    return null;
  }

  const moviesToShow = trendingMovies.slice(0, MAX_SHOWCASE_MOVIES);

  return (
    <div
      className="cine-auth-showcase-grid grid grid-cols-2 gap-3 py-4 sm:grid-cols-3"
    >
      {moviesToShow.map((movie) => (
        <MovieCard
          key={movie.id ?? movie._id}
          movie={movie}
          showGenre={true}
          showRating={true}
          showReleaseDate={true}
          className="cAuthShowcaseCard"
        />
      ))}
    </div>
  );
}

/*Skeleton styles are applied via CSS classes cAuthSkeleton and cAuthSkeletonItem
  defined in index.css to match the auth branding aesthetic.*/