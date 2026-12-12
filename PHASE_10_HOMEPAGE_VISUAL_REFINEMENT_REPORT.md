# SRH CinePass — Phase 10: Homepage Visual Refinement Report

**Date:** 12 December 2026
**Scope:** Homepage hero, shared movie card and complete light-theme coverage
**Status:** ✅ Implemented and verified in a real browser

---

## 1. Executive Summary

Phase 10 corrects the three visual defects reported after Phase 9:

1. Movie cards in the same grid no longer have different poster or card heights.
2. The hero is now promotional copy on the **left** and the featured-movie carousel on the **right**.
3. Light mode now applies to the **whole homepage** — hero, features strip, movie grid, theatre panel, recommendation rows and footer — not just the navbar.

The work is a refinement of the existing Phase 9 homepage. The carousel logic, TMDB data, routes, booking links, genre filters, search, city selector, authentication, theme persistence and all booking features were preserved.

Real Chromium screenshots were captured at every required viewport in **both dark and light themes** against the live read-only Render API. The browser measurements prove that every movie card in a grid now shares one height and one poster height at each breakpoint.

---

## 2. Root Causes

### 2.1 Uneven movie-card dimensions

The shared `MovieCard` poster wrapper had `width: 100%` but **no aspect ratio and no fixed height**. The poster image used `h-full`, which resolved against an auto-height parent, so each image's intrinsic TMDB poster ratio decided the wrapper height.

Three further issues amplified the problem:

- The outer `Link` was `display: block` instead of a full-height flex column, so the grid stretched the link but not the visible card.
- The card body was not `flex-1`, so short cards ended above the row baseline.
- Titles used `truncate` (one line) instead of a reserved two-line block, so title length changed the info-section height.

Measurements before the fix at 1440 px: poster heights of **338.8, 359.1 and 381 px** inside the same row, with visible card bottoms at different positions.

### 2.2 Incorrect hero column order

The Phase 9 markup placed the carousel first in the DOM and applied `order-1` at `lg`, with the promotional panel second and `order-2`. That was deliberate at the time, but the new requirement reverses the columns. The desktop grid was also weighted `1.05fr / 0.95fr` in favour of the carousel.

### 2.3 Light-mode inconsistency

The homepage hero was a dark-only island inside an otherwise theme-aware page:

- Section class was `cine-dark-hero` with hardcoded `#050b18` Tailwind gradients.
- Hero copy used hardcoded `text-white`, `text-white/65` and `text-white/55`.
- A light-theme rule explicitly forced `.cine-dark-hero` and **every descendant** back to `#f8fafc`, so even the theme-aware secondary button became white text on a white surface.
- Feature-strip icons used hardcoded `cyan-300` accents, which lose contrast on white.
- The theatre panel used hardcoded `border-white/10`, `text-white/45` and white-tinted buttons.
- The recommendation carousel's right-edge fade was hardcoded to `#05070b`.

The page background, navbar and feature strip used theme tokens, which is why only part of the page turned light and the hero stayed dark.

---

## 3. Implementation

### 3.1 Shared movie card — `client/src/components/MovieCard.jsx`

- `Link` is now `flex h-full flex-col`; the `<article>` is `flex h-full flex-col`.
- Poster wrapper is `aspect-[2/3] w-full shrink-0 overflow-hidden`.
- Poster image is `absolute inset-0 h-full w-full object-cover object-center`.
- Info section is `flex flex-1 flex-col`.
- Title uses `line-clamp-2` with reserved height (`min-h-[2.5rem]`, `sm:min-h-[3rem]`).
- Genre stays a single truncated line.
- Date/duration row uses `mt-auto pt-2` (`sm:pt-3`), keeping metadata on the card baseline.
- Rating badge remains absolutely positioned at the poster's top-left.
- Hover zoom now runs through `group-hover` on the card instead of the image's own hover, so moving the pointer within the card does not jitter the image.

The fix is in the shared component, so it applies to Home "Now Showing", "Coming Soon", the Movies catalogue, Watchlist, and recommendation carousels.

### 3.2 Hero column reversal — `client/src/pages/Home.jsx`

- Promotional panel is now first in the grid (`order-1`); carousel is second (`order-2`).
- Desktop template is `lg:grid-cols-[minmax(0,0.92fr)_minmax(0,1.08fr)]` — text ≈46 %, carousel ≈54 %.
- At `lg` and above the text renders on the left; below `lg` the single-column flow keeps **text first, carousel second**.
- The carousel markup, three cards, arrows, dots, keyboard handler, ARIA labels and real data logic are unchanged.

Verified desktop positions at 1440 px: promo left edge **48 px**, carousel left edge **696 px**.

### 3.3 Complete light theme — `client/src/index.css` + `Home.jsx`

