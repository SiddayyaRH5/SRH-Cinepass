import React from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import {
  Check,
  ChevronDown,
  Loader2,
  SlidersHorizontal,
  X,
} from "lucide-react";
import toast from "react-hot-toast";

import { updateRecommendationPreferences } from "../lib/api";
import { queryKeys } from "../lib/queryKeys";
import { useAuth } from "../context/AuthContext";
import { formatLanguage } from "../lib/formatters";

const MAX_GENRES = 10;
const MAX_LANGUAGES = 5;

/**
 * Explicit taste preferences. The panel is open by default for a customer
 * who has not chosen anything yet, and collapses to a compact summary once a
 * selection has been saved.
 */
export default function RecommendationPreferences({
  preferences,
  defaultOpen = false,
  onSaved,
}) {
  const { user } = useAuth();
  const queryClient = useQueryClient();

  const [open, setOpen] = React.useState(defaultOpen);
  const [genres, setGenres] = React.useState(
    () => preferences?.genres || []
  );
  const [languages, setLanguages] = React.useState(
    () => preferences?.languages || []
  );

  React.useEffect(() => {
    setGenres(preferences?.genres || []);
    setLanguages(preferences?.languages || []);
  }, [preferences]);

  const options = preferences?.options || {};
  const genreOptions = Array.isArray(options.genres) ? options.genres : [];
  const languageOptions = Array.isArray(options.languages)
    ? options.languages
    : [];

  const savePreferences = useMutation({
    mutationFn: (payload) => updateRecommendationPreferences(payload),
    onSuccess: (data) => {
      queryClient.setQueryData(
        queryKeys.recommendations.preferences(user?.id),
        data
      );

      // The home payload embeds the preferences, so every recommendation
      // query is refreshed after a save.
      queryClient.invalidateQueries({ queryKey: ["recommendations"] });

      toast.success("Preferences saved. Your picks will update.");
      setOpen(false);
      onSaved?.();
    },
    onError: (error) => {
      toast.error(error?.message || "Unable to save preferences.");
    },
  });

  const toggleValue = (list, setList, value, maximum) => {
    if (list.includes(value)) {
      setList(list.filter((entry) => entry !== value));
      return;
    }

    if (list.length < maximum) {
      setList([...list, value]);
    }
  };

  const submit = (event) => {
    event.preventDefault();

    savePreferences.mutate({
      genres,
      languages,
    });
  };

  const selectedSummary = [
    ...genres,
    ...languages.map((value) => formatLanguage(value) || value),
  ].join(" · ");

  return (
    <section className="rounded-2xl border border-white/10 bg-gradient-to-br from-cyan-400/[.08] via-white/[.03] to-blue-500/[.06] p-4 sm:p-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="flex items-center gap-1.5 text-[11px] font-semibold uppercase tracking-[.25em] text-cyan-300 sm:text-xs">
            <SlidersHorizontal size={13} className="shrink-0" />
            Tune your picks
          </p>

          <h2 className="mt-1.5 text-xl font-semibold sm:text-2xl">
            Your movie taste
          </h2>

          <p className="mt-1 max-w-2xl text-xs leading-5 text-white/45 sm:text-sm">
            Choose the genres and languages you enjoy. We only use your own
            viewing, likes, watchlist and booking history to explain every
            recommendation.
          </p>

          {!open && selectedSummary && (
            <p className="mt-2 truncate text-xs text-cyan-200/70">
              Selected: {selectedSummary}
            </p>
          )}
        </div>

        <button
          type="button"
          onClick={() => setOpen((value) => !value)}
          aria-expanded={open}
          aria-controls="recommendation-preferences-form"
          className="flex items-center gap-1.5 rounded-full border border-white/15 bg-white/[.05] px-3 py-2 text-xs text-white/70 transition hover:border-cyan-300/30 hover:text-white"
        >
          {open ? "Close" : selectedSummary ? "Edit" : "Choose"}
          <ChevronDown
            size={14}
            className={`transition ${open ? "rotate-180" : ""}`}
          />
        </button>
      </div>

      {open && (
        <form
          id="recommendation-preferences-form"
          onSubmit={submit}
          className="mt-4 space-y-4"
        >
          <fieldset>
            <legend className="flex w-full items-center justify-between gap-3 text-xs font-semibold text-white/70">
              <span>Favourite genres</span>
              <span className="font-normal text-white/35">
                {genres.length}/{MAX_GENRES}
              </span>
            </legend>

            {genreOptions.length === 0 ? (
              <p className="mt-2 text-xs text-white/35">
                No genres are available in the catalogue yet.
              </p>
            ) : (
              <div className="mt-2 flex flex-wrap gap-2">
                {genreOptions.map((option) => {
                  const value = option.name;
                  const selected = genres.includes(value);
                  const atLimit =
                    !selected && genres.length >= MAX_GENRES;

                  return (
                    <button
                      key={value}
                      type="button"
                      aria-pressed={selected}
                      disabled={atLimit}
                      onClick={() =>
                        toggleValue(
                          genres,
                          setGenres,
                          value,
                          MAX_GENRES
                        )
                      }
                      className={`
                        flex items-center gap-1 rounded-full border px-3 py-1.5 text-xs transition
                        ${
                          selected
                            ? "border-cyan-300/50 bg-cyan-300/15 text-cyan-100"
                            : "border-white/10 bg-white/[.03] text-white/60 hover:border-cyan-300/30 hover:text-white"
                        }
                        ${atLimit ? "cursor-not-allowed opacity-40" : ""}
                      `}
                    >
                      {selected && <Check size={12} />}
                      {value}
                      {typeof option.count === "number" && (
                        <span className="text-[10px] text-white/30">
                          {option.count}
                        </span>
                      )}
                    </button>
                  );
                })}
              </div>
            )}
          </fieldset>

          <fieldset>
            <legend className="flex w-full items-center justify-between gap-3 text-xs font-semibold text-white/70">
              <span>Preferred languages</span>
              <span className="font-normal text-white/35">
                {languages.length}/{MAX_LANGUAGES}
              </span>
            </legend>

            {languageOptions.length === 0 ? (
              <p className="mt-2 text-xs text-white/35">
                No languages are available in the catalogue yet.
              </p>
            ) : (
              <div className="mt-2 flex flex-wrap gap-2">
                {languageOptions.map((value) => {
                  const selected = languages.includes(value);
                  const atLimit =
                    !selected &&
                    languages.length >= MAX_LANGUAGES;

                  return (
                    <button
                      key={value}
                      type="button"
                      aria-pressed={selected}
                      disabled={atLimit}
                      onClick={() =>
                        toggleValue(
                          languages,
                          setLanguages,
                          value,
                          MAX_LANGUAGES
                        )
                      }
                      className={`
                        flex items-center gap-1 rounded-full border px-3 py-1.5 text-xs transition
                        ${
                          selected
                            ? "border-cyan-300/50 bg-cyan-300/15 text-cyan-100"
                            : "border-white/10 bg-white/[.03] text-white/60 hover:border-cyan-300/30 hover:text-white"
                        }
                        ${atLimit ? "cursor-not-allowed opacity-40" : ""}
                      `}
                    >
                      {selected && <Check size={12} />}
                      {formatLanguage(value) || value}
                    </button>
                  );
                })}
              </div>
            )}
          </fieldset>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="submit"
              disabled={savePreferences.isPending}
              className="flex items-center gap-2 rounded-full bg-cyan-400 px-4 py-2 text-xs font-semibold text-slate-950 transition hover:bg-cyan-300 disabled:cursor-not-allowed disabled:opacity-60"
            >
              {savePreferences.isPending && (
                <Loader2 size={13} className="animate-spin" />
              )}
              Save preferences
            </button>

            <button
              type="button"
              onClick={() => {
                setGenres([]);
                setLanguages([]);
              }}
              className="flex items-center gap-1.5 rounded-full border border-white/10 px-3 py-2 text-xs text-white/50 transition hover:border-white/20 hover:text-white/80"
            >
              <X size={13} />
              Clear selection
            </button>
          </div>
        </form>
      )}
    </section>
  );
}
