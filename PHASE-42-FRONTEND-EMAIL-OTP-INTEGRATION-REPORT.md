# PHASE-42 - FRONTEND EMAIL OTP INTEGRATION REPORT

**Date:** 2026-12-08
**Repository:** `SRH-Cinepass`
**Branch:** `main`
**HEAD:** `498997e` (`fix(client): clear stale session on authenticated 401`)
**Phase:** Frontend-only integration of the Phase 41 backend email OTP work
**Overall status:** **PASS WITH DOCUMENTED BACKEND-CONTRACT LIMITATIONS**

Registration now collects an emailed six-digit code before any authenticated session is created. Forgotten-password recovery now uses the backend's generic email-request and OTP-plus-new-password verification sequence. Normal login remains OTP-free and unchanged.

The complete frontend suite, lint, production build and whitespace checks passed locally. No backend, database, migration, production configuration, deployment or repository-history operation was performed.

---

## 1. Initial repository state

The working tree was already dirty before this phase started:

- Phase 41 backend email OTP changes were present and uncommitted.
- Earlier retention-backfill work was present and uncommitted.
- Many `PHASE-*` reports, SQL inspection files, backend logs and other artifacts were already untracked.
- Three frontend files were already modified by the retention work and not by Phase 3:
  - `client/src/lib/api.js`
  - `client/src/pages/Admin/Automation.jsx`
  - `client/src/test/Automation.test.jsx`

No reset, clean, checkout, stash or commit was performed. The existing dirty state and all untracked files were preserved.

Phase 3 changed only the frontend authentication files listed in section 3.

---

## 2. Phase 41 API contracts inspected

The following backend files were read before implementation:

- `AuthOtpController.java`
- `EmailOtpService.java`
- `AuthService.java`
- `OtpException.java`
- `SecurityConfig.java`
- `SignupRequest.java`
- `VerifyOtpRequest.java`
- `PasswordResetVerifyRequest.java`
- `EmailRequest.java`
- `RegistrationOtpResponse.java`
- `ApiMessageResponse.java`
- `LoginResponse.java`
- `PHASE-41-EMAIL-OTP-VERIFICATION-REPORT.md`

### Actual public endpoints

| Method | Path | Request body | Success response |
|---|---|---|---|
| `POST` | `/api/auth/signup` | `{name,email,password,role}` | `200` `{message,email,challengeId,expiresInSeconds,resendAfterSeconds}` |
| `POST` | `/api/auth/signup/verify` | `{email,challengeId?,otp}` | `200` `{token,id,name,email,role}` |
| `POST` | `/api/auth/signup/resend` | `{email}` | `200` `{message}`; intentionally generic |
| `POST` | `/api/auth/password-reset/request` | `{email}` | `200` `{message}`; intentionally generic |
| `POST` | `/api/auth/password-reset/verify` | `{email,otp,newPassword}` | `200` `{message}`; no session |

`POST /api/auth/login` remains unchanged and does not call any OTP service.

### Error format and statuses

Controlled OTP failures use:

```json
{ "message": "safe user-facing text" }
```

Observed statuses in the backend implementation:

- `400` for signup validation, existing account, invalid/reset code, short password.
- `409` for the registration race where the email becomes an account before verification commits.
- `429` for the controller-level action rate limiter and the database cooldown/hourly quota on registration initiation.
- `503` when registration email delivery fails.
- Resend and reset initiation return `200` with a generic message even when no challenge exists, the cooldown is active or the hourly quota is exhausted.

### Important contract findings

1. **There is no separate recovery resend endpoint.** The Phase 41 report describes resend capability for recovery, but the actual backend exposes only `POST /api/auth/password-reset/request`. Phase 3 uses that endpoint again for recovery resend. No path or payload was invented.
2. **Password-reset verification has no `challengeId`.** Its actual payload is `{email,otp,newPassword}`.
3. **Invalid, expired and attempt-locked verification codes all return the same `400` message:** `"Invalid or expired verification code"`. The frontend cannot distinguish those cases from the response, so it shows the backend message plus guidance to request a new code.
4. **Registration verification accepts an optional `challengeId`.** The frontend sends the returned id when available.
5. **Service-level resend/quota failures are silent by design.** Only the controller-level rate limiter produces an observable `429` on resend/initiation.
6. The five routes above are explicitly `permitAll` in `SecurityConfig`. No frontend OTP route required a security change.

No report-versus-implementation discrepancy blocked the implementation.

---

## 3. Frontend files changed

### Modified

