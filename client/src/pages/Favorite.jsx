import React from "react";
import { Link } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { AlertCircle, Heart, Loader2, RefreshCw, X } from "lucide-react";
import toast from "react-hot-toast";

import {
  getWatchlist,
  recordMovieInteraction,
} from "../lib/api";
import { queryKeys } from "../lib/queryKeys";
import { useAuth } from "../context/AuthContext";
import MovieCard from "../components/MovieCard";
import { MovieGridSkeleton } from "../components/MovieCardSkeleton";

export default function Favorite() {
  const { user } = useAuth();
  const queryClient = useQueryClient();
  const watchlistKey = queryKeys.recommendations.watchlist(user?.id);

  const { data, isLoading, isError, error, refetch } = useQuery({
    queryKey: watchlistKey,
    queryFn: getWatchlist,
    enabled: Boolean(user?.id),
    staleTime: 1000 * 60,
  });

  const movies = Array.isArray(data) ? data : [];

  const removeFromWatchlist = useMutation({
    mutationFn: (payload) => recordMovieInteraction(payload),
    onMutate: async (payload) => {
      await queryClient.cancelQueries({ queryKey: watchlistKey });
      const previous = queryClient.getQueryData(watchlistKey);
      if (Array.isArray(previous)) {
        queryClient.setQueryData(
          watchlistKey,
          previous.filter((item) => (item.id ?? item._id) !== payload.movieId)
        );
      }
      return { previous };
    },
    onSuccess: () => {
      toast.success("Removed from your watchlist");
    },
    onError: (mutationError, _payload, context) => {
      if (context?.previous !== undefined) {
        queryClient.setQueryData(watchlistKey, context.previous);
      }
      toast.error(mutationError?.message || "Unable to update your watchlist.");
    },
    onSettled: () => {
      queryClient.invalidateQueries({ queryKey: ["recommendations"] });
    },
  });

  const remove = (movie) => {
    removeFromWatchlist.mutate({
      movieId: movie.id,
      type: "WATCHLIST",
      active: false,
    });
  };

  return (
    <main
      className="
        min-h-screen
        bg-[#05070b]
        px-4
        pb-16
        pt-28
        sm:px-8
        sm:pt-32
        sm:pb-20
        lg:px-12
      "
    >
      <div className="mx-auto max-w-[1440px]">

        {/* ==================================================
            PAGE HEADER
        ================================================== */}

        <div
          className="
            mb-7
            animate-cine-rise
            sm:mb-10
          "
        >

          <p
            className="
              flex
              items-center
              gap-2
              text-[11px]
              font-semibold
              uppercase
              tracking-[.25em]
              text-cyan-300
              sm:text-xs
            "
          >
            <Heart
              size={14}
              className="shrink-0"
            />

            Your collection
          </p>


          <h1
            className="
              mt-1.5
              text-3xl
              font-semibold
              leading-tight
              sm:mt-2
              sm:text-4xl
            "
          >
            Watchlist
          </h1>


          <p
            className="
              mt-2
              max-w-xl
              text-sm
              leading-6
              text-white/40
            "
          >
            A cinematic shelf for the movies
            you don't want to forget.
            {movies.length > 0 && (
              <span className="ml-1 text-white/30">
                {movies.length} saved.
              </span>
            )}
          </p>

        </div>


        {/* ==================================================
            CONTENT
        ================================================== */}

        {isLoading ? (

          <div className="mt-8" role="status" aria-label="Loading your watchlist">
            <MovieGridSkeleton count={6} />
          </div>

        ) : isError ? (

          <div
            role="alert"
            className="rounded-2xl border border-rose-500/30 bg-rose-500/10 px-6 py-12 text-center sm:rounded-3xl sm:p-14"
          >
            <AlertCircle size={32} className="mx-auto text-rose-400" aria-hidden="true" />
            <h2 className="mt-4 text-lg font-semibold">
              Unable to load your watchlist
            </h2>
            <p className="mx-auto mt-2 max-w-md text-sm text-white/60">
              {error?.message || "Please check your connection and try again."}
            </p>
            <button
              type="button"
              onClick={() => refetch()}
              className="mt-5 inline-flex items-center gap-2 rounded-full border border-white/15 bg-white/10 px-4 py-2 text-xs font-semibold text-white transition hover:border-cyan-300/50 hover:text-cyan-200"
            >
              <RefreshCw size={14} aria-hidden="true" />
              Retry
            </button>
          </div>

        ) : movies.length ? (

          <>
            {/* =================================================
                MOVIE GRID
            ================================================= */}

            <div
              className="
                grid
                grid-cols-2
                gap-x-3
                gap-y-6
                sm:grid-cols-3
                sm:gap-4
                lg:grid-cols-5
                xl:grid-cols-6
              "
            >
              {movies.map((movie, index) => {
                const removing =
                  removeFromWatchlist.isPending &&
                  removeFromWatchlist.variables?.movieId === movie.id;

                return (
                  <div
                    key={movie.id ?? movie._id}
                    className="relative"
                  >
                    <MovieCard
                      movie={movie}
                      index={index}
                      reason={movie.reason}
                    />

                    <button
                      type="button"
                      onClick={() => remove(movie)}
                      disabled={removing}
                      aria-label={`Remove ${movie.title} from watchlist`}
                      className="
                        absolute
                        right-2
                        top-2
                        z-10
                        grid
                        h-7
                        w-7
                        place-items-center
                        rounded-full
                        border
                        border-white/15
                        bg-black/65
                        text-white/70
                        backdrop-blur-md
                        transition
                        hover:border-red-300/40
                        hover:bg-red-400/20
                        hover:text-red-100
                        disabled:cursor-wait
                        disabled:opacity-60
                      "
                    >
                      {removing ? (
                        <Loader2 size={13} className="animate-spin" />
                      ) : (
                        <X size={13} />
                      )}
                    </button>
                  </div>
                );
              })}
            </div>


            {/* =================================================
                FULL WIDTH BLUE SEPARATION LINE
            ================================================= */}

            <div
              className="
                relative
                left-1/2
                mt-12
                h-[3px]
                w-screen
                -translate-x-1/2
                bg-gradient-to-r
                from-cyan-400
                via-cyan-300
                to-blue-500
                shadow-[0_0_10px_rgba(0,207,255,.75)]
                sm:mt-16
              "
            />

          </>

        ) : (

          /* =================================================
             EMPTY STATE
          ================================================= */

          <div
            className="
              rounded-2xl
              border
              border-white/10
              bg-white/[.03]
              px-6
              py-12
              text-center
              sm:rounded-3xl
              sm:p-14
            "
          >

            <Heart
              size={32}
              className="
                mx-auto
                text-cyan-300/50
              "
            />

            <h2
              className="
                mt-4
                text-lg
                font-semibold
              "
            >
              Your watchlist is empty
            </h2>

            <p
              className="
                mx-auto
                mt-2
                max-w-md
                text-sm
                text-white/40
              "
            >
              Add movies you want to see and they will appear here, ready for
              your next movie night.
            </p>

            <Link
              to="/movies"
              className="mt-5 inline-flex rounded-full bg-cyan-400 px-4 py-2 text-xs font-semibold text-slate-950 transition hover:bg-cyan-300"
            >
              Explore movies
            </Link>

          </div>

        )}

      </div>
    </main>
  );
}
