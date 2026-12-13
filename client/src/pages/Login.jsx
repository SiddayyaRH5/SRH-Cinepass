import React from "react";

import { Link, useLocation, useNavigate } from "react-router-dom";

import {
  AlertCircle,
  ArrowRight,
  Eye,
  EyeOff,
  Lock,
  User,
} from "lucide-react";

import toast from "react-hot-toast";

import { apiFetch } from "../lib/api";
import { useAuth } from "../context/AuthContext";
import AuthExperience from "../components/AuthExperience";
import AuthSocialButtons from "../components/AuthSocialButtons";

const SLIDES = [
  "Your next movie night starts here.",
  "Discover theatres near you.",
  "Book seats and collect rewards.",
];

export default function Login() {
  const navigate = useNavigate();
  const location = useLocation();

  const { login } = useAuth();

  const [email, setEmail] = React.useState("");
  const [password, setPassword] = React.useState("");
  const [showPassword, setShowPassword] = React.useState(false);
  const [loading, setLoading] = React.useState(false);
  const [error, setError] = React.useState("");

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError("");

    if (!email.trim()) {
      const message = "Please enter your email";
      setError(message);
      toast.error(message);
      return;
    }

    if (!password) {
      const message = "Please enter your password";
      setError(message);
      toast.error(message);
      return;
    }

    try {
      setLoading(true);

      const response = await apiFetch("/api/auth/login", {
        method: "POST",
        body: JSON.stringify({
          email: email.trim(),
          password,
        }),
      });

      if (!response) {
        throw new Error("Invalid server response");
      }

      if (!response.token) {
        throw new Error(response.message || "Login failed");
      }

      login({
        token: response.token,
        id: response.id,
        name: response.name,
        email: response.email,
        role: response.role,
      });

      toast.success(`Welcome back, ${response.name || "User"}!`);

      const from = location.state?.from || "/";

      navigate(from, { replace: true });
    } catch (requestError) {
      const message =
        requestError?.message || "Invalid email or password";

      setError(message);
      toast.error(message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <AuthExperience slides={SLIDES} variant="login">
      <div className="cine-auth-form-head cine-auth-enter">
        <span className="cine-auth-form-eyebrow">Member access</span>

        <h2 className="cine-auth-form-title">Sign In</h2>

        <p className="cine-auth-form-sub">
          Use your email and password to continue booking with CinePass.
        </p>
      </div>

      {error && (
        <div role="alert" className="cine-auth-alert cine-auth-enter">
          <AlertCircle size={16} aria-hidden="true" />
          <span>{error}</span>
        </div>
      )}

      <form onSubmit={handleSubmit} className="cine-auth-form" noValidate>
        <div className="cine-auth-field cine-auth-enter" style={{ "--enter-delay": "60ms" }}>
          <label htmlFor="login-email" className="cine-auth-label">
            Email address
          </label>

          <div className="cine-auth-control">
            <User size={17} className="cine-auth-control__icon" aria-hidden="true" />
            <input
              id="login-email"
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="Enter your email or username"
              autoComplete="email"
              autoCapitalize="none"
              spellCheck={false}
              className="cine-auth-input h-[52px] w-full text-base sm:text-sm"
            />
          </div>
        </div>

        <div className="cine-auth-field cine-auth-enter" style={{ "--enter-delay": "110ms" }}>
          <label htmlFor="login-password" className="cine-auth-label">
            Password
          </label>

          <div className="cine-auth-control">
            <Lock size={17} className="cine-auth-control__icon" aria-hidden="true" />
            <input
              id="login-password"
              type={showPassword ? "text" : "password"}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="Enter your password"
              autoComplete="current-password"
              className="cine-auth-input h-[52px] w-full pr-14 text-base sm:text-sm"
            />

            <button
              type="button"
              aria-label={showPassword ? "Hide password" : "Show password"}
              onClick={() => setShowPassword((previous) => !previous)}
              className="cine-auth-eye h-11 w-11"
            >
              {showPassword ? <EyeOff size={18} /> : <Eye size={18} />}
            </button>
          </div>
        </div>

        <div className="cine-auth-meta-row cine-auth-meta-row--right cine-auth-enter" style={{ "--enter-delay": "150ms" }}>
          <Link
            to="/forgot-password"
            className="cine-auth-text-link text-xs font-medium"
          >
            Forgot password?
          </Link>
        </div>

        <button
          type="submit"
          disabled={loading}
          aria-label="Sign in to CinePass"
          className="cine-auth-submit cine-auth-enter"
          style={{ "--enter-delay": "190ms" }}
        >
          {loading ? (
            <>
              <span className="cine-auth-spinner" aria-hidden="true" />
              Signing in...
            </>
          ) : (
            <>
              Login
              <ArrowRight size={17} aria-hidden="true" />
            </>
          )}
        </button>
      </form>

      <AuthSocialButtons
        disabled={loading}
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
          toast.success(`Welcome back, ${response.name || "User"}!`);
          const from = location.state?.from || "/";
          navigate(from, { replace: true });
        }}
      />

      <p className="cine-auth-switch cine-auth-enter" style={{ "--enter-delay": "260ms" }}>
        Don&apos;t have an account?
        <Link to="/signup" className="cine-auth-switch__link">
          Sign Up
        </Link>
      </p>
    </AuthExperience>
  );
}
