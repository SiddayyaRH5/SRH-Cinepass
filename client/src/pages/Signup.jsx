import React from "react";

import { Link, useNavigate } from "react-router-dom";

import {
  ArrowLeft,
  ArrowRight,
  Building2,
  Eye,
  EyeOff,
  Lock,
  Mail,
  ShieldCheck,
  User,
} from "lucide-react";

import toast from "react-hot-toast";

import { apiFetch } from "../lib/api";
import AuthExperience from "../components/AuthExperience";
import OtpInput from "../components/OtpInput";
import { createEmptyOtp, isCompleteOtp, otpCode } from "../lib/otp";
import useResendCooldown from "../lib/useResendCooldown";
import { useAuth } from "../context/AuthContext";

const SLIDES = [
  "Your movie journey starts here.",
  "Discover theatres and exciting shows.",
  "Join CinePass and enjoy movie rewards.",
];

const DEFAULT_EXPIRY_SECONDS = 300;
const RESEND_COOLDOWN_SECONDS = 60;

export default function Signup() {
  const navigate = useNavigate();
  const { login } = useAuth();

  const [step, setStep] = React.useState("details");
  const [role, setRole] = React.useState("USER");
  const [name, setName] = React.useState("");
  const [email, setEmail] = React.useState("");
  const [password, setPassword] = React.useState("");
  const [showPassword, setShowPassword] = React.useState(false);
  const [submitting, setSubmitting] = React.useState(false);
  const [resending, setResending] = React.useState(false);
  const [googleLoading] = React.useState(false);

  const [verificationEmail, setVerificationEmail] = React.useState("");
  const [challengeId, setChallengeId] = React.useState("");
  const [otpDigits, setOtpDigits] = React.useState(createEmptyOtp);
  const [expiresInSeconds, setExpiresInSeconds] = React.useState(
    DEFAULT_EXPIRY_SECONDS
  );
  const [error, setError] = React.useState("");
  const [notice, setNotice] = React.useState("");

  const submitLock = React.useRef(false);
  const resendLock = React.useRef(false);

  const {
    secondsLeft,
    start: startCooldown,
    clear: clearCooldown,
  } = useResendCooldown();

  const disabled = submitting || googleLoading;
  const expiryMinutes = Math.max(
    1,
    Math.round(expiresInSeconds / 60)
  );

  const validateDetails = () => {
    if (!name.trim()) {
      return "Please enter your name";
    }

    if (!email.trim()) {
      return "Please enter your email";
    }

    if (password.length < 6) {
      return "Password must contain at least 6 characters";
    }

    return "";
  };

  const handleSubmit = async (event) => {
    event.preventDefault();

    if (submitLock.current) {
      return;
    }

    const validationError = validateDetails();

    if (validationError) {
      setError(validationError);
      return;
    }

    submitLock.current = true;
    setSubmitting(true);
    setError("");
    setNotice("");

    try {
      const response = await apiFetch("/api/auth/signup", {
        method: "POST",
        body: JSON.stringify({
          name: name.trim(),
          email: email.trim().toLowerCase(),
          password,
          role,
        }),
      });

      if (!response?.email || !response?.challengeId) {
        throw new Error("Invalid server response");
      }

      setVerificationEmail(response.email);
      setChallengeId(response.challengeId);
      setExpiresInSeconds(
        Number(response.expiresInSeconds) > 0
          ? Number(response.expiresInSeconds)
          : DEFAULT_EXPIRY_SECONDS
      );
      setOtpDigits(createEmptyOtp());
      setStep("verify");
      startCooldown(
        Number(response.resendAfterSeconds) > 0
          ? Number(response.resendAfterSeconds)
          : RESEND_COOLDOWN_SECONDS
      );

      toast.success("Verification code sent");
    } catch (requestError) {
      setError(
        requestError?.message || "Unable to create account"
      );
    } finally {
      submitLock.current = false;
      setSubmitting(false);
    }
  };

  const handleVerify = async (event) => {
    event.preventDefault();

    if (submitLock.current) {
      return;
    }

    if (!isCompleteOtp(otpDigits)) {
      setError("Enter the 6-digit verification code.");
      return;
    }

    submitLock.current = true;
    setSubmitting(true);
    setError("");
    setNotice("");

    try {
      const payload = {
        email: verificationEmail,
        otp: otpCode(otpDigits),
      };

      if (challengeId) {
        payload.challengeId = challengeId;
      }

      const response = await apiFetch(
        "/api/auth/signup/verify",
        {
          method: "POST",
          body: JSON.stringify(payload),
        }
      );

      if (!response?.token) {
        throw new Error(
          response?.message || "Verification failed"
        );
      }

      // Authentication starts only here, after the backend has consumed the
      // single-use code. Nothing was stored before this point.
      login({
        token: response.token,
        id: response.id,
        name: response.name,
        email: response.email,
        role: response.role,
      });

      setPassword("");
      setOtpDigits(createEmptyOtp());
      setChallengeId("");

      toast.success(
        `Welcome to CinePass, ${response.name || "movie fan"}!`
      );

      navigate("/", { replace: true });
    } catch (requestError) {
      const message =
        requestError?.message ||
        "Unable to verify the code. Please try again.";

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
        "/api/auth/signup/resend",
        {
          method: "POST",
          body: JSON.stringify({
            email: verificationEmail,
          }),
        }
      );

      setNotice(
        response?.message ||
          "If your registration is still pending, a new code has been sent."
      );
      setOtpDigits(createEmptyOtp());
      toast.success("Verification code resent");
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
    setStep("details");
    setVerificationEmail("");
    setChallengeId("");
    setOtpDigits(createEmptyOtp());
    setExpiresInSeconds(DEFAULT_EXPIRY_SECONDS);
    setError("");
    setNotice("");
    clearCooldown();
  };

  if (step === "verify") {
    return (
      <AuthExperience slides={SLIDES}>
        <div className="mb-7" data-testid="signup-otp-step">
          <div className="mb-4 text-[11px] font-semibold uppercase tracking-[0.3em] text-cyan-300">
            Verify your email
          </div>

          <h2 className="text-2xl font-semibold leading-tight tracking-[-0.025em] sm:text-3xl xl:text-4xl">
            Check your inbox
          </h2>

          <p className="mt-3 text-sm leading-6 text-white/50">
            Enter the six-digit code to finish creating your
            account. Your session starts only after the code is
            verified.
          </p>
        </div>

        <div className="mb-5 flex items-start gap-3 rounded-2xl border border-cyan-300/15 bg-cyan-300/[.04] px-4 py-3">
          <Mail
            size={18}
            className="mt-0.5 shrink-0 text-cyan-300"
          />

          <div className="min-w-0">
            <p className="text-[10px] uppercase tracking-[0.16em] text-white/35">
              Code sent to
            </p>
            <p
              data-testid="signup-verification-email"
              className="mt-1 break-all text-sm font-medium text-cyan-100"
            >
              {verificationEmail}
            </p>
          </div>
        </div>

        <form onSubmit={handleVerify} className="space-y-4">
          <div>
            <p
              id="signup-otp-hint"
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
              describedBy="signup-otp-hint"
            />

            <p className="mt-2.5 text-xs leading-5 text-white/40">
              The code expires in {expiryMinutes}{" "}
              {expiryMinutes === 1 ? "minute" : "minutes"} and
              can be used once.
            </p>
          </div>

          {error && (
            <div
              role="alert"
              className="rounded-xl border border-rose-400/30 bg-rose-400/10 px-4 py-3 text-sm leading-6 text-rose-100"
            >
              <p>{error}</p>
              <p className="mt-1 text-xs leading-5 text-rose-100/70">
                If the code expired or the attempt limit was
                reached, request a new code below.
              </p>
            </div>
          )}

          {notice && (
            <div
              role="status"
              className="rounded-xl border border-cyan-300/20 bg-cyan-300/[.06] px-4 py-3 text-sm leading-6 text-cyan-100"
            >
              {notice}
            </div>
          )}

          <button
            type="submit"
            disabled={submitting || resending}
            className="group flex h-[52px] w-full items-center justify-center gap-2 rounded-xl cine-button-primary text-sm font-semibold text-[#061014] transition hover:bg-cyan-200 disabled:cursor-wait disabled:opacity-50 sm:h-[54px]"
          >
            {submitting ? (
              <>
                <span
                  className="h-4 w-4 animate-spin rounded-full border-2 border-[#061014]/30 border-t-[#061014]"
                  aria-hidden="true"
                />
                Verifying...
              </>
            ) : (
              <>
                <ShieldCheck size={17} />
                Verify email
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
            Already verified?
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
      <div className="mb-7">
        <div className="mb-4 text-[11px] font-semibold uppercase tracking-[0.3em] text-cyan-300">
          Join CinePass
        </div>

        <h2 className="text-2xl font-semibold leading-tight tracking-[-0.025em] sm:text-3xl xl:text-4xl">
          Create your account
        </h2>

        <p className="mt-3 text-sm leading-6 text-white/50">
          Choose how you want to join, then create your account in
          seconds.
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

      <div className="mb-6">
        <p className="mb-3 text-[11px] font-medium uppercase tracking-[0.16em] text-white/40">
          I want to join as
        </p>

        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <button
            type="button"
            onClick={() => setRole("USER")}
            disabled={disabled}
            aria-pressed={role === "USER"}
            className={`rounded-2xl border p-4 text-left transition-all disabled:opacity-50 ${
              role === "USER"
                ? "border-cyan-300/40 bg-cyan-300/10 shadow-[0_0_30px_rgba(34,211,238,.06)]"
                : "border-white/10 bg-white/[.025] hover:border-white/20 hover:bg-white/[.04]"
            }`}
          >
            <span
              className={`mb-3 grid h-10 w-10 place-items-center rounded-xl ${
                role === "USER"
                  ? "bg-cyan-300/15 text-cyan-300"
                  : "bg-white/[.05] text-white/45"
              }`}
            >
              <User size={18} />
            </span>
            <span className="block text-sm font-semibold">
              Movie User
            </span>
            <span className="mt-1 block text-[11px] leading-4 text-white/40">
              Book tickets and manage bookings
            </span>
          </button>

          <button
            type="button"
            onClick={() => setRole("THEATRE_OWNER")}
            disabled={disabled}
            aria-pressed={role === "THEATRE_OWNER"}
            className={`rounded-2xl border p-4 text-left transition-all disabled:opacity-50 ${
              role === "THEATRE_OWNER"
                ? "border-cyan-300/40 bg-cyan-300/10 shadow-[0_0_30px_rgba(34,211,238,.06)]"
                : "border-white/10 bg-white/[.025] hover:border-white/20 hover:bg-white/[.04]"
            }`}
          >
            <span
              className={`mb-3 grid h-10 w-10 place-items-center rounded-xl ${
                role === "THEATRE_OWNER"
                  ? "bg-cyan-300/15 text-cyan-300"
                  : "bg-white/[.05] text-white/45"
              }`}
            >
              <Building2 size={18} />
            </span>
            <span className="block text-sm font-semibold">
              Theatre Owner
            </span>
            <span className="mt-1 block text-[11px] leading-4 text-white/40">
              Manage theatres, shows and business
            </span>
          </button>
        </div>
      </div>

      <form onSubmit={handleSubmit} className="space-y-4">
        <div>
          <label
            htmlFor="signup-name"
            className="mb-2 block text-xs font-medium text-white/50"
          >
            Full name
          </label>
          <div className="relative">
            <User
              size={17}
              className="pointer-events-none absolute left-4 top-1/2 -translate-y-1/2 text-cyan-300/70"
            />
            <input
              id="signup-name"
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="Enter your name"
              autoComplete="name"
              disabled={disabled}
              className="h-[52px] w-full rounded-xl border border-white/10 bg-white/[.04] pl-11 pr-4 text-base text-white outline-none transition placeholder:text-white/30 focus:border-cyan-300/60 focus:ring-2 focus:ring-cyan-300/15 disabled:opacity-50 sm:text-sm"
            />
          </div>
        </div>

        <div>
          <label
            htmlFor="signup-email"
            className="mb-2 block text-xs font-medium text-white/50"
          >
            Email
          </label>
          <div className="relative">
            <Mail
              size={17}
              className="pointer-events-none absolute left-4 top-1/2 -translate-y-1/2 text-cyan-300/70"
            />
            <input
              id="signup-email"
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="you@example.com"
              autoComplete="email"
              disabled={disabled}
              className="h-[52px] w-full rounded-xl border border-white/10 bg-white/[.04] pl-11 pr-4 text-base text-white outline-none transition placeholder:text-white/30 focus:border-cyan-300/60 focus:ring-2 focus:ring-cyan-300/15 disabled:opacity-50 sm:text-sm"
            />
          </div>
        </div>

        <div>
          <label
            htmlFor="signup-password"
            className="mb-2 block text-xs font-medium text-white/50"
          >
            Password
          </label>
          <div className="relative">
            <Lock
              size={17}
              className="pointer-events-none absolute left-4 top-1/2 -translate-y-1/2 text-cyan-300/70"
            />
            <input
              id="signup-password"
              type={showPassword ? "text" : "password"}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="Minimum 6 characters"
              autoComplete="new-password"
              disabled={disabled}
              className="h-[52px] w-full rounded-xl border border-white/10 bg-white/[.04] pl-11 pr-14 text-base text-white outline-none transition placeholder:text-white/30 focus:border-cyan-300/60 focus:ring-2 focus:ring-cyan-300/15 disabled:opacity-50 sm:text-sm"
            />
            <button
              type="button"
              aria-label={
                showPassword ? "Hide password" : "Show password"
              }
              onClick={() =>
                setShowPassword((previous) => !previous)
              }
              className="absolute right-1.5 top-1/2 grid h-11 w-11 -translate-y-1/2 place-items-center rounded-full text-white/55 transition hover:text-cyan-200 focus-visible:outline focus-visible:outline-2 focus-visible:outline-cyan-300"
            >
              {showPassword ? (
                <EyeOff size={17} />
              ) : (
                <Eye size={17} />
              )}
            </button>
          </div>
        </div>

        <div className="rounded-xl border border-cyan-300/15 bg-cyan-300/[.04] px-4 py-3">
          <p className="text-[10px] uppercase tracking-[0.16em] text-white/35">
            Selected account
          </p>
          <p className="mt-1 text-sm font-medium text-cyan-200">
            {role === "USER" ? "Movie User" : "Theatre Owner"}
          </p>
        </div>

        <button
          type="submit"
          disabled={disabled}
          className="group flex h-[52px] w-full items-center justify-center gap-2 rounded-xl cine-button-primary text-sm font-semibold text-[#061014] transition hover:bg-cyan-200 disabled:cursor-wait disabled:opacity-50 sm:h-[54px]"
        >
          {submitting ? "Sending code..." : "Create Account"}
          {!submitting && (
            <ArrowRight
              size={17}
              className="transition-transform group-hover:translate-x-1"
            />
          )}
        </button>
      </form>

      <div className="social-auth-buttons mt-6 grid grid-cols-1 gap-2 sm:grid-cols-2 max-w-md mx-auto">
          <button
            type="button"
            className="social-auth-button google disabled:opacity-50 disabled:cursor-will-change-none"
            disabled
            aria-label="Continue with Google - not yet configured"
            title="Continue with Google - not yet configured"
          >
            Continue with Google
          </button>

          <button
            type="button"
            className="social-auth-button apple disabled:opacity-50 disabled:cursor-will-change-none"
            disabled
            aria-label="Continue with Apple - not yet configured"
            title="Continue with Apple - not yet configured"
          >
            Continue with Apple
          </button>
        </div>

      <p className="mt-7 text-center text-sm text-white/45">
        Already have an account?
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