| File | Change |
|---|---|
| `client/src/App.jsx` | Lazy-loaded `ForgotPassword` and added the `/forgot-password` auth route. |
| `client/src/pages/Login.jsx` | Added a `Forgot password?` link beside the password field. Normal login logic untouched. |
| `client/src/pages/Signup.jsx` | Converted signup into a details step followed by an email OTP verification step. |

### Added

| File | Purpose |
|---|---|
| `client/src/pages/ForgotPassword.jsx` | Generic recovery request, OTP entry, new password and confirmation. |
| `client/src/components/OtpInput.jsx` | Accessible six-box OTP input with paste and keyboard support. |
| `client/src/lib/otp.js` | OTP length, empty-state and completeness helpers. |
| `client/src/lib/useResendCooldown.js` | Deadline-based 60-second resend countdown. |
| `client/src/test/EmailOtpAuth.test.jsx` | Registration, recovery, regression and countdown tests. |

No other Phase 3 file was changed. In particular, `client/src/lib/api.js`, the retention admin screens and the retention tests were left exactly as they were.

---

## 4. Registration OTP implementation

### Details step

The existing registration form, role cards, validation and styling are preserved. On submit:

1. Existing client validation runs: name required, email required, password at least six characters.
2. The email is trimmed and lower-cased.
3. A POST is sent to `/api/auth/signup` with:

```json
{
  "name": "Test User",
  "email": "user@example.com",
  "password": "secret123",
  "role": "USER"
}
```

4. The response is treated as a challenge only. A missing `email` or `challengeId` is rejected as an invalid server response.
5. The screen switches to the OTP step and starts the server-provided resend cooldown.
6. **No token or user is written to storage at this point.**

### OTP step

- Shows the destination email as escaped React text with `break-all` wrapping.
- Shows the server-provided expiry window.
- Renders six labelled digit inputs.
- Supports typing, paste of a full or partial code, arrow-key navigation and backspace.
- Accepts only digits.
- Disables inputs and submit while a request is in progress.
- Uses a synchronous ref lock in addition to disabled controls to prevent duplicate submissions.
- On submit, sends:

```json
{
  "email": "user@example.com",
  "otp": "123456",
  "challengeId": "challenge-1"
}
```

`challengeId` is omitted if it is unavailable.

On success:

1. Requires `response.token`.
2. Calls the existing `useAuth().login(...)`.
3. The existing `AuthContext` stores the token/user under the existing keys:
   - `cinepassToken`
   - `cinepassUser`
4. Clears the password and OTP state.
5. Shows a welcome toast and navigates to `/` with `replace: true`.

On error:

- Displays the safe backend `message` in a `role="alert"` panel.
- Adds guidance that an expired or attempt-limited code requires a new code.
- Clears the OTP only when the error is a verification-code failure, not for network or rate-limit errors.

### Resend

- Calls `POST /api/auth/signup/resend` with `{email}`.
- The resend button is disabled for the server-provided `resendAfterSeconds` value (60 seconds in the backend contract).
- The UI countdown is convenience only; backend cooldown, quota and attempt limits remain authoritative.
- The backend's generic response is displayed.
- A `429` from the action limiter is displayed as an error and the countdown is restarted.
- The previous code is replaced by the backend; the OTP input is cleared.

### No early session

There is no call to `login`, no token write and no authenticated route navigation before `/api/auth/signup/verify` succeeds.

---

## 5. Forgot-password implementation

The new `/forgot-password` route is wrapped in the existing `AuthLayout`.

### Request step

- Collects the email and sends `POST /api/auth/password-reset/request` with `{email}`.
- Always advances to the OTP step after a successful HTTP response.
- Displays the backend's generic message:

```text
If an account exists for that email, a verification code has been sent.
```

- The UI never says whether the address exists, is unknown, is rate-limited by the service layer, or has no challenge.
- A visible `429` from the controller limiter or a network failure stays on the request step and shows the safe error.

### OTP and new-password step

- Shows the recovery email in escaped text.
- Shows the generic notice returned by the backend.
- Provides the six-digit OTP input.
- Collects:
  - new password
  - confirmation password
- Enforces the existing minimum of six characters.
- Enforces an exact confirmation match.
- Disables inputs and the submit button while requests are in progress.
- Uses a synchronous ref lock to prevent duplicate requests.
- On submit, sends the exact backend contract:

```json
{
  "email": "user@example.com",
  "otp": "654321",
  "newPassword": "new-secret-123"
}
```

On success:

- Clears OTP and password state.
- Shows the backend success message.
- Navigates to `/login` with `replace: true`.
- Does **not** call `login` and does **not** store a token, because the backend returns no session after a reset.

### Recovery resend

- Reuses `POST /api/auth/password-reset/request` with `{email}`, because no dedicated resend endpoint exists.
- Enforces a 60-second client countdown.
- Displays the same generic response.
- Handles a visible `429` and restarts the countdown.

### Sensitive-state clearing

- OTP and both password fields are held only in React state.
- They are cleared on back navigation, on successful reset and on component unmount.
- They are never written to `localStorage`, `sessionStorage`, cookies, URLs or logs.

---

## 6. Security considerations

- **No authenticated session before registration verification.** The challenge response is not treated as a login response.
- **No OTP storage.** OTP digits exist only in React state and are sent only to the verification endpoint.
- **No password storage.** New passwords exist only in React state and the request body.
- **No sensitive logging.** Phase 3 adds no `console.log`, telemetry or error-reporting call containing OTPs, passwords or tokens.
- **Safe error display.** Only backend `message` text or fixed fallback copy is shown. No stack traces or SMTP/internal details are exposed.
- **No account enumeration.** Recovery initiation always advances with the same generic copy for every `200` response.
- **No auth bypass.** Normal login is unchanged; no OTP step was added to it.
- **Existing JWT handling preserved.** `apiFetch`, `AuthContext`, token keys, protected routes, role gates and logout behavior were not modified.
- **No new dependency.** Reuses React, React Router, existing icons and existing toast handling.
- **Backend remains authoritative.** The client countdown does not replace server cooldown, quota, expiry or attempt enforcement.
- **Duplicate protection.** Both disabled controls and synchronous ref locks are used.

---

## 7. Tests added

New file: `client/src/test/EmailOtpAuth.test.jsx`.

`apiFetch` is mocked for every test. No real HTTP request, SMTP connection or OTP email occurs.

### Registration coverage

- Exact signup challenge request payload, including e-mail normalization.
- OTP screen displayed after the challenge.
- Destination email displayed.
- No token/user/local storage before verification.
- Successful verification stores the existing `cinepassToken` and `cinepassUser` keys.
- Exact verification payload including `challengeId`.
- Invalid, expired or locked code displays the backend's generic message and guidance.
- Duplicate signup submission prevented.
- Duplicate verification submission prevented.
- Successful authentication after verification and redirect home.
- Resend calls `/api/auth/signup/resend` with the correct email.
- Server-provided resend countdown is honoured.
- Resend `429` is surfaced without leaving the OTP step.
- `THEATRE_OWNER` signup still sends the correct role.

### Forgot-password coverage

- Generic recovery initiation response.
- No account-existence wording in the UI.
- Correct request payload with normalized email.
- Successful OTP + new-password verification payload.
- Redirect to login without authenticating or storing a token.
- Password confirmation mismatch blocks the verify request.
- Invalid or expired reset code displays the safe backend message.
- Recovery resend reuses `/api/auth/password-reset/request` after the 60-second countdown.
- Recovery initiation `429` is surfaced.
- Duplicate recovery request prevented.
- Sensitive fields cleared on success.

### Regression coverage

- Normal login calls only `/api/auth/login`, never an OTP endpoint.
- Login still stores the existing token/user keys.
- The new forgot-password link points to `/forgot-password`.
- OAuth completion still exchanges the token for `/api/auth/me`, stores the existing session and navigates home.
- Existing route/auth-layout, responsive-auth and other frontend suites continue to pass.

### Countdown coverage

- The shared cooldown hook starts at 60 seconds and reaches zero.
- The component tests verify both the disabled countdown state and the re-enabled resend action.

---

## 8. Exact test results

### Targeted OTP suite

Command, run from `client/`:

```text
npx vitest run src/test/EmailOtpAuth.test.jsx
```

Result:

```text
Test Files  1 passed (1)
Tests       18 passed (18)
Duration    32.24s
```

Exit code: `0`.

### Complete frontend suite

Command, run from `client/`:

```text
npm test
```

Result:

```text
Test Files  22 passed (22)
Tests       157 passed (157)
Duration    49.31s
```

Exit code: `0`. No test failures were reported.

---

## 9. Lint results

Command, run from `client/`:

```text
npm run lint
```

Result:

```text
✖ 1 problem (0 errors, 1 warning)
```

Exit code: `0`.

The sole warning is pre-existing and unrelated:

```text
client/src/pages/Admin/ListShows.jsx
102:6  warning  React Hook React.useEffect has a missing dependency: 'loadShows'
```

