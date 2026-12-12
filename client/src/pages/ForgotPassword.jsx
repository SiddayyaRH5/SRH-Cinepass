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
      <AuthExperience slides={SLIDES} variant="reset">
        <div
          className="cine-auth-form-head cine-auth-enter"
          data-testid="reset-otp-step"
        >
          <span className="cine-auth-form-eyebrow">Check your email</span>

          <h2 className="cine-auth-form-title">Reset Your Password</h2>

          <p className="cine-auth-form-sub">
            Enter the six-digit code and choose a new password.
          </p>
        </div>

        {notice && (
          <div role="status" className="cine-auth-notice cine-auth-enter">
            {notice}
          </div>
        )}

        <div className="cine-auth-otp-email cine-auth-enter">
          <span className="cine-auth-otp-email__icon" aria-hidden="true">
            <Mail size={16} />
          </span>
          <span className="min-w-0">
            <span className="cine-auth-selected__label">Recovery email</span>
            <span
              data-testid="reset-verification-email"
              className="cine-auth-otp-email__value"
            >
              {requestedEmail}
            </span>
          </span>
        </div>

        <form onSubmit={handleReset} className="cine-auth-form" noValidate>
          <div className="cine-auth-field">
            <p id="reset-otp-hint" className="cine-auth-label">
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

            <p className="cine-auth-hint">
              The code expires after 5 minutes. After five incorrect attempts,
              request a new code.
            </p>
          </div>

          <div className="cine-auth-field">
            <label htmlFor="reset-password" className="cine-auth-label">
              New password
            </label>

            <div className="cine-auth-control">
              <Lock size={17} className="cine-auth-control__icon" aria-hidden="true" />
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
                className="cine-auth-input h-[52px] w-full pr-14 text-base sm:text-sm"
              />

              <button
                type="button"
                aria-label={
                  showPassword ? "Hide new password" : "Show new password"
                }
                onClick={() => setShowPassword((previous) => !previous)}
                disabled={submitting || resending}
                className="cine-auth-eye h-11 w-11"
              >
                {showPassword ? <EyeOff size={17} /> : <Eye size={17} />}
              </button>
            </div>
          </div>

          <div className="cine-auth-field">
            <label htmlFor="reset-password-confirm" className="cine-auth-label">
              Confirm new password
            </label>

            <div className="cine-auth-control">
              <Lock size={17} className="cine-auth-control__icon" aria-hidden="true" />
              <input
                id="reset-password-confirm"
                type={showConfirmPassword ? "text" : "password"}
                value={confirmPassword}
                onChange={(e) => {
                  setConfirmPassword(e.target.value);
                  setError("");
                }}
                placeholder="Re-enter the new password"
                autoComplete="new-password"
                disabled={submitting || resending}
                className="cine-auth-input h-[52px] w-full pr-14 text-base sm:text-sm"
              />

              <button
                type="button"
                aria-label={
                  showConfirmPassword
                    ? "Hide confirmation password"
                    : "Show confirmation password"
                }
                onClick={() =>
                  setShowConfirmPassword((previous) => !previous)
                }
                disabled={submitting || resending}
                className="cine-auth-eye h-11 w-11"
              >
                {showConfirmPassword ? <EyeOff size={17} /> : <Eye size={17} />}
              </button>
            </div>
          </div>

          {error && (
            <div role="alert" className="cine-auth-alert">
              <span>{error}</span>
            </div>
          )}

          <button
            type="submit"
            disabled={submitting || resending}
            className="cine-auth-submit"
          >
            {submitting ? (
              <>
                <span className="cine-auth-spinner" aria-hidden="true" />
                Updating password...
              </>
            ) : (
              <>
                <ShieldCheck size={17} aria-hidden="true" />
                Update password
              </>
            )}
          </button>

          <div className="cine-auth-resend">
            <span>Didn&apos;t receive the code?</span>

            <button
              type="button"
              onClick={handleResend}
              disabled={secondsLeft > 0 || resending || submitting}
              className="cine-auth-text-link text-sm font-medium disabled:cursor-not-allowed disabled:opacity-50"
            >
              {resending
                ? "Sending..."
                : secondsLeft > 0
                  ? `Resend in ${secondsLeft}s`
                  : "Resend code"}
            </button>
          </div>
        </form>

        <div className="cine-auth-back-row">
          <button
            type="button"
            onClick={handleUseDifferentEmail}
            disabled={submitting}
            className="cine-auth-text-link inline-flex items-center gap-1.5 text-sm font-medium disabled:opacity-50"
          >
            <ArrowLeft size={14} aria-hidden="true" />
            Use a different email
          </button>

          <span>
            Remembered it?
            <Link to="/login" className="cine-auth-switch__link">
              Login
            </Link>
          </span>
        </div>
      </AuthExperience>
    );
  }

  return (
    <AuthExperience slides={SLIDES} variant="reset">
      <div className="cine-auth-form-head cine-auth-enter">
        <span className="cine-auth-form-eyebrow">Account recovery</span>

        <h2 className="cine-auth-form-title">Forgot Your Password?</h2>

        <p className="cine-auth-form-sub">
          Enter the email linked to your CinePass account. If an account
          exists, we&apos;ll send a verification code.
        </p>
      </div>

      {error && (
        <div role="alert" className="cine-auth-alert">
          <span>{error}</span>
        </div>
      )}

      <form onSubmit={handleRequest} className="cine-auth-form" noValidate>
        <div className="cine-auth-field">
          <label htmlFor="reset-email" className="cine-auth-label">
            Email address
          </label>

          <div className="cine-auth-control">
            <Mail size={17} className="cine-auth-control__icon" aria-hidden="true" />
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
              className="cine-auth-input h-[52px] w-full text-base sm:text-sm"
            />
          </div>
        </div>

        <button
          type="submit"
          disabled={submitting}
          className="cine-auth-submit"
        >
          {submitting ? (
            <>
              <span className="cine-auth-spinner" aria-hidden="true" />
              Sending...
            </>
          ) : (
            <>
              <KeyRound size={17} aria-hidden="true" />
              Send verification code
              <ArrowRight size={17} aria-hidden="true" />
            </>
          )}
        </button>
      </form>

      <p className="cine-auth-switch">
        Remembered your password?
        <Link to="/login" className="cine-auth-switch__link">
          Login
        </Link>
      </p>
    </AuthExperience>
  );
}
