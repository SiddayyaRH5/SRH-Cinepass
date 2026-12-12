# Phase 11 — Auth Layout Fix Report

Status: **fixed and verified in a real browser** (headless Chrome via CDP).
Changes are intentionally left **uncommitted** for review. No auth API, OTP,
password, role, social-login, booking or payment code was modified.

---

## 1. Root cause

The desktop Login/Signup shell was rendering **two nested `.cine-auth-layout`
grids**.

- `AuthExperience.jsx` rendered the real two-column `<main>` (brand + form).
- `AuthBrandPanel.jsx` *also* default-exported a component named
  `AuthExperience` that returned a second `<main className="cine-auth-layout">`
  containing a brand panel **and an empty `<section data-testid="auth-form-card">`**.
- `AuthExperience.jsx` imported that default from `AuthBrandPanel.jsx`, so the
  page became:

```
main.cine-auth-layout          (outer grid, 2 columns)
├── <nested AuthExperience>    (inner grid, 2 columns)
│   ├── brand panel .......... 267px  ← squeezed
│   └── empty form card ...... 254px  ← the “empty middle column”
└── real form card ........... 631px  ← pushed to x≈769
```

Effects measured at 1440×900 **before** the fix:

| Metric | Before |
| --- | --- |
| `.cine-auth-layout` mains | **2** |
| Brand panel width | **267 px** (narrow strip) |
| Empty form card | **254 px** |
| Real form left offset | **x ≈ 769** (0.53 of viewport) |
| Page height | **≈ 1677 px** (brand column wrapped very tall) |
| Light mode | Dark cinema backdrop gradient kept behind white cards |

The narrow strip + empty column + far-right form were all a consequence of the
nested grid, not of spacing values.

---

## 2. What was changed

| File | Change |
| --- | --- |
| `client/src/components/AuthBrandPanel.jsx` | Removed the duplicate `AuthExperience` default export. The file now exports **only** `AuthBrandPanel`. This is the actual root-cause fix. |
| `client/src/components/AuthExperience.jsx` | Single two-column grid, exactly two children. Gaps reduced `lg:gap-8 xl:gap-10`, switched to `lg:items-start`. Form content wrapped in `mx-auto w-full max-w-[480px]`. |
| `client/src/components/AuthLayout.jsx` | Inline dark backdrop replaced with theme-aware `.cine-auth-backdrop`. |
| `client/src/index.css` | Added `.cine-auth-backdrop` + light-mode overrides for panel/form/social buttons. `.cine-auth-column` uses `align-self: start` at `lg` so short forms are not stretched into tall empty cards. Showcase title sizing and 3-card behaviour. |
| `client/src/components/AuthMovieShowcase.jsx` | 3 curated trending movies, `grid-cols-2 sm:grid-cols-3`, consistent `aspect-[2/3]` skeletons. |
| `client/src/pages/Login.jsx` | Added `Member access` eyebrow, `Welcome back` heading and subtitle above the form. Promo headline now `Your movie journey starts here.` |
| `client/src/pages/Signup.jsx` | Heading normalized to `Create your account`, spacing fixed. Footer now always links to `/login` with `Sign in` (previously linked to `/signup` when not verifying). No validation/OTP logic touched. |

The test-asserted class
`lg:grid-cols-[minmax(0,1fr)_minmax(0,0.95fr)]` was intentionally kept
(≈51/49, within the requested 50/50 tolerance). Tests were **not** edited.

---

## 3. Verified layout after the fix

Measured in Chrome at every required viewport, dark **and** light.
Raw data: `artifacts/phase-11/auth-layout-diagnostics.json` (28 runs = 7 sizes × 2 pages × 2 themes).

| Viewport | Grid | Children | Columns (brand / form) | Form inner | Showcase cards | H-overflow |
| --- | --- | --- | --- | --- | --- | --- |
| 1920×1080 | 1 | 2 | 677 / 643 | 480 | 3 × 190px | no |
| 1440×900 | 1 | 2 | 677 / 643 | 480 | 3 × 190px | no |
| 1366×768 | 1 | 2 | 639 / 607 | 480 | 3 × 178px | no |
| 1024×768 | 1 | 2 | 476 / 452 | 378 | 3 × 126px | no |
| 768×1024 | 1 (stacked) | 2 | 720 full | 480 | 3 × 199px | no |
| 390×844 | 1 (stacked) | 2 | 358 full | 316 | 2 posters | no |
| 360×800 | 1 (stacked) | 2 | 328 full | 286 | 2 posters | no |

- Exactly **one** `.cine-auth-layout` and **two** grid children at every size.
- **Zero** `auth-form-card` empties (`emptyFormCards: 0`).
- Brand and form widths stay within ~5% of an even split on desktop; no empty
  third column.
- Form content is centered and capped at 480 px (378 px at 1024 because the
  column itself is narrower).
- `scrollWidth === clientWidth` at all 28 runs → **no horizontal scroll**.
- Showcase posters share identical width/height at each breakpoint, full 2:3
  posters, no clipping or squeezed titles.

