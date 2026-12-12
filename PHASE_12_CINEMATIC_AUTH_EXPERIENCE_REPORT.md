# Phase 12 — Cinematic Auth Experience Report

**Branch:** `main`
**Baseline commit:** `5753cd9b4c1e1001233f61bb878842a042707a97` — `fix: correct CinePass login and signup layouts`
**Status:** Implemented and verified locally. **Not committed or pushed — awaiting approval.**

---

## 1. Objective

Redesign Login and Signup into a premium, cinematic authentication experience that follows the supplied reference composition while using SRH CinePass electric-blue branding:

- Left ≈50% cinematic brand panel, right ≈50% authentication form.
- One grid, two regions — no nested auth grid, no empty third column, no squeezed form.
- Preserve every existing auth API, validation rule, password control, role selector, social placeholder, OTP flow, redirect and theme behaviour.
- Verify with real browser screenshots across dark/light, desktop/tablet/mobile, media fallback and reduced motion.

---

## 2. Reference mapping

| Reference element | Implementation |
| --- | --- |
| Left cinematic storytelling panel | `AuthBrandPanel` — logo, `CINEMA WITHOUT FRICTION`, page-specific heading and description, theatre screen, seating atmosphere, film-strip and prop accents |
| Right auth form panel | `AuthExperience` form card containing `Login` / `Signup` form content |
| Brand logo top-left | Existing `BrandLogo` (`variant="auth"`), official `/assets/srh-cinepass-logo.png` |
| Promotional headline | Login: **Welcome Back!** / Signup: **Create Your Account** / Reset: **Reset Your Password** |
| Supporting copy | Login: “Login to book movies, manage your bookings and enjoy exclusive offers.” Signup: “Join SRH CinePass and start booking your favourite movies instantly.” |
| Cinema-screen centrepiece | Real trending movie artwork in a projector-frame screen with now-showing pill, title, genre and rating |
| Popcorn / clapperboard / ticket atmosphere | Theme-aware floating prop accents plus theatre backdrop, seats, spotlight and film-strip rails |
| Primary CTA | Cyan → royal-blue gradient `Login →` / `Sign Up →` / `Verify email` / `Update password` |
| Social row | Existing Google/Apple buttons kept as **disabled placeholders** because no OAuth integration is configured |
| Footer switch | Login: “Don’t have an account? **Sign Up**”; Signup: “Already have an account? **Login**” |

---

## 3. Files changed

| File | Change |
| --- | --- |
| `client/src/components/AuthBrandPanel.jsx` | Rebuilt as the cinematic brand column; page-specific copy (`login` / `signup` / `reset`); real movie showcase; retained all test hooks (slides, marquee groups, 16 particles, 3 lines, 2 lasers, 2 nodes, 4 features) |
| `client/src/components/AuthMovieShowcase.jsx` | New real-artwork projector screen using `/api/recommendations/home` → `trending`; crossfade/Ken Burns rotation; poster fallback; reduced-motion aware |
| `client/src/components/AuthExperience.jsx` | Single two-column grid, page variant pass-through, equal-height desktop cards; preserved test-asserted grid classes |
| `client/src/components/AuthLayout.jsx` | Theme-aware shell, navbar, backdrop, sign-in/up switch and footer |
| `client/src/components/AuthSocialButtons.jsx` | New shared social block using the same disabled Google/Apple placeholders and original aria labels |
| `client/src/components/AuthFooter.jsx` | Added `cine-auth-footer` hook for theme-aware footer surface |
| `client/src/pages/Login.jsx` | Presentation redesign only: `Sign In` form heading, email/password, Forgot Password, gradient Login CTA, socials, footer. All login logic unchanged |
| `client/src/pages/Signup.jsx` | Presentation redesign; role cards, fields, selected-account summary, Sign Up CTA, socials, footer. **Restored the email-verification step UI** that the previous layout commit had dropped, using the existing handlers/state unchanged |
| `client/src/pages/ForgotPassword.jsx` | Presentation redesign of the shared shell (request + reset verification) so the page remains readable in both themes. OTP/password-reset logic unchanged |
| `client/src/index.css` | Dedicated Phase 12 cinematic auth layer: theme tokens, panel/card surfaces, screen artwork, props, animations, entrance choreography, responsive and reduced-motion rules |

No backend, database, API contract, test file or theme-context logic was changed.

---

## 4. Cinematic implementation

### Brand panel

