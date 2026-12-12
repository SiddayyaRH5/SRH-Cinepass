# SRH CinePass — Phase 9: Homepage Complete Redesign Report

**Date:** 12 December 2026
**Scope:** `client/src/pages/Home.jsx`, `client/src/index.css`, `client/src/components/Navbar.jsx`, `client/src/pages/MovieDetails.jsx` (single anchor only)
**Status:** ✅ Implemented, verified in a real browser, ready to commit

---

## 1. Executive Summary

The SRH CinePass homepage has been rebuilt around the latest reference composition: a **featured-movie carousel on the left** of the hero and a **promotional booking panel on the right**. The previous Phase 8C layout put the copy on the left and the posters on the right, so the hero order is intentionally reversed to match the newest reference.

The redesign keeps the electric-cyan/royal-blue identity, uses only live TMDB-backed catalogue data, and preserves every existing route, API integration, and booking/discovery flow. No backend, OTP, database, Razorpay, seat-reservation, ticket-verification, or payment code was modified.

Real Chromium screenshots were captured at all nine required breakpoints against the deployed read-only backend (`https://srh-cinepass.onrender.com`), proving the layout renders with the real catalogue rather than fixtures.

---

## 2. Objectives and Acceptance Criteria

| # | Requirement | Result |
|---|-------------|--------|
| 1 | Hero: carousel LEFT (~55%), promo RIGHT (~45%) | ✅ `lg:grid-cols-[1.05fr_0.95fr]`, carousel first on desktop |
| 2 | Exactly 3 complete movie cards: left small, centre large/highlighted, right small | ✅ Three portrait cards, centre has title, genre, tagline, rating, Book Now |
| 3 | Prev/next arrows, 3 indicator dots with active state | ✅ Arrows + dots, active dot stretched and gradient-filled |
| 4 | Smooth transitions, keyboard support, accessible labels | ✅ 450 ms card transitions, ArrowLeft/ArrowRight, ARIA carousel/tablist |
| 5 | Promo: eyebrow, headline, description, two CTAs, four benefits | ✅ Exact requested copy, gradient highlight, real destinations |
| 6 | Navbar preserved, deep navy/electric blue, glassy | ✅ Routes untouched; responsive breakpoint fixed; My Bookings added for signed-in users |
| 7 | Five-item benefits strip | ✅ Instant Booking, Choose Your Seats, Digital Tickets, Secure Payments, Verified Reviews |
| 8 | One "Now Showing" heading + genre pills + View All | ✅ Single heading, seven data-driven pills, working filters |
| 9 | Reuse `MovieCard`, consistent ratios, blue border, hover | ✅ Existing `MovieCard`; 2-col mobile, 3-col small, 5-col desktop |
| 10 | Real data only; graceful loading/empty/<3 movies | ✅ Live API; fallbacks and empty states implemented |
| 11 | No purple/pink/magenta | ✅ Cyan `#08b9f5`, royal blue `#2563eb`, navy `#050b18` only |
| 12 | Do not invent offers, ratings, prices, reviews | ✅ No offers panel; ratings render only when the API returns them |
| 13 | Report + real screenshots | ✅ This document and `artifacts/phase-9/` |

---

## 3. Reference Interpretation and Layout Architecture

**Reference structure adopted**

- Deep-navy cinematic hero with a subtle background still, cyan glow, and grain.
- Left half: three portrait posters in a fan-like arrangement, centre card enlarged and highlighted.
- Right half: eyebrow → two-line headline with highlighted phrase → description → primary and secondary CTAs → four compact benefits.
- Immediately below: five-item benefits strip.
- Then one "Now Showing" section with category pills and a poster grid.

**Brand reinterpretation**

The reference uses purple/pink accents. Those were translated to SRH CinePass's existing electric-cyan → royal-blue gradient so the page stays on-brand while keeping the reference's contrast and hierarchy.

**Hero sizing**

- Desktop: `lg:grid-cols-[minmax(0,1.05fr)_minmax(0,0.95fr)]`, ~52/48 split with the carousel capped at `max-width: 760px`.
- Centre card: 2:3 portrait, roughly 1.6× the visual weight of each side card.
- Side cards: 2:3 portrait, `scale(.9)` with a 9°/‑9° Y-rotation for depth; side titles stay readable.
- Mobile/tablet: the promo panel stacks first, carousel second, so the value proposition and CTAs are immediately visible.

---