---

## 4. Screenshots

All images are in `artifacts/phase-11/` (before-fix evidence in
`artifacts/phase-11-before/`).

### Before (broken)
- `artifacts/phase-11-before/login-dark-before-1440x900.png`
- `artifacts/phase-11-before/login-light-before-1440x900.png`
- `artifacts/phase-11-before/signup-dark-before-1440x900.png`
- `artifacts/phase-11-before/signup-light-before-1440x900.png`

### After — desktop
| Login | Signup |
| --- | --- |
| `login-dark-1920x1080.png` | `signup-dark-1920x1080.png` |
| `login-light-1920x1080.png` | `signup-light-1920x1080.png` |
| `login-dark-1440x900.png` | `signup-dark-1440x900.png` |
| `login-light-1440x900.png` | `signup-light-1440x900.png` |
| `login-dark-1366x768.png` | `signup-dark-1366x768.png` |
| `login-light-1366x768.png` | `signup-light-1366x768.png` |
| `login-dark-1024x768.png` | `signup-dark-1024x768.png` |
| `login-light-1024x768.png` | `signup-light-1024x768.png` |

### After — tablet / mobile
`*-dark-768x1024.png`, `*-light-768x1024.png`,
`*-dark-390x844.png`, `*-light-390x844.png`,
`*-dark-360x800.png`, `*-light-360x800.png`
plus form-level mobile captures `*-dark-form-390x844.png`,
`*-light-form-390x844.png` for both pages.

### Feature sections
`login-dark-features-1440x900.png`, `login-light-features-1440x900.png`,
`signup-dark-features-1440x900.png`, `signup-light-features-1440x900.png`.

---

## 5. Dark / light theme verification

- **Dark**: navy shell, cyan/royal accents, white type, glass cards, dark
  cinema backdrop. Headings computed `rgb(255,255,255)`.
- **Light**: backdrop swaps to a pale gradient over the same cinema artwork;
  panel `rgba(255,255,255,.78)`, form `rgba(255,255,255,.94)`; headings
  computed `rgb(11,23,36)`; social buttons and borders remapped.
- Theme toggle persists through reload: `localStorage["cinepass-theme"]`
  flips `dark → light` and stays `light` after refresh.
- Artwork/posters are unchanged; only surfaces and tints differ.

---

## 6. Functional verification (browser)

| Check | Result |
| --- | --- |
| Login heading | `Welcome back` |
| Login email / password present | yes |
| Password show/hide toggle | `password → text`, aria-label → `Hide password` |
| Forgot password link | `/forgot-password` |
| Login → Signup link | `/signup` |
| Signup heading | `Create your account` |
| Role switch Movie User ⇄ Theatre Owner | `aria-pressed` and “Selected account” both update |
| Signup password toggle | works |
| Signup → Login footer | `/login`, label `Sign in` |
| Empty login submit | stays on `/login`, shows “Please enter your email” |
| Empty signup submit | stays on `/signup`, inline validation shown |
| Showcase movie links | valid `/movie/:id` links |
| Console errors during flows | none |
| Google / Apple buttons | unchanged, still disabled as before |

---

## 7. Build, lint and tests

| Command | Result |
| --- | --- |
| `npx vitest run src/test/AuthExperience.test.jsx src/test/ResponsiveAuth.test.jsx` | **2 files, 12/12 passed** |
| `npm test` | **23 files passed, 1 failed (EmailOtpAuth); 166 passed / 6 failed / 172 total** — identical to the pre-existing baseline; no new failures |
| `npm run lint` | **6 errors + 1 warning**, all pre-existing (`Signup.jsx` unused vars: `resending`, `notice`, `expiryMinutes`, `handleVerify`, `handleResend`, `handleUseDifferentEmail`; warning in `Admin/ListShows.jsx`). **No new lint issues.** |
| `npm run build` | **✓ 1837 modules transformed, built in 18.60s**, exit 0 |

Per scope, `EmailOtpAuth.test.jsx` and its 6 pre-existing failures were not
touched or investigated.

---

## 8. Remaining issues / notes

1. **Pre-existing lint debt** in `Signup.jsx` (unused OTP-related variables) and
   the `Admin/ListShows.jsx` hook warning. Left as-is to avoid touching OTP
   behaviour; they are unrelated to the layout fix.
2. **Pre-existing `EmailOtpAuth` test failures** (6) remain; baseline unchanged.
3. At **360 px** the global navbar’s `Sign in` button label wraps onto two
   lines (`Sign` / `in`). This is shared navigation outside the auth layout and
   predates this fix; it does not cause horizontal overflow. Not changed here.
4. Google button keeps its multi-colour gradient and both social buttons stay
   disabled (existing product behaviour), so they appear muted at 48% opacity.

---

## 9. Git state

- Modified (uncommitted): 7 files under `client/src/`.
- Untracked: `artifacts/` (screenshots/diagnostics — review only, do not commit).
- **Nothing has been committed or pushed.**