The homepage now uses one theme-aware hero surface instead of `cine-dark-hero`. New tokens are defined for both themes:

| Token | Dark | Light |
|---|---|---|
| `--hero-base` | `#050b18` | `#f4f8fb` |
| `--hero-heading` | `#f4f8ff` | `#0b1724` |
| `--hero-body` | `rgba(244,248,255,.68)` | `#41546a` |
| `--hero-muted` | `rgba(244,248,255,.58)` | `#56697f` |
| `--hero-eyebrow-text` | `#7ee7ff` | `#0b6479` |
| `--hero-arrow-bg` | dark glass | white glass |
| `--hero-arrow-text` | `#dff6ff` | `#0b1724` |
| `--hero-dot` | light slate | dark slate |
| `--hero-backdrop-opacity` | `0.40` | `0.10` |

Additional changes:

- Hero overlays are built from `color-mix()` with `--hero-base`, so the artwork fades into whichever page colour is active.
- Hero eyebrow, benefit icons, title, description and benefit labels use the new tokens.
- Light mode uses a darker cyan→blue gradient for the highlighted headline words so the text stays readable on a pale surface.
- Carousel arrows and indicator dots switch to light surfaces / dark controls in light mode.
- Feature-strip icons use `--brand-text` and brand-subtle surfaces instead of hardcoded cyan.
- Theatre panel, eyebrow, location text and CTA use semantic tokens.
- RecommendationCarousel's right edge fade uses `var(--page)`.
- The old `.cine-dark-hero` light override remains only for pages that intentionally keep a dark cinematic hero (MovieDetails); the homepage no longer uses that class.

The hero retains a faint backdrop image (10 % opacity in light mode), so it is not a flat white block. Posters keep their original artwork; only the UI surfaces and copy change.

### 3.4 Responsive refinement

- Feature strip: 2 columns on mobile, 3 at `sm`/tablet, 5 at `xl` and above. At 1024 px this avoids wrapped strip labels.
- Movie grids stay 2 / 3 / 5 columns as appropriate.
- No horizontal overflow at any required width.

---

## 4. Files Modified

| File | Change |
|---|---|
| `client/src/components/MovieCard.jsx` | Fixed 2:3 poster frame, full-height flex card, two-line title reservation, bottom-aligned metadata. |
| `client/src/pages/Home.jsx` | Reversed hero columns; added theme-aware hero classes; tokenised feature strip and theatre promo; strip breakpoint polish. |
| `client/src/index.css` | Added dark/light hero tokens and classes, light-mode hero gradient text, theme-aware arrows/dots, feature and theatre styles. |
| `client/src/components/RecommendationCarousel.jsx` | Replaced hardcoded dark edge fade with `var(--page)`. |
| `PHASE_10_HOMEPAGE_VISUAL_REFINEMENT_REPORT.md` | This report. |

No changes were made to OTP, authentication, backend APIs, database entities, Razorpay, seat reservation, ticket verification or payment flows.

---

## 5. Browser QA Method

- Headless Chrome driven over the DevTools Protocol with exact CSS viewports (not `--window-size`).
- App served at `http://localhost:5173` with `VITE_API_BASE_URL=https://srh-cinepass.onrender.com` (read-only live backend).
- Page load polled until "Now Showing" rendered, then data-dependent screenshots were taken.
- Catalogue at capture time: 110–117 real TMDB titles, 3,500+ show records.
- Dark and light screenshots were taken from the same live session; theme was toggled through the real navbar button.
- Screenshots and diagnostics: `artifacts/phase-10/`.

---

## 6. Desktop Dark-Mode Screenshots

| Viewport | Home | Now Showing |
|---|---|---|
| 1920×1080 | `artifacts/phase-10/home-dark-desktop-1920x1080.png` | `artifacts/phase-10/now-showing-dark-desktop-1920x1080.png` |
| 1440×900 | `artifacts/phase-10/home-dark-desktop-1440x900.png` | `artifacts/phase-10/now-showing-dark-desktop-1440x900.png` |
| 1366×768 | `artifacts/phase-10/home-dark-desktop-1366x768.png` | `artifacts/phase-10/now-showing-dark-desktop-1366x768.png` |

Verified in the actual renders:

- Promotional copy is on the left, carousel on the right.
- Centre card is visibly larger and carries title, genre, synopsis and Book Now.
- Side cards are smaller and partly rotated for depth.
- Arrows and three dots are visible.
- Feature strip and Now Showing grid retain deep navy, electric cyan and royal blue.
- Cards in each grid row share one bottom edge.

Additional dark evidence:

- `movies-grid-dark-1440x900.png` — shared card component on the full Movies page.
- `page-bottom-dark-1440x900.png` — recommendations, theatre panel and footer.

---

## 7. Desktop Light-Mode Screenshots