- Official logo framed in a compact cyan-edged lockup.
- Eyebrow `CINEMA WITHOUT FRICTION`.
- Large page-specific heading and supporting paragraph.
- Projector screen with:
  - `Now Showing` live pill when real movie data is available.
  - Real `backdropUrl` with `posterUrl` fallback.
  - Crossfade between up to four real trending titles, slow Ken Burns motion, scanlines, sheen and projector beam.
  - Title, first genre, and rating only when a real rating exists.
  - Thumbnail reel for the four featured titles.
- Theatre atmosphere: `backgroundImage.png` hall/seat art with dark/light grading, two slow spotlights, seat vignette, perspective grid, film-strip rails and floating popcorn/clapperboard/ticket props.
- Supporting marquee rail and four factual features: Discover movies, Secure booking, Digital tickets, Rewards & offers. No invented statistics.

### Form panel

- Theme-aware card surface with top highlight, cyan glow and soft border.
- Centered form header, labelled icon fields, visible focus rings, accessible password toggle.
- Cyan → royal gradient primary CTA with spinner state.
- Existing social placeholders and compact footer switch.

---

## 5. Media and trailer fallback

The project’s `dummyTrailers` are unrelated external YouTube links, so no trailer embed was added. Instead, the screen uses **real catalogue artwork** from the existing recommendations API:

- Endpoint: `GET /api/recommendations/home`
- Section: `trending`
- Fields used: `posterUrl`, `backdropUrl`, `title`, `genre`, `rating`
- No invented URLs, no autoplay audio, no broken third-party embeds.

If the API is unavailable, slow, or returns no artwork:

- The screen switches to `Feature Presentation`.
- A CSS-rendered projector frame shows the CinePass mark, “The big screen is waiting” and “Cinema without friction”.
- No empty black rectangle, broken image icon or layout collapse.

If an individual image fails, that slide falls back to the movie poster, then to the CSS screen.

---

## 6. Animation and accessibility

| Behaviour | Timing |
| --- | --- |
| Button/control transitions | 180–220 ms |
| Panel/card entrance | 620 ms cubic-bezier with 60–280 ms stagger |
| Screen crossfade | 1 s |
| Ken Burns | 8 s per slide |
| Movie rotation | 6.2 s |
| Theatre drift / spotlight / props | 7–26 s ambient loops |

- `prefers-reduced-motion: reduce` disables entrance, ambient, Ken Burns, sheen and tagline animation; the active movie remains static and visible.
- All primary controls keep visible focus styles; password toggle retains `h-11 w-11`.
- Decorative art is `aria-hidden`.
- Theme toggle uses the existing `data-theme` / `cinepass-theme` persistence and updates both panels.

---

## 7. Browser QA

Harness: headless Chrome via CDP, real dev server at `http://localhost:5173`, device metrics override per viewport. Screenshots and diagnostics are in `artifacts/phase-12/` (untracked).

### Matrix

9 viewports × Login/Signup × dark/light = **36 runs**, plus reduced-motion and two API-blocked fallback runs = **39 diagnostic runs**.

| Viewport | Layout | Panel / form width | Screen | Horizontal overflow |
| --- | --- | --- | --- | --- |
| 1920×1080 | 2 columns | 755 / 717 px | 651×296 | None |
| 1440×900 | 2 columns | 693 / 659 px | 589×284 | None |
| 1366×768 | 2 columns | 655 / 623 px | 551×224 | None |
| 1024×768 | 2 columns | 490 / 466 px | 402×163 | None |
| 768×1024 | stacked | 728 px | 656×208 | None |
| 430×932 | stacked | 406 px | 358×121 | None |
| 390×844 | stacked | 366 px | 318×108 | None |
| 375×812 | stacked | 351 px | 303×108 | None |
| 360×800 | stacked | 336 px | 288×108 | None |

- Desktop cards share equal heights at every tested ≥1024 px viewport.
- Mobile banner is compact (≈362–379 px tall); the form starts at ≈454–475 px, well inside the first screen.
- No horizontal scrollbar, no nested auth grid, exactly one `main.cine-auth-layout` with two children.
- **0 console errors, 0 uncaught page errors, 0 failed artwork images** in the final matrix.

### Control checks (no real submissions)

