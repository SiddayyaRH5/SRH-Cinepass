import React from "react";

import { Link, useNavigate } from "react-router-dom";

import {
  ArrowLeft,
  ArrowRight,
  Eye,
  EyeOff,
  KeyRound,
  Lock,
  Mail,
  ShieldCheck,
} from "lucide-react";

import toast from "react-hot-toast";

import { apiFetch } from "../lib/api";
import AuthExperience from "../components/AuthExperience";
import OtpInput from "../components/OtpInput";
import { createEmptyOtp, isCompleteOtp, otpCode } from "../lib/otp";
import useResendCooldown from "../lib/useResendCooldown";

const SLIDES = [
  "Forgot your password?",
  "Recover your account securely.",
  "Get back to movie night.",
];

const GENERIC_RESET_MESSAGE =
  "If an account exists for that email, a verification code has been sent.";

const RESEND_COOLDOWN_SECONDS = 60;

export default function ForgotPassword() {
  const navigate = useNavigate();

  const [step, setStep] = React.useState("request");
  const [email, setEmail] = React.useState("");
  const [requestedEmail, setRequestedEmail] = React.useState("");
  const [otpDigits, setOtpDigits] = React.useState(createEmptyOtp);
  const [newPassword, setNewPassword] = React.useState("");
  const [confirmPassword, setConfirmPassword] = React.useState("");
  const [showPassword, setShowPassword] = React.useState(false);
  const [showConfirmPassword, setShowConfirmPassword] =
    React.useState(false);
  const [submitting, setSubmitting] = React.useState(false);
  const [resending, setResending] = React.useState(false);
  const [error, setError] = React.useState("");
  const [notice, setNotice] = React.useState("");

  const submitLock = React.useRef(false);
  const resendLock = React.useRef(false);

  const {
    secondsLeft,
    start: startCooldown,
    clear: clearCooldown,
  } = useResendCooldown();

  const clearSensitiveState = () => {
    setOtpDigits(createEmptyOtp());
    setNewPassword("");
    setConfirmPassword("");
    setShowPassword(false);
    setShowConfirmPassword(false);
  };

  const handleRequest = async (event) => {
    event.preventDefault();

    if (submitLock.current) {
      return;
    }

    if (!email.trim()) {
      setError("Please enter your email");
      return;
    }

    const normalizedEmail = email.trim().toLowerCase();

    submitLock.current = true;
    setSubmitting(true);
    setError("");
    setNotice("");
    clearSensitiveState();

    try {
      const response = await apiFetch(
        "/api/auth/password-reset/request",
        {
          method: "POST",
          body: JSON.stringify({ email: normalizedEmail }),
        }
      );

      // The response is intentionally identical for known and unknown
      // addresses, so the UI always advances with the same generic copy.
      setRequestedEmail(normalizedEmail);
      setNotice(response?.message || GENERIC_RESET_MESSAGE);
      setStep("verify");
      startCooldown(RESEND_COOLDOWN_SECONDS);
    } catch (requestError) {
      setError(
        requestError?.message ||
          "Unable to send a recovery request. Please try again."
      );
    } finally {
      submitLock.current = false;
      setSubmitting(false);
    }
  };

  const handleReset = async (event) => {
    event.preventDefault();

    if (submitLock.current) {
      return;
    }

    if (!isCompleteOtp(otpDigits)) {
      setError("Enter the 6-digit verification code.");
      return;
    }

    if (newPassword.length < 6) {
      setError("Password must contain at least 6 characters");
      return;
    }

    if (newPassword !== confirmPassword) {
      setError("Passwords do not match");
      return;
    }

    submitLock.current = true;
    setSubmitting(true);
    setError("");

    try {
      const response = await apiFetch(
        "/api/auth/password-reset/verify",
        {
          method: "POST",
          body: JSON.stringify({
            email: requestedEmail,
            otp: otpCode(otpDigits),
            newPassword,
          }),
        }
      );

      clearSensitiveState();
      setNotice("");
      setRequestedEmail("");
      setEmail("");

      toast.success(
        response?.message ||
          "Password updated. Please sign in with your new password."
      );

      // The backend deliberately returns no session after a reset.
      navigate("/login", { replace: true });
    } catch (requestError) {
      const message =
        requestError?.message ||
        "Unable to reset the password. Please try again.";

      setError(message);

      if (/verification code/i.test(message)) {
        setOtpDigits(createEmptyOtp());
      }
    } finally {
      submitLock.current = false;
      setSubmitting(false);
    }
  };

  const handleResend = async () => {
    if (resendLock.current || secondsLeft > 0) {
      return;
    }

    resendLock.current = true;
    setResending(true);
    setError("");
    setNotice("");

    try {
      const response = await apiFetch(
        "/api/auth/password-reset/request",
        {
          method: "POST",
          body: JSON.stringify({ email: requestedEmail }),
        }
      );

      setNotice(response?.message || GENERIC_RESET_MESSAGE);
      setOtpDigits(createEmptyOtp());
      toast.success(
        "If an account exists, a new verification code has been sent."
      );
    } catch (requestError) {
      setError(
        requestError?.message ||
          "Unable to resend the code. Please try again."
      );
    } finally {
      resendLock.current = false;
      setResending(false);
      startCooldown(RESEND_COOLDOWN_SECONDS);
    }
  };

  const handleUseDifferentEmail = () => {
    setStep("request");
    setRequestedEmail("");
    setError("");
    setNotice("");
    clearSensitiveState();
    clearCooldown();
  };

  if (step === "verify") {
    return (
      <AuthExperience slides={SLIDES}>
        <div className="mb-7" data-testid="reset-otp-step">
          <div className="mb-4 text-[11px] font-semibold uppercase tracking-[0.3em] text-cyan-300">
            Check your email
          </div>

          <h2 className="text-2xl font-semibold leading-tight tracking-[-0.025em] sm:text-3xl xl:text-4xl">
            Reset your password
          </h2>

          <p className="mt-3 text-sm leading-6 text-white/50">
            Enter the six-digit code and choose a new password.
          </p>
        </div>

        {notice && (
          <div
            role="status"
            className="mb-5 rounded-xl border border-cyan-300/20 bg-cyan-300/[.06] px-4 py-3 text-sm leading-6 text-cyan-100"
          >
            {notice}
          </div>
        )}

        <div className="mb-5 flex items-start gap-3 rounded-2xl border border-white/10 bg-white/[.03] px-4 py-3">
          <Mail
            size={18}
            className="mt-0.5 shrink-0 text-cyan-300"
          />

          <div className="min-w-0">
            <p className="text-[10px] uppercase tracking-[0.16em] text-white/35">
              Recovery email
            </p>
            <p
              data-testid="reset-verification-email"
              className="mt-1 break-all text-sm font-medium text-white/85"
            >
              {requestedEmail}
            </p>
          </div>
        </div>

        <form onSubmit={handleReset} className="space-y-4">
          <div>
            <p
              id="reset-otp-hint"
              className="mb-2.5 text-xs font-medium text-white/55"
            >
              Verification code
            </p>

            <OtpInput
              value={otpDigits}
              onChange={(digits) => {
                setOtpDigits(digits);
                setError("");
              }}
              disabled={submitting || resending}
              autoFocus
              describedBy="reset-otp-hint"
            />

            <p className="mt-2.5 text-xs leading-5 text-white/40">
              The code expires after 5 minutes. After five incorrect
              attempts, request a new code.
            </p>
          </div>

          <div>
            <label
              htmlFor="reset-password"
              className="mb-2 block text-xs font-medium text-white/50"
            >
              New password
            </label>
            <div className="relative">
              <Lock
                size={17}
                className="pointer-events-none absolute left-4 top-1/2 -translate-y-1/2 text-cyan-300/70"
              />
              <input
                id="reset-password"
                type={showPassword ? "text" : "password"}
                value={newPassword}
                onChange={(e) => {
                  setNewPassword(e.target.value);
                  setError("");
                }}
                placeholder="Minimum 6 characters"
                autoComplete="new-password"
                disabled={submitting || resending}
                className="h-[52px] w-full rounded-xl border border-white/10 bg-white/[.04] pl-11 pr-14 text-base text-white outline-none transition placeholder:text-white/30 focus:border-cyan-300/60 focus:ring-2 focus:ring-cyan-300/15 disabled:opacity-50 sm:text-sm"
              />
              <button
                type="button"
                aria-label={
                  showPassword
                    ? "Hide new password"
                    : "Show new password"
                }
                onClick={() =>
                  setShowPassword((previous) => !previous)
                }
                disabled={submitting || resending}
                className="absolute right-1.5 top-1/2 grid h-11 w-11 -translate-y-1/2 place-items-center rounded-full text-white/55 transition hover:text-cyan-200 focus-visible:outline focus-visible:outline-2 focus-visible:outline-cyan-300 disabled:opacity-50"
              >
                {showPassword ? (
                  <EyeOff size={17} />
                ) : (
                  <Eye size={17} />
                )}
              </button>
            </div>
          </div>

          <div>
            <label
              htmlFor="reset-password-confirm"
              className="mb-2 block text-xs font-medium text-white/50"
            >
              Confirm new password
            </label>
            <div className="relative">
              <Lock
                size={17}
                className="pointer-events-none absolute left-4 top-1/2 -translate-y-1/2 text-cyan-300/70"
              />
              <input
                id="reset-password-confirm"
                type={
                  showConfirmPassword ? "text" : "password"
                }
                value={confirmPassword}
                onChange={(e) => {
                  setConfirmPassword(e.target.value);
                  setError("");
                }}
                placeholder="Re-enter the new password"
                autoComplete="new-password"
                disabled={submitting || resending}
                className="h-[52px] w-full rounded-xl border border-white/10 bg-white/[.04] pl-11 pr-14 text-base text-white outline-none transition placeholder:text-white/30 focus:border-cyan-300/60 focus:ring-2 focus:ring-cyan-300/15 disabled:opacity-50 sm:text-sm"
              />
              <button
                type="button"
                aria-label={
                  showConfirmPassword
                    ? "Hide confirmation password"
                    : "Show confirmation password"
                }
                onClick={() =>
                  setShowConfirmPassword(
                    (previous) => !previous
                  )
                }
                disabled={submitting || resending}
                className="absolute right-1.5 top-1/2 grid h-11 w-11 -translate-y-1/2 place-items-center rounded-full text-white/55 transition hover:text-cyan-200 focus-visible:outline focus-visible:outline-2 focus-visible:outline-cyan-300 disabled:opacity-50"
              >
                {showConfirmPassword ? (
                  <EyeOff size={17} />
                ) : (
                  <Eye size={17} />
                )}
              </button>
            </div>
          </div>

          {error && (
            <div
              role="alert"
              className="rounded-xl border border-rose-400/30 bg-rose-400/10 px-4 py-3 text-sm leading-6 text-rose-100"
            >
              {error}
            </div>
          )}

          <button
            type="submit"
            disabled={submitting || resending}
            className="group flex h-[52px] w-full items-center justify-center gap-2 rounded-xl bg-cyan-300 text-sm font-semibold text-[#061014] transition hover:bg-cyan-200 disabled:cursor-wait disabled:opacity-50 sm:h-[54px]"
          >
            {submitting ? (
              <>
                <span
                  className="h-4 w-4 animate-spin rounded-full border-2 border-[#061014]/30 border-t-[#061014]"
                  aria-hidden="true"
                />
                Updating password...
              </>
            ) : (
              <>
                <ShieldCheck size={17} />
                Update password
              </>
            )}
          </button>

          <div className="flex flex-col items-center justify-between gap-3 text-sm text-white/45 sm:flex-row">
            <span>Didn&apos;t receive the code?</span>

            <button
              type="button"
              onClick={handleResend}
              disabled={
                secondsLeft > 0 || resending || submitting
              }
              className="font-medium text-cyan-300 transition hover:text-cyan-200 disabled:cursor-not-allowed disabled:text-white/30"
            >
              {resending
                ? "Sending..."
                : secondsLeft > 0
                  ? `Resend in ${secondsLeft}s`
                  : "Resend code"}
            </button>
          </div>
        </form>

        <div className="mt-7 flex flex-col items-center gap-3 text-center text-sm text-white/45 sm:flex-row sm:justify-between sm:text-left">
          <button
            type="button"
            onClick={handleUseDifferentEmail}
            disabled={submitting}
            className="inline-flex items-center gap-1.5 font-medium text-white/55 transition hover:text-cyan-200 disabled:opacity-50"
          >
            <ArrowLeft size={14} />
            Use a different email
          </button>

          <span>
            Remembered it?
            <Link
              to="/login"
              className="ml-1 text-cyan-300 transition hover:text-cyan-200"
            >
              Sign in
            </Link>
          </span>
        </div>
      </AuthExperience>
    );
  }

  return (
    <AuthExperience slides={SLIDES}>
      <div className="mb-8">
        <div className="mb-4 text-[11px] font-semibold uppercase tracking-[0.3em] text-cyan-300">
          Account recovery
        </div>

        <h2 className="text-2xl font-semibold leading-tight tracking-[-0.025em] sm:text-3xl xl:text-4xl">
          Forgot your password?
        </h2>

        <p className="mt-3 max-w-[420px] text-sm leading-6 text-white/50">
          Enter the email linked to your CinePass account. If an
          account exists, we&apos;ll send a verification code.
        </p>
      </div>

      {error && (
        <div
          role="alert"
          className="mb-5 rounded-xl border border-rose-400/30 bg-rose-400/10 px-4 py-3 text-sm leading-6 text-rose-100"
        >
          {error}
        </div>
      )}

      <form onSubmit={handleRequest} className="space-y-5">
        <div>
          <label
            htmlFor="reset-email"
            className="mb-2.5 flex items-center gap-2 text-xs font-medium text-white/55"
          >
            <Mail size={15} className="text-cyan-300" />
            Email address
          </label>

          <input
            id="reset-email"
            type="email"
            value={email}
            onChange={(e) => {
              setEmail(e.target.value);
              setError("");
            }}
            placeholder="you@example.com"
            autoComplete="email"
            disabled={submitting}
            className="h-[52px] w-full rounded-xl border border-white/10 bg-white/[.04] px-4 text-base text-white outline-none transition placeholder:text-white/30 focus:border-cyan-300/60 focus:ring-2 focus:ring-cyan-300/15 disabled:opacity-50 sm:text-sm"
          />
        </div>

        <button
          type="submit"
          disabled={submitting}
          className="flex h-[52px] w-full items-center justify-center gap-2 rounded-xl bg-cyan-300 text-sm font-semibold text-[#061014] transition hover:bg-cyan-200 disabled:cursor-wait disabled:opacity-50 sm:h-[54px]"
        >
          {submitting ? (
            <>
              <span
                className="h-4 w-4 animate-spin rounded-full border-2 border-[#061014]/30 border-t-[#061014]"
                aria-hidden="true"
              />
              Sending...
            </>
          ) : (
            <>
              <KeyRound size={17} />
              Send verification code
              <ArrowRight size={17} />
            </>
          )}
        </button>
      </form>

      <p className="mt-7 text-center text-sm text-white/45">
        Remembered your password?
        <Link
          to="/login"
          className="ml-1 text-cyan-300 transition hover:text-cyan-200"
        >
          Sign in
        </Link>
      </p>
    </AuthExperience>
  );
}
