# Phase 13 - Movie Details Redesign & All Movie Trailers

**Status:** implemented and verified locally, **not committed** (waiting for approval).
**Date:** 12 December 2026
**Scope:** `client/` only. No backend, auth, OTP, Razorpay, seat reservation, ticket
verification or payment code was touched.

---

## 1. What was built

### 1.1 Movie Details (`/movie/:id`) - redesigned in place
`client/src/pages/MovieDetails.jsx`

- **Cinematic hero** with the real `backdropUrl` (falls back to the poster), a
  theme-aware veil/glow, the real poster, genre badges, rating, one `h1`, and the
  original title when the backend supplies one.
- **Actions:** `Book Tickets Now` (scrolls to showtimes), `Watch Trailer` (only
  when `trailerKey` exists), watchlist add/remove, like/dislike, sign-in prompt.
- **Compact metadata strip:** rating, runtime, language, release date - each item
  is rendered only when the backend actually returns the value.
- **Sticky in-page tab strip:** Overview, Showtimes, Cast & Crew, Reviews,
  Similar Movies. Tabs are added only when that content exists (a movie with no
  cast has no Cast & Crew tab; an archived movie has no Showtimes/Reviews/Similar
  tabs). The strip supports Left/Right arrow keys and tracks the section in view.
  The page content is never hidden behind the tabs - this is navigation, not
  content switching.
- **Overview:** full storyline with read-more, plus the real-asset gallery.
- **Trailers & Clips:** real trailer thumbnail/player plus `View All Trailers`
  linking to `/trailers?movie=<id>`; a graceful empty state when no trailer exists.
- **Showtimes:** the existing city -> theatre -> date -> showtime flow is
  preserved exactly (same APIs, same navigation to `/show/:id`, sold-out
  handling, error/empty states, archived notice).
- **Cast & Crew:** rendered only when `castJson` parses to real cast.
- **Reviews / Similar Movies:** existing `MovieReviews` and
  `RecommendationCarousel` are preserved.

### 1.2 All Movie Trailers (`/trailers`) - new page
`client/src/pages/Trailers.jsx`

- Hero: eyebrow `WATCH · DISCOVER · EXPERIENCE`, heading `All Movie Trailers`,
  supporting copy, live trailer/collection stats.
- **Functional search** (`Search trailers by movie name...`) matching title,
  original title and genres.
- **Category chips** (All Trailers / Now Playing / Coming Soon) and a **genre
  select**; both combine with the search term.
- **Responsive grid:** 3 columns on desktop, 2 on tablet, 1 on phones.
- **Cards:** real YouTube thumbnail for the catalogue's own `trailerKey`
  (with TMDB artwork fallback), play overlay, title, genre/language/year and a
  Details link. No fake "HD", rating or duration labels.
- **Accessible modal player:** dialog role/label, focus trap, Escape/close
  button/backdrop close, body scroll lock, iframe unmounted on close (stops
  playback), one trailer at a time, no autoplay sound (YouTube embed default).
- **States:** loading skeletons, empty catalogue, no search results, and API
  error with a working retry.
- `?movie=<id>` from the details page surfaces that trailer first.

### 1.3 Shared additions
| File | Purpose |
| --- | --- |
| `client/src/lib/movieMedia.js` | Maps backend movie fields to trailer records; genre parsing/canonicalisation; YouTube thumbnail/embed/watch URLs. Never invents a key, duration or rating. |
| `client/src/components/TrailerModal.jsx` | Single-video accessible modal used by both pages. |
| `client/src/components/TrailerCard.jsx` | Trailer grid card. |
| `client/src/components/MovieGallery.jsx` | Gallery built only from real backdrop/poster assets, with lightbox. |
| `client/src/App.jsx` | Added the `/trailers` route (lazy loaded, before the `*` fallback). |
| `client/src/components/Navbar.jsx` | Added the `Trailers` link; active state works on desktop and in the mobile menu. |
| `client/src/index.css` | 838 lines of Phase 13 styles: theme-aware local tokens for dark/light, electric-blue branding, responsive layouts, reduced-motion overrides. |