| Check | Result |
| --- | --- |
| Theme toggle → light without reload | `data-theme=light`, `cinepass-theme=light`, nav/card/panel colours update |
| Password reveal | input type changes to `text`; typed values preserved; no token stored |
| Signup role switch | Theatre Owner `aria-pressed=true`, selected summary updates |
| Signup submit with mocked challenge | verification step appears with 6 OTP inputs, sent-to email, Verify email and Resend in 60s |
| Use a different email | returns to details step; OTP state cleared |
| Forgot password request with mocked response | advances to reset verification; both themes readable; no overflow |

### Key screenshots

- `artifacts/phase-12/login-dark-1440x900.png`
- `artifacts/phase-12/login-light-1440x900.png`
- `artifacts/phase-12/signup-dark-1440x900.png`
- `artifacts/phase-12/signup-light-1440x900.png`
- `artifacts/phase-12/login-dark-1920x1080.png`
- `artifacts/phase-12/login-dark-1366x768.png`
- `artifacts/phase-12/signup-dark-1366x768.png`
- `artifacts/phase-12/login-dark-1024x768.png`
- `artifacts/phase-12/login-dark-768x1024.png`
- `artifacts/phase-12/login-dark-390x844.png` / `login-light-390x844.png`
- `artifacts/phase-12/signup-dark-390x844.png` / `signup-light-390x844.png`
- `artifacts/phase-12/login-dark-360x800.png`
- `artifacts/phase-12/login-dark-fallback-1440x900.png`
- `artifacts/phase-12/signup-light-fallback-390x844.png`
- `artifacts/phase-12/login-dark-reduced-motion-1440x900.png`
- `artifacts/phase-12/signup-dark-otp-1440x900.png`
- `artifacts/phase-12/forgot-light-verify-1440x900.png`

Diagnostics: `artifacts/phase-12/auth-diagnostics.json`, `interaction-results.json`, `forgot-results.json`.

---

## 8. Test, lint and build results

Command run in `client/` unless noted.

| Check | Baseline (`5753cd9`) | Phase 12 | Delta |
| --- | --- | --- | --- |
| `npm run lint` | 6 errors (unused vars in `Signup.jsx`) + 1 warning (`Admin/ListShows.jsx`) | **0 errors**, 1 pre-existing warning | ✅ 6 errors removed |
| Full `npm test -- --run` | 166 passed / 6 failed (`EmailOtpAuth.test.jsx`) | **172 passed / 0 failed**, 24/24 files | ✅ 6 failures fixed |
| Auth-focused tests | 12/12 auth tests; 6 OTP failures | **41/41** across `EmailOtpAuth`, `ResponsiveAuth`, `AuthExperience`, `Theme`, `Layout` | ✅ |
| `npm run build` | Passes | **Passes** (`✓ built in 16.39s`) | ✅ unchanged |

### Why the 6 previously failing tests now pass

Commit `5753cd9` had removed the rendered email-verification step while leaving the verification handlers/state in `Signup.jsx`. Phase 12 restored that step’s presentation and wired it back to the **existing** `handleVerify`, `handleResend`, `handleUseDifferentEmail`, OTP state and cooldown logic. No verification logic, API endpoint, payload, redirect or test was modified.

This also cleared the six pre-existing lint errors caused by the now-unused verification variables.

---

## 9. Remaining issues / notes

1. **Signup vertical scroll on short viewports.** At 1366×768 and 1024×768 the signup card is taller than the remaining viewport (≈754 px and ≈737 px respectively), so the bottom social row/footer requires a short scroll. Fields and the primary CTA remain visible. Login fits without scrolling at these sizes.
2. **Large desktop breathing room.** At 1920×1080 the two cards stretch to the taller panel height, so the shorter login form has generous vertical whitespace. This is intentional to keep both columns aligned and premium rather than leaving mismatched card bottoms.
3. **Social providers remain disabled placeholders.** Google/Apple are shown as existing but disabled because no OAuth backend is configured; no fake flow was added.
4. **Lazy artwork timing.** Inactive slides/thumbnails load lazily; on a very cold cache the screen may show the fallback frame for a moment before real artwork arrives. The first backdrop is eager/high priority, and thumbnails are eager in the final build.
5. **No real trailer embed** by design, because the existing trailer URLs are unrelated external links.
6. `artifacts/` is intentionally left untracked and excluded from any future commit unless requested.

---

## 10. Approval gate

Per instructions, **nothing has been committed or pushed** and the app has not been deployed.

Awaiting explicit approval to:

1. Commit the Phase 12 changes (including the restored OTP verification UI and ForgotPassword restyle).
2. Push to `origin/main`.

Suggested commit message:

```text
feat: redesign CinePass auth with cinematic login and signup
```
