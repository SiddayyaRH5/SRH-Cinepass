import React from "react";

import { Link, useNavigate } from "react-router-dom";

import {
  AlertCircle,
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
import AuthSocialButtons from "../components/AuthSocialButtons";
import OtpInput from "../components/OtpInput";
import { createEmptyOtp, isCompleteOtp, otpCode } from "../lib/otp";
import useResendCooldown from "../lib/useResendCooldown";
import { useAuth } from "../context/AuthContext";

const SLIDES = [
  "Join CinePass in seconds.",
  "Discover theatres near you.",
  "Earn rewards on every booking.",
];

const DEFAULT_EXPIRY_SECONDS = 300;
const RESEND_COOLDOWN_SECONDS = 60;

function RoleOption({ icon: Icon, title, detail, selected, disabled, onClick }) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      aria-pressed={selected}
      className={`cine-auth-role ${selected ? "is-selected" : ""}`}
    >
      <span className="cine-auth-role__icon" aria-hidden="true">
        <Icon size={16} />
      </span>
      <span className="min-w-0 text-left">
        <span className="block text-xs font-semibold leading-tight sm:text-sm">
          {title}
        </span>
        <span className="cine-auth-role__detail hidden sm:block">{detail}</span>
      </span>
    </button>
  );
}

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
  const [googleLoading] = React.useState(false);
  const [resending, setResending] = React.useState(false);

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
  const expiryMinutes = Math.max(1, Math.round(expiresInSeconds / 60));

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
      setError(requestError?.message || "Unable to create account");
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

      const response = await apiFetch("/api/auth/signup/verify", {
        method: "POST",
        body: JSON.stringify(payload),
      });

      if (!response?.token) {
        throw new Error(response?.message || "Verification failed");
      }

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
      const response = await apiFetch("/api/auth/signup/resend", {
        method: "POST",
        body: JSON.stringify({
          email: verificationEmail,
        }),
      });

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

  const isVerifyStep = step === "verify";

  if (isVerifyStep) {
    return (
      <AuthExperience slides={SLIDES} variant="signup">
        <div
          className="cine-auth-form-head cine-auth-enter"
          data-testid="signup-otp-step"
        >
          <span className="cine-auth-form-eyebrow">Verify your email</span>

          <h2 className="cine-auth-form-title">Check Your Inbox</h2>

          <p className="cine-auth-form-sub">
            Enter the six-digit code to finish creating your account. Your
            session starts only after the code is verified.
          </p>
        </div>

        <div className="cine-auth-otp-email cine-auth-enter" style={{ "--enter-delay": "70ms" }}>
          <span className="cine-auth-otp-email__icon" aria-hidden="true">
            <Mail size={16} />
          </span>
          <span className="min-w-0">
            <span className="cine-auth-selected__label">Code sent to</span>
            <span
              data-testid="signup-verification-email"
              className="cine-auth-otp-email__value"
            >
              {verificationEmail}
            </span>
          </span>
        </div>

        <form onSubmit={handleVerify} className="cine-auth-form" noValidate>
          <div className="cine-auth-field cine-auth-enter" style={{ "--enter-delay": "110ms" }}>
            <p id="signup-otp-hint" className="cine-auth-label">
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

            <p className="cine-auth-hint">
              The code expires in {expiryMinutes}{" "}
              {expiryMinutes === 1 ? "minute" : "minutes"} and can be used once.
            </p>
          </div>

          {error && (
            <div role="alert" className="cine-auth-alert cine-auth-enter">
              <AlertCircle size={16} aria-hidden="true" />
              <span>
                <span>{error}</span>
                <span className="cine-auth-alert__hint">
                  If the code expired or the attempt limit was reached, request
                  a new code below.
                </span>
              </span>
            </div>
          )}

          {notice && (
            <div role="status" className="cine-auth-notice cine-auth-enter">
              {notice}
            </div>
          )}

          <button
            type="submit"
            disabled={submitting || resending}
            className="cine-auth-submit cine-auth-enter"
            style={{ "--enter-delay": "150ms" }}
          >
            {submitting ? (
              <>
                <span className="cine-auth-spinner" aria-hidden="true" />
                Verifying...
              </>
            ) : (
              <>
                <ShieldCheck size={17} aria-hidden="true" />
                Verify email
              </>
            )}
          </button>

          <div className="cine-auth-resend cine-auth-enter" style={{ "--enter-delay": "190ms" }}>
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

        <div className="cine-auth-back-row cine-auth-enter" style={{ "--enter-delay": "220ms" }}>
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
            Already verified?
            <Link to="/login" className="cine-auth-switch__link">
              Login
            </Link>
          </span>
        </div>
      </AuthExperience>
    );
  }

  return (
    <AuthExperience slides={SLIDES} variant="signup">
      <div className="cine-auth-form-head cine-auth-enter">
        <span className="cine-auth-form-eyebrow">
          {isVerifyStep ? "Verify your email" : "Join CinePass"}
        </span>

        <h2 className="cine-auth-form-title">
          {isVerifyStep ? "Verify Your Email" : "Create Account"}
        </h2>

        <p className="cine-auth-form-sub">
          {isVerifyStep
            ? "We've sent a 6-digit verification code to finish creating your account."
            : "Set up your CinePass profile in a few quick steps."}
        </p>
      </div>

      {error && (
        <div role="alert" className="cine-auth-alert cine-auth-enter">
          <AlertCircle size={16} aria-hidden="true" />
          <span>{error}</span>
        </div>
      )}

      <div
        className="cine-auth-roles cine-auth-enter"
        data-testid={isVerifyStep ? "signup-otp-step" : undefined}
      >
        <p className="cine-auth-label mb-2">I want to join as</p>

        <div className="grid grid-cols-2 gap-2.5">
          <RoleOption
            icon={User}
            title="Movie User"
            detail="Book tickets and manage bookings"
            selected={role === "USER"}
            disabled={disabled}
            onClick={() => setRole("USER")}
          />

          <RoleOption
            icon={Building2}
            title="Theatre Owner"
            detail="Manage theatres, shows and business"
            selected={role === "THEATRE_OWNER"}
            disabled={disabled}
            onClick={() => setRole("THEATRE_OWNER")}
          />
        </div>
      </div>

      <form onSubmit={handleSubmit} className="cine-auth-form" noValidate>
        <div className="cine-auth-field cine-auth-enter" style={{ "--enter-delay": "80ms" }}>
          <label htmlFor="signup-name" className="cine-auth-label">
            Full name
          </label>

          <div className="cine-auth-control">
            <User size={17} className="cine-auth-control__icon" aria-hidden="true" />
            <input
              id="signup-name"
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="Enter your name"
              autoComplete="name"
              disabled={disabled}
              className="cine-auth-input h-[52px] w-full text-base sm:text-sm"
            />
          </div>
        </div>

        <div className="cine-auth-field cine-auth-enter" style={{ "--enter-delay": "120ms" }}>
          <label htmlFor="signup-email" className="cine-auth-label">
            Email
          </label>

          <div className="cine-auth-control">
            <Mail size={17} className="cine-auth-control__icon" aria-hidden="true" />
            <input
              id="signup-email"
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="you@example.com"
              autoComplete="email"
              autoCapitalize="none"
              spellCheck={false}
              disabled={disabled}
              className="cine-auth-input h-[52px] w-full text-base sm:text-sm"
            />
          </div>
        </div>

        <div className="cine-auth-field cine-auth-enter" style={{ "--enter-delay": "160ms" }}>
          <label htmlFor="signup-password" className="cine-auth-label">
            Password
          </label>

          <div className="cine-auth-control">
            <Lock size={17} className="cine-auth-control__icon" aria-hidden="true" />
            <input
              id="signup-password"
              type={showPassword ? "text" : "password"}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="Minimum 6 characters"
              autoComplete="new-password"
              disabled={disabled}
              className="cine-auth-input h-[52px] w-full pr-14 text-base sm:text-sm"
            />

            <button
              type="button"
              aria-label={showPassword ? "Hide password" : "Show password"}
              onClick={() => setShowPassword((previous) => !previous)}
              className="cine-auth-eye h-11 w-11"
            >
              {showPassword ? <EyeOff size={17} /> : <Eye size={17} />}
            </button>
          </div>
        </div>

        <div className="cine-auth-selected cine-auth-enter" style={{ "--enter-delay": "200ms" }}>
          <span className="cine-auth-selected__icon" aria-hidden="true">
            <ShieldCheck size={15} />
          </span>
          <span className="min-w-0">
            <span className="cine-auth-selected__label">Selected account</span>
            <span className="cine-auth-selected__value">
              {role === "USER" ? "Movie User" : "Theatre Owner"}
            </span>
          </span>
        </div>

        <button
          type="submit"
          disabled={disabled}
          aria-label="Create Account"
          className="cine-auth-submit cine-auth-enter"
          style={{ "--enter-delay": "230ms" }}
        >
          {submitting ? (
            <>
              <span className="cine-auth-spinner" aria-hidden="true" />
              Sending code...
            </>
          ) : (
            <>
              Sign Up
              <ArrowRight size={17} aria-hidden="true" />
            </>
          )}
        </button>
      </form>

      <AuthSocialButtons
        disabled={submitting}
        onAuthError={(message) => {
          setError(message);
          toast.error(message);
        }}
        onAuthSuccess={(response) => {
          login({
            token: response.token,
            id: response.id,
            name: response.name,
            email: response.email,
            role: response.role,
          });
          toast.success(`Welcome, ${response.name || "User"}!`);
          navigate("/", { replace: true });
        }}
      />

      <p className="cine-auth-switch cine-auth-enter" style={{ "--enter-delay": "280ms" }}>
        Already have an account?
        <Link to="/login" className="cine-auth-switch__link">
          Login
        </Link>
      </p>
    </AuthExperience>
  );
}