**Branding:** cyan `#08b9f5`, royal blue `#2563eb`, navy `#050b18`, white text in
dark mode, navy text in light mode. No purple/pink was copied from the
references - they were used for structure only.

---

## 2. Data honesty / limitations

The backend `Movie` entity only exposes:
`id, tmdbId, title, description, posterUrl, backdropUrl, releaseDate, rating,
duration, language, genre, status, source, trailerKey, castJson`.

Therefore, on purpose:

- No director/writers, certification, gallery stills, trailer type/duration, or
  clip categories are shown - the data does not exist.
- The gallery only contains the backdrop and poster (labelled as such).
- Detail sections with missing data are omitted rather than filled with placeholders
  (except the trailer empty state, which explains the absence).
- Live catalogue currently returns 117 movies, **28** with a real trailer key;
  the trailers page lists exactly those 28. Many entries have `castJson: null`,
  handled gracefully.

---

## 3. Accessibility & responsiveness

- One `h1` per page, semantic section headings, labelled nav/tabs.
- Tabs: `aria-current`, arrow-key navigation, visible focus.
- Modal: `role="dialog"`, `aria-modal`, labelled, focus trap, Escape, focus return.
- Trailer play controls have descriptive `aria-label`s; filter chips use
  `aria-pressed`; genre select has a (visually hidden) label.
- Images lazy-load and keep stable aspect ratios; decorative overlays are
  `aria-hidden`.
- `prefers-reduced-motion` disables Phase 13 transitions/animations.
- No autoplay with sound.
- Verified layouts at 1920×1080, 1440×900, 1366×768, 1024×768, 768×1024,
  430×932, 390×844, 375×812, 360×800 in both themes - **no horizontal overflow**
  anywhere (see `artifacts/phase-13/QA.md`).

---

## 4. Automated checks

| Check | Result |
| --- | --- |
| `npm run lint` | **0 errors** (1 pre-existing warning in `Admin/ListShows.jsx` - untouched) |
| `npm test` | **184/184 passing**, 25 files (baseline 172 + 12 new trailer tests) |
| `npm run build` | **passes** (Trailers chunk 11.18 kB gzip 3.71 kB) |
| `MovieDetails.test.jsx` | 18/18 passing |
| `Trailers.test.jsx` (new) | 12/12 passing |

New tests cover: only movies with real trailer keys listed, archived/empty keys
excluded, title search, genre search, combined release-window + search filter,
genre filter, modal open with the correct embed URL, close stops playback,
Escape close, single player at a time, empty catalogue, no-results + clear
filters, API error + retry, and `?movie=` featured trailer.

No test was deleted or weakened.

---

## 5. Browser QA screenshots

All Trailers - 1440×900, dark:

![All Trailers 1440 dark](artifacts/phase-13/all-trailers-1440x900-dark.jpeg)

All Trailers - 390×844, light:

![All Trailers 390 light](artifacts/phase-13/all-trailers-390x844-light.jpeg)

Movie Details - 1440×900, dark:

![Movie Details 1440 dark](artifacts/phase-13/movie-details-1440x900-dark.jpeg)

Additional states reviewed live in the session: All Trailers 1440 light,
All Trailers 390 dark, Movie Details 390 light, the trailer modal (mobile), and
the no-results state (tablet, light).

---

## 6. How to review

1. `cd client && npm run dev`
2. Open `/trailers` and `/movie/65` (full data) and `/movie/24` (no trailer/cast).
3. Toggle the theme and resize the window through the breakpoints.

> Note: `client/.env.local` was created locally for QA (points the dev server at
> the Render API). It is gitignored and does not change any committed config.

---

## 7. Approval

Nothing has been committed, pushed or deployed. Please review the screenshots
and report; on approval I will commit and push the Phase 13 changes.
