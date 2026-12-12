import React from "react";
import { Link } from "react-router-dom";
import {
  ArrowRight,
  ChevronRight,
  MapPin,
  Play,
  ShieldCheck,
  Ticket,
  Users,
  Zap,
} from "lucide-react";

import { getMovies, getRecommendationHome, getShows } from "../lib/api";
import { useQuery } from "@tanstack/react-query";
import { queryKeys } from "../lib/queryKeys";
import MovieCard from "../components/MovieCard";
import RecommendationCarousel from "../components/RecommendationCarousel";
import RecommendationPreferences from "../components/RecommendationPreferences";
import Loading from "../components/Loading";
import { useLocationContext } from "../lib/LocationContext";
import { useAuth } from "../context/AuthContext";

const RECOMMENDATION_EYEBROWS = {
  "for-you": "Picked for you",
  "because-you-watched": "Continue the story",
  "favourite-genres": "Your taste",
  trending: "Popular now",
  "hidden-gems": "Under the radar",
};

export default function Home() {
  const { selectedLocation } = useLocationContext();
  const { user } = useAuth();

  const { data: moviesData, isLoading: moviesLoading } = useQuery({
    queryKey: queryKeys.movies.all(),
    queryFn: async () => {
      const data = await getMovies();
      return Array.isArray(data) ? data : [];
    },
    staleTime: 1000 * 60 * 5,
  });

  const { data: showsData, isLoading: showsLoading } = useQuery({
    queryKey: queryKeys.shows.all(),
    queryFn: async () => {
      const data = await getShows();
      return Array.isArray(data) ? data : [];
    },
    staleTime: 1000 * 60 * 1,
  });

  const loading = moviesLoading || showsLoading;

  const { data: recommendationData, isLoading: recommendationsLoading } = useQuery({
    queryKey: queryKeys.recommendations.home(user?.id),
    queryFn: getRecommendationHome,
    staleTime: 1000 * 60,
  });

  const trendingSection = (recommendationData?.sections || []).find(
    (s) => s.key === "trending"
  );
  const trendingData = trendingSection?.items || [];

  const recommendationSections = (recommendationData?.sections || [])
    .filter(
      (section) =>
        Array.isArray(section.items) && section.items.length > 0 && section.key !== "trending"
    )
    .sort((a, b) => (a.key || "").localeCompare(b.key || ""));

  const movies = (moviesData || [])
    .filter((m) => {
      const hasPosterField =
        "posterUrl" in m || "poster_path" in m || "poster" in m;
      if (!hasPosterField) return true;
      const p = m.posterUrl || m.poster_path || m.poster;
      return p && String(p).trim() !== "";
    })
    .sort((a, b) => {
      // New Releases: sort by release date descending
      const dateA = a.releaseDate || a.release_date;
      const dateB = b.releaseDate || b.release_date;
      if (!dateA && !dateB) return 0;
      if (!dateA) return 1;
      if (!dateB) return -1;
      return new Date(dateB).getTime() - new Date(dateA).getTime();
    });

  const hero = movies[0] || null;

  // --- Now showing: only movies with bookable shows ---
  const today = new Date().toISOString().slice(0, 10);
  const nowShowing = movies.filter((m) => {
    const released = !m.releaseDate || m.releaseDate <= today;
    if (!released) return false;
    // Both queries are complete (loading is false), apply bookable show filter
    return showsData?.some(
      (s) => s.movie?.id?.toString() === m.id?.toString() && s.status !== "ARCHIVED"
    ) ?? false;
  });

  // --- Coming soon: movies not yet released ---
  const comingSoon = movies.filter((m) => {
    const d = m.releaseDate || m.release_date;
    if (!d) return false;
    return d > today;
  });

  if (loading) {
    return (
      <div className="min-h-screen pt-28">
        <Loading label="Preparing your cinema..." />
      </div>
    );
  }

  const poster = hero?.backdropUrl || hero?.posterUrl;

  return (
    <main className="min-h-screen bg-[var(--page)]">
      {/* =========================================================
          HERO
      ========================================================= */}

      <section
        className="cine-dark-hero relative overflow-hidden pt-[var(--cine-nav-offset)] pb-16"
      >

        {/* Background Image */}

        {poster && (
          <img
            src={poster}
            alt=""
            className="absolute inset-0 h-full w-full scale-105 object-cover opacity-55"
          />
        )}

        {/* Dark Overlay */}

        <div
          className="absolute inset-0 bg-gradient-to-r from-[#05070b] via-[#05070b]/75 to-[#05070b]/20"
        />

        <div
          className="absolute inset-0 bg-gradient-to-t from-[#05070b] via-transparent to-[#05070b]/60"
        />

        <div className="cine-noise absolute inset-0" />

        {/* =====================================================
            HERO CONTENT
        ===================================================== */}

        <div className="relative mx-auto max-w-[1440px] px-5 sm:px-8 lg:px-12">
          <div className="w-full max-w-2xl animate-cine-rise">

            {/* Badge */}

            <div
              className="
                mb-5
                inline-flex
                items-center
                rounded-full
                border
                border-cyan-300/20
                bg-cyan-300/10
                px-3.5
                py-2
                text-xs
                font-medium
                text-cyan-200
                backdrop-blur-md
              "
            >
              Your next story starts here
            </div>

            {/* Brand */}

            <p
              className="
                mb-3
                text-sm
                font-semibold
                uppercase
                tracking-[.3em]
                text-cyan-300
              "
            >
              SRH CinePass
            </p>

            {/* Movie Title */}

            <h1
              className="
                text-4xl
                font-bold
                leading-[.95]
                tracking-tight
                sm:text-5xl
                lg:text-6xl
              "
            >
              {hero?.title || "Cinema, reimagined."}
            </h1>

            {/* Description */}

            <p
              className="
                mt-4
                max-w-xl
                text-base
                leading-6
                text-white/60
                sm:text-lg
              "
            >
              {hero?.description ||
                "Discover movies, choose your theatre, pick your seats and make every night a movie night."}
            </p>

            {/* =================================================
                BUTTONS
            ================================================= */}

            <div
              className="
                mt-5
                flex
                w-full
                flex-row
                items-center
                gap-3
              "
            >

              {/* Book Tickets */}

              <Link
                to={hero ? `/movie/${hero.id}` : "/movies"}
                className="
                  group
                  flex
                  min-w-0
                  flex-1
                  items-center
                  justify-center
                  gap-1.5
                  rounded-full
                  bg-cyan-400
                  px-3
                  py-3
                  text-[12px]
                  font-semibold
                  text-slate-950
                  transition
                  duration-300
                  hover:bg-cyan-300
                  sm:flex-none
                  sm:gap-2
                  sm:px-6
                  sm:py-3.5
                  sm:text-sm
                "
              >

                <Ticket
                  size={16}
                  className="shrink-0 sm:h-[18px] sm:w-[18px]"
                />

                <span className="whitespace-nowrap">Book tickets</span>

                <ArrowRight
                  size={16}
                  className="
                    shrink-0
                    transition
                    duration-300
                    group-hover:translate-x-1
                    sm:h-[17px]
                    sm:w-[17px]
                  "
                />
              </Link>

              {/* Explore Movies */}

              <Link
                to="/movies"
                className="
                  flex
                  min-w-0
                  flex-1
                  items-center
                  justify-center
                  gap-1.5
                  rounded-full
                  border
                  border-white/15
                  bg-white/[.05]
                  px-3
                  py-3
                  text-[12px]
                  text-white/85
                  backdrop-blur-md
                  transition
                  duration-300
                  hover:bg-white/[.1]
                  sm:flex-none
                  sm:gap-2
                  sm:px-6
                  sm:py-3.5
                  sm:text-sm
                "
              >

                <Play size={15} className="shrink-0 sm:h-4 sm:w-4" />

                <span className="whitespace-nowrap">Explore movies</span>
              </Link>
            </div>

            {/* =================================================
                FEATURES
                SMALL GAP BEFORE BLUE LINE
            ================================================= */}

            <div
              className="
                mt-3
                flex
                flex-wrap
                gap-x-4
                gap-y-2
                pb-3
                text-xs
                text-white/45
                sm:pb-5
              "
            >

              <span className="flex items-center gap-2">
                <ShieldCheck size={15} className="text-cyan-300" /> Secure booking
              </span>

              <span className="flex items-center gap-2">
                <Zap size={15} className="text-cyan-300" /> Fast checkout
              </span>

              <span className="flex items-center gap-2">
                <Users size={15} className="text-cyan-300" /> Live seats
              </span>
            </div>
          </div>
        </div>
        </section>

        {/* =========================================================
            TRENDING NOW
        ========================================================= */}

        <section
          className="mx-auto max-w-[1440px] px-5 pt-5 pb-4 sm:px-8 lg:px-12"
        >

          <div
            className="
              mb-2
              flex
              items-end
              justify-between
              gap-3
            "
          >

            <div>

              <p
                className="
                  text-xs
                  font-semibold
                  uppercase
                  tracking-[.25em]
                  text-cyan-300
                "
              >
                Trending now
              </p>

              <h2
                className="
                  mt-1
                  text-2xl
                  font-semibold
                  sm:text-3xl
                "
              >
                Trending
              </h2>

              <p className="mt-1 text-sm text-white/40">
                Popular with SRH CinePass viewers
              </p>
            </div>

            <Link
              to="/movies"
              className="
                hidden
                items-center
                gap-1
                text-sm
                text-cyan-300
                transition
                hover:text-cyan-200
                sm:flex
              "
            >
              See all
              <ChevronRight size={17} />
            </Link>
          </div>

          {/* Trending Carousel */}

          {trendingData.length ? (
            <RecommendationCarousel
              id="home-trending"
              eyebrow="Trending now"
              title="Trending For You"
              subtitle="What SRH CinePass viewers are engaging with right now."
              items={trendingData}
              isLoading={recommendationsLoading}
            />
          ) : (
            <div className="text-white/40 py-4 text-center">
              No trending movies available right now.
            </div>
          )}

        </section>

        {/* =========================================================
            NOW SHOWING
        ========================================================= */}

        <section
          className="mx-auto max-w-[1440px] px-5 pt-8 pb-14 sm:px-8 lg:px-12"
        >

          <div
            className="
              mb-3
              flex
              items-end
              justify-between
              gap-3
            "
          >

            <div>

              <p
                className="
                  text-xs
                  font-semibold
                  uppercase
                  tracking-[.25em]
                  text-cyan-300
                "
              >
                Curated for you
              </p>

              <h2
                className="
                  mt-1
                  text-3xl
                  font-semibold
                  sm:text-4xl
                "
              >
                Now showing
              </h2>

              <p className="mt-1 text-sm text-white/40">
                Big stories. Better seats. One place.
              </p>
            </div>

            <Link
              to="/movies"
              className="
                hidden
                items-center
                gap-1
                text-sm
                text-cyan-300
                transition
                hover:text-cyan-200
                sm:flex
              "
            >
              See all
              <ChevronRight size={17} />
            </Link>
          </div>

          {/* Movie Grid */}

          {nowShowing.length ? (
            <div
              className="
                grid
                grid-cols-2
                gap-4
                sm:grid-cols-3
                lg:grid-cols-5
                sm:gap-3
              "
            >
              {nowShowing.map((movie, index) => (
                <MovieCard
                  key={movie.id ?? movie._id}
                  movie={movie}
                  index={index}
                />
              ))}
            </div>
          ) : (
            <div className="text-white/40 py-8 text-center">
              No movies are available right now.
            </div>
          )}

        </section>

        {/* =========================================================
            COMING SOON
        ========================================================= */}

        <section
          className="mx-auto max-w-[1440px] px-5 pt-8 pb-20 sm:px-8 lg:px-12"
        >

          <div
            className="
              mb-3
              flex
              items-end
              justify-between
              gap-3
            "
          >

            <div>

              <p
                className="
                  text-xs
                  font-semibold
                  uppercase
                  tracking-[.25em]
                  text-cyan-300
                "
              >
                Coming soon
              </p>

              <h2
                className="
                  mt-1
                  text-3xl
                  font-semibold
                  sm:text-4xl
                "
              >
                Coming soon
              </h2>

              <p className="mt-1 text-sm text-white/40">
                Movies releasing soon.
              </p>
            </div>

            <Link
              to="/movies"
              className="
                hidden
                items-center
                gap-1
                text-sm
                text-cyan-300
                transition
                hover:text-cyan-200
                sm:flex
              "
            >
              See all
              <ChevronRight size={17} />
            </Link>
          </div>

          {comingSoon.length ? (
            <div
              className="
                grid
                grid-cols-2
                gap-4
                sm:grid-cols-3
                lg:grid-cols-5
                sm:gap-3
              "
            >
              {comingSoon.map((movie, index) => (
                <MovieCard
                  key={movie.id ?? movie._id}
                  movie={movie}
                  index={index}
                />
              ))}
            </div>
          ) : (
            <div className="text-white/40 py-8 text-center">
              No upcoming movies at this time.
            </div>
          )}

        </section>

        {/* =========================================================
            PERSONALISED RECOMMENDATIONS
        ========================================================= */}

      {recommendationsLoading ? (
        <RecommendationCarousel
          id="home-loading"
          title="Recommended For You"
          subtitle="Learning what you love..."
          isLoading
        />
      ) : recommendationSections.length ? (
        <>
          {recommendationData?.personalized &&
            recommendationData?.preferences && (
            <div
              className="mx-auto max-w-[1440px] px-5 pt-3 sm:px-8 lg:px-12"
            >
              <RecommendationPreferences
                preferences={recommendationData.preferences}
                defaultOpen={!recommendationData.hasPreferences}
              />
            </div>
          )}

          {recommendationSections.map((section) => (
            <RecommendationCarousel
              key={section.key}
              id={section.key}
              eyebrow={
                RECOMMENDATION_EYEBROWS[section.key] || "Picked for you"
              }
              title={section.title}
              subtitle={section.subtitle}
              items={section.items}
            />
          ))}
        </>
      ) : null}

      {/* =========================================================
          THEATRE PROMOTION
      ========================================================= */}

      <section
        className="mx-auto max-w-[1440px] px-5 pb-16 sm:px-8 lg:px-12"
      >

        <div
          className="
            relative
            overflow-hidden
            rounded-3xl
            border
            border-white/10
            bg-gradient-to-br
            from-cyan-400/10
            via-white/[.03]
            to-blue-500/10
            p-5
            sm:p-8
          "
        >

          <div
            className="
              absolute
              -right-10
              -top-10
              h-48
              w-48
              rounded-full
              bg-cyan-300/10
              blur-3xl
            "
          />

          <div
            className="
              relative
              flex
              flex-col
              items-start
              justify-between
              gap-5
              md:flex-row
              md:items-center
            "
          >

            <div>

              <p
                className="
                  text-xs
                  font-semibold
                  uppercase
                  tracking-[.25em]
                  text-cyan-300
                "
              >
                Your city, your screen
              </p>

              <h2
                className="
                  mt-1
                  text-2xl
                  font-semibold
                  sm:text-3xl
                "
              >
                Find the best theatre near you.
              </h2>

              <p
                className="
                  mt-1
                  flex
                  items-center
                  gap-2
                  text-sm
                  text-white/45
                "
              >
                <MapPin size={15} className="text-cyan-300" />

                {selectedLocation?.city || "Choose a location to begin"}
              </p>
            </div>

            <Link
              to="/theaters"
              className="
                rounded-full
                border
                border-white/15
                bg-white/[.06]
                px-5
                py-2.5
                text-sm
                font-medium
                transition
                hover:bg-white/[.12]
              "
            >
              Explore theatres

              <ArrowRight
                className="ml-2 inline"
                size={16}
              />
            </Link>
          </div>
        </div>
      </section>
    </main>
  );
}

/* =========================================================
   EMPTY STATE
======================================================= */function Empty({ text }) {
  return (
    <div
      className="
        rounded-2xl
        border
        border-white/10
        bg-white/[.03]
        p-12
        text-center
        text-white/40
      "
    >
      {text}
    </div>
  );
}