| Viewport | Home | Now Showing |
|---|---|---|
| 1920×1080 | `artifacts/phase-10/home-light-desktop-1920x1080.png` | `artifacts/phase-10/now-showing-light-desktop-1920x1080.png` |
| 1440×900 | `artifacts/phase-10/home-light-desktop-1440x900.png` | `artifacts/phase-10/now-showing-light-desktop-1440x900.png` |
| 1366×768 | `artifacts/phase-10/home-light-desktop-1366x768.png` | `artifacts/phase-10/now-showing-light-desktop-1366x768.png` |

Verified in the actual renders:

- Hero surface is pale cool grey, not a dark band.
- Headline is dark navy with the highlighted words in darker cyan/blue.
- Description and benefit labels are muted slate; all are readable.
- Secondary button has a white surface with dark navy text.
- Carousel arrows are white circles with dark icons; dots are dark grey with a blue active dot.
- Feature strip, Now Showing, Coming Soon, recommendation carousel, theatre panel and footer are all light.
- Poster artwork is untouched.

Computed styles confirm the switch:

| State | `data-theme` | Hero background | Hero title |
|---|---|---|---|
| Dark | `dark` | `rgb(5, 11, 24)` | `rgb(244, 248, 255)` |
| Light | `light` | `rgb(244, 248, 251)` | `rgb(11, 23, 36)` |

Additional light evidence:

- `movies-grid-light-1440x900.png`
- `page-bottom-light-1440x900.png`

---

## 8. Tablet Screenshots

| Viewport | Dark | Light |
|---|---|---|
| 1024×768 | `home-dark-tablet-1024x768.png` + `now-showing-dark-tablet-1024x768.png` | `home-light-tablet-1024x768.png` + `now-showing-light-tablet-1024x768.png` |
| 768×1024 | `home-dark-tablet-768x1024.png` + `now-showing-dark-tablet-768x1024.png` | `home-light-tablet-768x1024.png` + `now-showing-light-tablet-768x1024.png` |

- **1024 px:** deliberate two-column hero because the space allows it (text left at 48 px, carousel right at 496 px). Navbar collapses to the hamburger, so nothing overflows.
- **768 px:** deliberately stacked. Promo copy renders first, carousel below, centre card prominent, arrows and dots usable.
- The feature strip uses three columns at both tablet widths.

---

## 9. Mobile Screenshots

All files are in `artifacts/phase-10/`.

| Viewport | Dark home | Light home |
|---|---|---|
| 430×932 | `home-dark-mobile-430x932.png` | `home-light-mobile-430x932.png` |
| 390×844 | `home-dark-mobile-390x844.png` | `home-light-mobile-390x844.png` |
| 375×812 | `home-dark-mobile-375x812.png` | `home-light-mobile-375x812.png` |
| 360×800 | `home-dark-mobile-360x800.png` | `home-light-mobile-360x800.png` |

Every mobile width also has a scrolled grid capture (`now-showing-<theme>-mobile-<size>.png`).

Verified:

- Promo copy appears first; carousel is underneath (not reversed).
- Centre card remains visually prominent.
- Arrows are inside the viewport and tappable.
- Three dots remain visible.
- Both CTAs fit the viewport without clipping.
- Movie grid uses two columns.
- `document.documentElement.scrollWidth === clientWidth` at all widths.
- Light mode applies to the hero and all following sections on mobile as well.

---

## 10. Movie-Card Consistency Verification

Measured from the rendered DOM after the fix. "Cards" and "Posters" show the number of **distinct** heights among the first ten cards in the Now Showing grid.

| Viewport | Theme | Cards | Posters | Overflow |
|---|---|---|---|---|
| 1920×1080 | Dark / Light | 1 (512 px) | 1 (381 px) | No |
| 1440×900 | Dark / Light | 1 (512 px) | 1 (381 px) | No |
| 1366×768 | Dark / Light | 1 (489 px) | 1 (359 px) | No |
| 1024×768 | Dark / Light | 1 (387 px) | 1 (256 px) | No |
| 768×1024 | Dark / Light | 1 (464 px) | 1 (333 px) | No |
| 430×932 | Dark / Light | 1 (387 px) | 1 (287 px) | No |
| 390×844 | Dark / Light | 1 (357 px) | 1 (257 px) | No |
| 375×812 | Dark / Light | 1 (346 px) | 1 (245 px) | No |
| 360×800 | Dark / Light | 1 (335 px) | 1 (234 px) | No |

Full Movies page at 1440×900: **110 cards**, one card height (**444 px**) and one poster height (**313 px**).

Interpretation:

- Every poster is exactly 2:3 at its breakpoint.
- Card heights are identical inside each grid row.
- Long titles occupy the reserved two-line block; short titles leave the second line blank by design, so genre and date rows still align.
- No masonry, no stretched artwork, no card-height changes caused by image ratios.
- `layout-diagnostics.json` contains the raw measurements.

