# Phase 2: UI — Report & Verification

## 1. What Changed
- **Optimistic likes / dislikes / watchlist with rollback (`client/src/pages/MovieDetails.jsx`)**:
  - Updated `interactionMutation` with `onMutate` (cancels in-flight query, snapshots previous cache state, and immediately toggles `liked` / `disliked` mutually exclusively or `inWatchlist`) and `onError` (restores snapshot and displays an error toast).
  - Keeps authoritative server sync in `onSuccess` and invalidates `home`, `forYou`, and `watchlist`.
- **Optimistic rollback unit test (`client/src/test/MovieDetails.test.jsx`)**:
  - Added a test verifying the Like button flips immediately before the API promise resolves and reverts cleanly to unliked when the request rejects.
- **Skeleton loaders, empty & error states (`client/src/pages/Theaters.jsx`, `client/src/pages/TheatreShows.jsx`)**:
  - `Theaters.jsx`: Replaced full-screen spinner with a 4-card `TheatreGridSkeleton` matching the theatre card footprint, added a stale-response cancellation guard, and added a **Try again** button in the error state.
  - `TheatreShows.jsx`: Replaced bare spinner and `console.error` with a 4-row `ShowRowsSkeleton`, title skeleton placeholder, proper error state with **Try again**, stale-response guard, theme-aware CSS tokens, and an empty state with a **Browse movies** CTA.
- **Layout-shift prevention (`client/src/components/TrailerCard.jsx`, `client/src/components/MovieGallery.jsx`)**:
  - Added explicit `width` and `height` attributes matching 16:9 (`480x270` / `640x360`) and 2:3 (`300x450`) aspect ratios so browsers reserve space before images load.
- **Subtle reduced-motion route transitions (`client/src/App.jsx`, `client/src/index.css`)**:
  - Added `.cine-route-enter` (220 ms fade + 6 px rise) with `@media (prefers-reduced-motion: reduce)` disabling animation completely.
  - Keyed transitions by top-level role section for `/admin`, `/owner`, and `/staff` so dashboard sidebars do not remount between sub-routes, and replaced the hardcoded dark `<Suspense>` fallback with `bg-[var(--page)]`.

## 2. Verification Results
- `compile_applet` (`vite build`) — **succeeded**.
- `lint_applet` (`eslint .`) — **succeeded**.
- `npm --prefix client test -- src/test/MovieDetails.test.jsx src/test/Movies.test.jsx src/test/Trailers.test.jsx src/test/Layout.test.jsx src/test/Home.test.jsx` — **54 passed, 1 failed** (pre-existing hardcoded date assertion in `MovieDetails.test.jsx:149` expecting day `"16"` when the container date is Dec 25, 2026; left untouched). Our new optimistic-like-and-rollback test passed.
- Preview dev server restarted cleanly with the updated `client/dist` build.

## 3. How to Verify Yourself
1. Open `/theaters` and click a theatre: observe skeleton placeholders matching card/row sizes while loading (throttle Network to Slow 3G in DevTools).
2. Navigate between Home, Movies, Trailers, and Theatres: confirm subtle fade transition, then enable **Emulate CSS `prefers-reduced-motion: reduce`** in DevTools to verify transitions stop.
3. On a movie detail page while signed in, toggle Like/Watchlist: the button updates immediately, and if the request fails (block `/api/recommendations/interactions` in DevTools) it rolls back and shows an error toast.

## 4. Next Phase (Awaiting OK)
Phase 3: Security — requires confirmation on:
- Migrating `localStorage` JWT auth to `HttpOnly; Secure; SameSite` cookies + CSRF protection (note cross-origin Vercel ↔ Render constraints).
- Switching `BCryptPasswordEncoder` to `Argon2id` (with automatic rehash-on-login migration for existing BCrypt hashes).