## 4. Hero — Featured Movie Carousel (Left)

**Data source**

`getMovies()` and `getShows()` via React Query. The three hero titles are the first three titles that are genuinely bookable (released and holding a non-expired show from today). If fewer than three are bookable, the wider catalogue is used; if there is no catalogue at all, a neutral empty-state panel is rendered.

**Behaviour**

- Prev/next arrow buttons with `aria-label="Previous/Next featured movie"`.
- Three dots with `role="tab"`, `aria-selected`, and descriptive labels (`Go to featured movie 2: …`).
- The carousel container is focusable and handles `ArrowLeft` / `ArrowRight`.
- Clicking a side poster promotes it to the centre.
- Centre card links to `/movie/:id`; its inline **Book Now** button uses the same movie route, which is the existing discovery → showtime → seat flow.
- The centre card body shows the title, up to two genres, a one-line synopsis from the TMDB overview, and the Book Now action; sides show poster, rating, and title.
- Only one rating pill is shown per card, and only when the API returns a positive rating.
- Posters use `object-fit: cover` with fixed 2:3 aspect ratios, so no stretching.
- Empty poster values fall back to a titled placeholder instead of a broken image.

**Accessibility**

`role="group"`, `aria-roledescription="carousel"`, labelled tablist, visible `:focus-visible` outlines, and a `prefers-reduced-motion` block that removes transform transitions.

---

## 5. Hero — Promotional Panel (Right)

| Element | Implementation |
|---------|----------------|
| Eyebrow | `BOOK · WATCH · ENJOY` in a cyan outline pill |
| Headline | "Book Movie Tickets in **Just a Few Clicks!**"; the phrase is rendered with the cyan→royal gradient text class |
| Description | "Discover the latest movies, choose your favourite theatre, select your seats and book instantly." |
| Primary CTA | **Book Tickets Now →** → current featured movie, or `/movies` when the catalogue is empty |
| Secondary CTA | **Watch Trailers** → movie detail; deep-links to `#trailer` when the movie has a trailer key |
| Benefits | Instant Booking, Choose Your Seats, Digital Tickets, Secure Payments — all real product capabilities |

No fake "offers", prices, discounts, or review counts appear in the hero.

---

## 6. Navigation Bar

The navbar structure and every route were preserved:

- **Left:** SRH CinePass brand logo.
- **Centre:** Home, Movies, Theatres, Watchlist, Rewards, Support.
- **Right:** theme toggle, search, city selector, Login/Sign Up or the profile menu.
- **Signed-in only:** "My Bookings" now also appears in the primary nav; it remains in the profile menu for everyone.

Changes made:

1. The desktop link row now activates at `xl` (1280 px) instead of `lg` (1024 px), and the hamburger stays until `xl`. At 1024 px the full row plus the right-hand controls previously overflowed the viewport; the collapse removes that overflow and keeps all actions reachable.
2. `My Bookings` was added as an auth-only nav item using the existing protected `/My-Bookings` route.
3. No link was removed, no href was invented, and no handler changed.

Offers are intentionally absent: the application has no offers route or offers model, so adding an "Offers" link would create a dead destination.

---

## 7. Booking Benefits Strip

Directly under the hero, a single glassy panel repeats the four hero benefits plus **Verified Reviews**:

1. Instant Booking — "Book in seconds"
2. Choose Your Seats — "Live seat availability"
3. Digital Tickets — "Scan and enter easily"
4. Secure Payments — "Safe payment options"
5. Verified Reviews — "Genuine moviegoer reviews"

Verified Reviews is included because the product genuinely supports user movie reviews (`MovieReviews` route and API). Descriptions are hidden below `xl` so the strip stays readable at 1024 px rather than truncating every label.

---

## 8. Now Showing and Genre Filtering

- Exactly **one** "Now Showing" heading; the old duplicate "Trending" headings are gone from this section.
- "Now Showing" now means *actually bookable*: the movie is released, it has at least one show from today onward, and that show is not `ARCHIVED`, `CANCELLED`, or `EXPIRED`. This fixes the old behaviour where expired shows kept titles in the list.
- Pills are derived from the live data but capped to the meaningful set: **All Movies, Action, Comedy, Drama, Thriller, Romance, Sci-Fi**. Only genres present in the bookable catalogue appear, so the row never shows empty categories. "Science Fiction" is normalised to "Sci-Fi".
- Selecting a pill filters immediately with `aria-selected` on the active tab; the row is horizontally scrollable on mobile.
- Ten titles are shown on the homepage (two desktop rows / five mobile rows) with **View All** linking to `/movies`. The full catalogue remains on the Movies page.
- Empty states distinguish "no movies available" from "no movies match this genre".