---

## 11. Functional Test Results

All checks were performed on the live running app in Chromium.

| Check | Result |
|---|---|
| Hero order at 1440 | Promo left (48 px), carousel right (696 px) — passed |
| Hero order at mobile/768 | Stacked, promo first — passed |
| Headline copy | "Book Movie Tickets in Just a Few Clicks!" — passed |
| Eyebrow | `BOOK · WATCH · ENJOY` — passed |
| Benefits | Instant Booking, Choose Your Seats, Digital Tickets, Secure Payments — passed |
| Centre card | Larger, title + genre + synopsis + Book Now — passed |
| Side cards | Two complete smaller cards — passed |
| Next arrow | Centre changed from Monster of The Sea Guard → Pyaade; dot 2 active — passed |
| Previous arrow | Returned to Monster of The Sea Guard — passed |
| Third dot | Centre changed to Idupu Kayitham; dot 3 `aria-selected="true"` — passed |
| Keyboard `ArrowRight` | Advanced to the next featured title — passed |
| Book Now / Book Tickets Now | Resolves to `/movie/201` (current featured title) — passed |
| Watch Trailers | Resolves to the current movie detail route (adds `#trailer` when a trailer exists) — passed |
| Genre pills | All Movies, Action, Comedy, Drama, Thriller, Romance, Sci-Fi — passed |
| Comedy filter | Filtered to real comedy titles; Comedy pill active — passed |
| Theme toggle | Dark → light → dark updates hero, strip, cards and page — passed |
| Theme persistence | Light survived reload and navigation to `/movies`; stored as `light` — passed |
| Horizontal overflow | None at any of the nine viewports — passed |

---

## 12. Lint, Test and Build Results

| Check | Result |
|---|---|
| `npx eslint src` | 7 pre-existing problems: 6 errors in `Signup.jsx`, 1 warning in `Admin/ListShows.jsx` (unchanged baseline) |
| Targeted lint on changed files | ✅ Exit code 0 (`Home.jsx`, `MovieCard.jsx`, `RecommendationCarousel.jsx`) |
| `npx vitest run` | 23/24 files passed — **166 passed / 6 failed / 172 total** |
| Known failures | All six in `EmailOtpAuth.test.jsx`; pre-existing OTP test issues, explicitly out of scope for Phase 10 |
| `npm run build` | ✅ 1,837 modules transformed; built in 15.65 s; `Home-B5bSZnzc.js` 21.01 kB (gzip 6.62 kB) |

No tests were weakened or modified. No OTP test was touched.

---

## 13. Preserved Functionality

- TMDB-backed movie catalogue and showtimes.
- Three-card hero carousel with arrows, dots, click-to-promote, keyboard and reduced motion.
- Movie detail navigation and trailer deep link.
- Book Now / Book Tickets Now discovery → showtime → seat flow.
- Genre filtering and View All.
- Search, city selector, authentication state, watchlist, rewards, support.
- Recommendations, preference editor, trending row, Coming Soon.
- Existing dark theme and the existing theme provider/persistence mechanism.
- Navbar routes and handlers.

Not modified: OTP, backend APIs, DB entities, Razorpay, seat reservations, ticket verification, payment flow.

---

## 14. Remaining Limitations

- **Floating assistant dock:** the fixed "Ask CinePass" button can overlap bottom-right content at some scroll positions, including part of the feature strip at 1024×768. This is a pre-existing global widget and was intentionally left unchanged.
- **Live catalogue drift:** screenshots use the deployed read-only backend, so titles and ratings may change later. All data shown is real API data at capture time.
- **No-rating titles:** the existing card shows "New" when the API returns no rating. No rating number is invented.
- **Reserved title height:** one-line titles intentionally leave the second line empty so metadata rows align across the grid.
- **Artifacts:** the Phase 10 screenshots are local QA evidence under `artifacts/phase-10/`; they are not build output, are not required at runtime and are intentionally left untracked (not part of the commit).
- **Screenshot environment:** headless Chrome via CDP (no attached desktop-app browser session), rendering the real running app.

---

## 15. Sign-off

All ten Phase 10 acceptance criteria are met:

1. ✅ Movie cards have consistent dimensions.
2. ✅ Promotional text is on the left.
3. ✅ Featured carousel is on the right.
4. ✅ Centre featured card is larger.
5. ✅ Carousel arrows, dots and keyboard still work.
6. ✅ Dark mode still matches the SRH CinePass identity.
7. ✅ Light mode covers the complete homepage.
8. ✅ All nine required viewports work without overflow.
9. ✅ Existing functionality and booking flows are preserved.
10. ✅ Real dark and light screenshots prove the result.

The change set is ready to commit to `origin/main`. No production deployment was performed.
