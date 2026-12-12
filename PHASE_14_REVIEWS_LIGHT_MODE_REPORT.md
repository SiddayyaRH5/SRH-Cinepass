# Phase 14 - Reviews Light Mode Visibility & Session States

**Status:** implemented and verified locally, **not committed** (per section 10).
**Date:** 12 December 2026
**Scope:** Audience Reviews only. No OTP, login/signup, review API, backend
contract, eligibility or authorization logic was changed.

---

## 1. Root cause

Two independent causes produced the screenshot:

1. **Hardcoded dark surfaces.** `MovieReviews.jsx` painted its own dark theme
   regardless of the app theme: the outer panel used `bg-[#0b1017]`, selects and
   textarea used `bg-[#111720]`, cards used `bg-white/[.02]`, and every border was
   `border-white/10`. The existing light theme only remaps `text-white/*`
   utilities (see the light-mode rules in `index.css`) to dark text tokens. The
   result was dark navy text on a near-black panel - almost invisible. The
   problem was not the outer container alone: rating cards, chips, review cards,
   form controls, pagination and error boxes all shared the same hardcoded
   surfaces.
2. **Duplicated session-expired message.** `mineQuery` and `eligibilityQuery`
   are both authenticated requests rendered inside the form. One expired session
   (HTTP 401) made both fail and each rendered its own `role="alert"` with the
   identical "Your session has expired..." text and a Retry button that could
   never succeed until the user signed in again.

---

## 2. Files modified

| File | Change |
| --- | --- |
| `client/src/components/MovieReviews.jsx` | Semantic theme-aware markup, single session banner, category meters, accessible star labels |
| `client/src/index.css` | New `.cine-reviews` / `cr-*` theme layer (dark defaults + light overrides) |
| `client/src/test/MovieReviews.test.jsx` | 7 new focused tests (existing 9 untouched) |

`Home.jsx` shows an unrelated external modification in the working tree and was
not touched or included.

---

## 3. Exact visual changes

A single `.cine-reviews` scope defines local variables (`--cr-panel`, `--cr-card`,
`--cr-text`, `--cr-muted`, `--cr-gold`, `--cr-input`, `--cr-track`, alert tokens...)
with `:root[data-theme="light"] .cine-reviews` overrides. It reuses the existing
theme switch and design tokens - no second theme system.

- **Reviews section:** light mode now renders a white panel with navy text
  (`#0b1724`), slate secondary text (`#475569`/`#64748b`), subtle blue-grey
  borders, white cards with restrained shadows. Dark mode keeps the cinematic
  navy panel (`#0b1017`) with translucent cards.
- **Rating summary:** all three cards are equal-height flex cards with consistent
  padding; the value is a large gold number with an accessible star label; the
  explanation is aligned to the card bottom. Overall card keeps the amber accent.
- **Category meters:** real category averages returned by the summary API
  (Story, Acting, Direction, Visuals, Music) now render as labelled meters with a
  visible track and an electric-blue fill, plus the numeric value.
- **Review cards:** readable author, rating, chips, date and body; long reviews
  wrap with `overflow-wrap: anywhere`; Helpful/Report actions stay visible.
- **Form:** themed selects, textarea, labels, checkbox, focus ring, disabled
  state and electric-blue gradient submit button.
- **Chips / badges:** verified, general audience and status chips are theme-aware.
- **Loading, empty and error states:** themed surfaces and text; 403/404/429/5xx
  errors keep their own message and Retry where retrying is meaningful.
- **Sign-in prompt:** themed card with the original `Sign in` link.

---

## 4. Duplicate session-message fix

- `isSessionError(query)` detects a 401; `isIndependentError(query)` covers every
  other failure.
- **One** session banner is rendered when any of summary / reviews / mine /
  eligibility has a 401. It contains the explanation and a single `Sign in`
  action (`/login`), and **no Retry**, because retrying cannot succeed until the
  user signs in again.
- Individual inline errors are now rendered only for non-401 errors, so a single
  expired session can never produce two banners - while genuine independent
  errors (e.g. the public 403 for ratings and reviews) are still shown per
  request.
- `hadSession` remembers that a session existed before `apiFetch` clears it, so a
  genuinely expired login keeps the "Your session has expired" wording instead
  of degrading to an anonymous prompt.

Browser check with a deliberately invalid stored token:
`sessionBanners: 1`, `retryButtons: []`, `signInLinks: ["/login"]`,
stored token cleared by the existing logic.

---

## 5. Tests

`MovieReviews.test.jsx`: **16/16 passing** (9 existing + 7 new).

New tests:
1. Theme-aware hierarchy in light mode (and no legacy `bg-[#0b1017]` / `bg-[#111720]`).
2. Same hierarchy in dark mode.
3. Theme switch without remounting or reloading.
4. Session-expired message rendered exactly once, no Retry, Sign in link to `/login`.
5. Loading state.
6. Empty state.
7. Long review text preserved inside a wrapping card.

Full suite: **191 tests - 190 passed, 1 failed**. The single failure is the
pre-existing intermittent `MovieDetails > lets a signed-in customer like a movie
and reflects the new state` (default 1000 ms async timeout); it was already
flaky at HEAD before Phase 13 and is documented as such. No test was weakened or
deleted.

`npm run lint`: **0 errors** (1 pre-existing warning in `Admin/ListShows.jsx`).
`npm run build`: **passes**.

---

## 6. Responsive verification (real browser)

Reviews tab checked with the live API at every required viewport:

| Viewport | Theme | Page overflow | Section overflow | Rating cards |
| --- | --- | --- | --- | --- |
| 1920×1080 | dark | no | no | 3 columns |
| 1440×900 | light | no | no | 3 columns |
| 1366×768 | dark | no | no | 3 columns |
| 1024×768 | light | no | no | 3 columns |
| 768×1024 | dark | no | no | 3 columns |
| 390×844 | light | no | no | 1 column |
| 375×812 | dark | no | no | 1 column |
| 360×800 | light | no | no | 1 column |

The sticky tab strip was active during all checks.

---

## 7. Screenshots

Reviews, 1440×900, dark:

![Reviews dark](artifacts/phase-14/reviews-1440x900-dark.jpeg)

Reviews, 1440×900, light:

![Reviews light](artifacts/phase-14/reviews-1440x900-light.jpeg)

Single session banner (invalid stored token):

![Session banner](artifacts/phase-14/session-expired-single-banner-dark.jpeg)

---

## 8. Limitations

- The review summary API exposes averages and counts only - there is no rating
  distribution data, so no 1-5 star histogram was invented. The visible
  track/fill meters use the real per-category averages instead.
- jsdom does not evaluate CSS, so the theme unit tests assert structure and class
  wiring; actual colours were verified with the browser screenshots above.
- The pre-existing MovieDetails async-test flakiness is unchanged.
- `artifacts/phase-14/` is untracked and is not intended for version control.