No Phase 3 file produced a lint error or warning. No unused imports, unused variables or unresolved modules were reported in the Phase 3 files.

---

## 10. Production build results

Command, run from `client/`:

```text
npm run build
```

Result:

```text
✓ built in 9.38s
```

Exit code: `0`.

The build emitted separate lazy chunks for both new screens, including:

```text
assets/ForgotPassword-awotiYrA.js
assets/Signup-DHF5npBc.js
```

No broken imports, unresolved modules or build errors were reported.

---

## 11. `git diff --check` result

Command, run from the repository root:

```text
git diff --check
```

Exit code: `0`. Git emitted only the expected Windows LF-to-CRLF normalization warnings. There were no whitespace errors.

Because `git diff --check` does not inspect untracked files, the new Phase 3 files were also scanned directly:

```text
No trailing whitespace in Phase 3 files
```

---

## 12. Known limitations and outstanding issues

1. **No dedicated recovery resend endpoint exists.** Recovery resend uses `/api/auth/password-reset/request` again, matching the actual Phase 41 backend.
2. **The backend collapses invalid, expired and attempt-locked OTP codes into one `400` response.** The UI displays that common message and advises requesting a new code; it cannot truthfully label the exact failure reason.
3. **Service-level resend quotas/cooldowns are intentionally silent.** Registration/reset initiation returns a generic `200` in those cases. The UI enforces its own 60-second countdown and handles observable controller-level `429` responses, but cannot display a quota-exhausted message the backend deliberately hides.
4. **In-progress OTP state is not persisted across a page reload.** OTP, email challenge state and passwords remain in React state only. A reload restarts the flow. This is intentional: no sensitive flow data is written to browser storage.
5. **Frontend tests use mocked networking.** No live backend was started, no real OTP email was sent and no end-to-end browser test against a running API/SMTP stack was performed. Live SMTP behavior remains the Phase 41 limitation.
6. **No TypeScript check applies.** This client is a JavaScript/JSX Vite project.
7. **No visual regression tool was run.** Responsive layout and design-system consistency rely on the existing shared components, utility classes, lint, build and component tests.
8. **One pre-existing lint warning remains** in `client/src/pages/Admin/ListShows.jsx`; it was not introduced or modified by Phase 3.

---

## 13. Repository-boundary confirmation

Confirmed not performed by Phase 3:

- No backend source change.
- No database or schema change.
- No migration added, edited or applied by Phase 3. The pre-existing Phase 41 migration `018` remains unapplied.
- No production database connection or query.
- No production SMTP credential or environment change.
- No Vercel/Render deployment.
- No change to retention implementation.
- No deletion or modification of existing `PHASE-*` reports.
- No change to booking, payment, theatre, movie, show, seat, ticket, QR or admin functionality.
- No change to existing authentication context, token keys, JWT handling, protected routes, roles, OAuth flow, logout or navigation behavior.
- No new dependency.

Preserved:

- All prior Phase 41 backend changes.
- All prior retention-backfill changes.
- All existing untracked reports, SQL inspection files and logs.
- The pre-existing modified client files owned by retention work.

---

## 14. Commit and push confirmation

No commit was created.

No push was performed.

No branch, tag, stash or remote state was changed.

The working tree remains dirty with the Phase 42 frontend changes plus all previously existing Phase 41 and retention work, exactly as required.

---

## 15. Requirement checklist

| Requirement | Status |
|---|---|
| Registration OTP challenge with no early session | PASS |
| OTP screen with destination email and six-digit input | PASS |
| Registration verification uses actual endpoint/payload | PASS |
| Session stored only after verification | PASS |
| Resend with 60-second countdown and actual contract | PASS |
| Invalid/expired/attempt-limited messages handled | PASS, with backend's shared generic message |
| Generic forgot-password initiation | PASS |
| Recovery OTP plus new password and confirmation | PASS |
| Recovery resend through actual supported endpoint | PASS, reusing request endpoint |
| No OTP/password browser storage | PASS |
| Duplicate-submission prevention | PASS |
| Existing login remains OTP-free | PASS |
| OAuth and token storage preserved | PASS |
| Responsive, accessible, design-system-consistent UI | PASS |
| Frontend tests added | PASS: 18 targeted, 157 total |
| Lint | PASS: 0 errors, 1 pre-existing warning |
| Production build | PASS |
| `git diff --check` | PASS |
| Backend/database/migration/production untouched | CONFIRMED |
| No commit or push | CONFIRMED |