Verified live: selecting **Comedy** returned ten real comedy titles (Idupu Kayitham, Paathira Kurukkan, NH 99, …) and marked Comedy as active.

---

## 9. Movie Grid and Card Consistency

- The existing `MovieCard` component is reused unchanged, preserving its links, badges, ratings, genres, and date logic.
- Grid: `grid-cols-2` mobile → `sm:grid-cols-3` → `lg:grid-cols-5`, consistent gaps.
- Portrait posters use `object-cover` in a fixed-ratio frame; no stretched artwork.
- Titles and metadata come from the API; ratings are rendered only when present (several live titles have no rating, so no number is invented).
- Cards keep the blue border, hover lift, and focus states provided by `cine-card`.
- Movies with an empty poster field are filtered out of the grid.

---

## 10. Visual System, Accessibility, and Motion

**Colour and surfaces**

- Electric cyan `#08b9f5`, ice cyan `#38d9ff`, royal blue `#2563eb`, deep navy `#050b18`.
- Theme tokens (`--page`, `--surface`, `--text-*`, `--brand-*`) are used throughout, so the homepage adapts to the light theme without losing the dark cinematic hero.
- No purple, pink, or magenta anywhere in the new CSS or markup.

**Accessibility**

- Semantic `<main>`, `<section>`, `<article>`, `<h1>`, `<h2>`, `<ul>`/`<li>`.
- Every icon-only control has an `aria-label`; decorative images have empty alt text and `aria-hidden`.
- Carousel is keyboard operable; dots expose `aria-selected`; active nav links are exposed by `NavLink`.
- `:focus-visible` rings are retained on cards, arrows, dots, and CTAs.
- Reduced-motion users get instant card changes (no transform transitions).

**Motion**

Card promotion uses a 450 ms cubic-bezier transition; hover scales the centre poster 1.04×; arrows/dots use 200–250 ms colour transitions. All motion is decorative and non-blocking.

---

## 11. Data Integrity, Loading, and Edge Cases

| Scenario | Handling |
|----------|----------|
| Initial catalogue/showtime load | Full-page `Loading` state ("Preparing your cinema…") |
| Fewer than 3 bookable movies | One centred card; arrows/dots hidden; no empty columns |
| Zero bookable movies but catalogue exists | Hero falls back to catalogue titles |
| Zero movies at all | "Featured movies are coming soon." panel; Now Showing empty state |
| Missing poster | Titled placeholder; no broken `img` |
| Missing rating | Rating pill omitted |
| Genre disappears after refetch | Active filter resets to "All Movies" |
| Movie has no trailer key | "Watch Trailers" opens the movie page (no dead `#trailer`) |
| Recommendations empty/unauthenticated | Existing public/trending rows only; preference editor preserved |

No hardcoded movie titles, ratings, prices, reviews, or offers were added. Screenshots show real catalogue titles such as *Manungsa*, *Pyaade*, and *Idupu Kayitham*.

---

## 12. Browser QA Evidence

**Method:** Headless Chrome driven over the DevTools Protocol at exact CSS viewports, pointed at `http://localhost:5173` with `VITE_API_BASE_URL=https://srh-cinepass.onrender.com` (read-only live API). Page load was polled until "Now Showing" rendered, then data-dependent screenshots were taken. The catalog used had 117 movies and 3,538 show records.

### Homepage viewport screenshots (`artifacts/phase-9/`)

| File | Viewport | Verified |
|------|----------|----------|
| `home-desktop-1920x1080.png` | 1920×1080 | Two-column hero, full nav, 5-item strip, 5-col grid |
| `home-desktop-1440x900.png` | 1440×900 | Two-column hero, seven pills, 5-col grid |
| `home-desktop-1366x768.png` | 1366×768 | Two-column hero, no clipping, 5-col grid |
| `home-tablet-1024x768.png` | 1024×768 | Collapsed nav fits, stacked scroll, 3-col grid |
| `home-tablet-768x1024.png` | 768×1024 | Promo-first stack, enlarged carousel, 3-col grid |
| `home-mobile-430x932.png` | 430×932 | 2-line headline, full-width CTAs, 2-col grid |
| `home-mobile-390x844.png` | 390×844 | No horizontal overflow, carousel visible |
| `home-mobile-375x812.png` | 375×812 | No horizontal overflow |
| `home-mobile-360x800.png` | 360×800 | No horizontal overflow, smallest supported width |
| `home-light-1440x900.png` | 1440×900 | Light-theme tokens across nav, strip, and sections |

Additional scrolled captures: `now-showing-*.png` for all nine widths, plus `now-showing-desktop-1440x900.png` etc., showing the real poster grid and filters.

### Overflow diagnostics (`artifacts/phase-9/layout-diagnostics.json`)

At every viewport `document.documentElement.scrollWidth === clientWidth`. The only elements wider than the viewport are `MovieCard`s *inside the intentionally horizontally scrolling recommendation carousel*; the page itself never scrolls sideways.

### Interaction checks (live page, 1440×900)

| Check | Result |
|-------|--------|
| Initial centre title | Monster of The Sea Guard; sides Idupu Kayitham / Pyaade; dot 1 active |
| Next arrow | Centre → Pyaade; dot 2 active |
| Previous arrow | Returns to Monster of The Sea Guard |
| Third dot | Centre → Idupu Kayitham; dot 3 active |
| Keyboard `ArrowRight` | Advanced to Monster of The Sea Guard; dot 1 active |
| Hero Book CTA | `/movie/201` (current featured title) |
| Genre pills | All Movies, Action, Comedy, Drama, Thriller, Romance, Sci-Fi |
| Comedy filter | 10 real comedy cards; Comedy pill active |
| Light theme | Applied without lost text or surfaces |

---

## 13. Verification Results, Preserved Functionality, Limitations, and Sign-off

### Build, tests, lint

| Check | Result |
|-------|--------|
| `npm run build` | ✅ 1,837 modules transformed, final build succeeded |
| `npx vitest run` | 23/24 files passed; **166 passed / 6 failed / 172 total** |
| Known failures | All six in `EmailOtpAuth.test.jsx` — pre-existing OTP test issues, out of scope and unchanged |
| `npx eslint src` | Same pre-existing baseline: 6 errors in `Signup.jsx`, 1 warning in `Admin/ListShows.jsx` |
| Lint on changed files | ✅ `Home.jsx`, `Navbar.jsx`, `MovieDetails.jsx` return exit code 0 |
| Focused suites | Home + MovieDetails: 24/24 passed; Home + Layout earlier: 13/13 passed |

### Preserved functionality

TMDB catalogue, search (navbar → `/movies?search=`), city selector, theme toggle, authentication and profile menu, watchlist, rewards, support, recommendations and preference editor, trending row, coming soon, theatre promo, and all movie/showtime/booking routes. Backend APIs, DB entities, OTP flows, Razorpay, seat reservation, ticket verification, and payments were not touched.

### Files changed

- `client/src/pages/Home.jsx` — new hero carousel + promo, benefits strip, single Now Showing with filters, capped grid, preserved recommendation/coming-soon/theatre sections.
- `client/src/index.css` — replaced the unused Phase 8C hero-carousel rules (`.hero-carousel`, `.hero-poster-card`) with scoped `.cp-feat-*` carousel styles and reduced-motion handling.
- `client/src/components/Navbar.jsx` — `lg`→`xl` desktop nav breakpoint, authenticated-only My Bookings link.
- `client/src/pages/MovieDetails.jsx` — added `id="trailer"` so the hero trailer deep link resolves.

### Known limitations / honest notes

- **Offers:** no offers model or route exists, so no offers panel or nav link was added. This is deliberate rather than a missing feature.
- **Notifications:** the current navbar has no notification bell, so none was invented.
- **Floating chat dock:** the app-wide "Ask CinePass" button can overlap bottom-right content (for example "View All") at certain scroll offsets. This is a pre-existing global widget, not part of this phase; it was left unchanged to avoid affecting other routes.
- **Screenshot environment:** screenshots were produced by headless Chrome rather than the in-app browser because no desktop-app session was attached. They are real renders of the running app against the live read-only backend, not mockups.
- **Rating coverage:** some live titles have no rating; the UI correctly omits the badge rather than fabricating a value.

### Sign-off

The homepage matches the reference structure and proportions, retains the SRH CinePass electric-blue identity, works at every required breakpoint, uses only real catalogue data, and preserves the existing booking ecosystem. Ready to commit and push to `origin/main`.
