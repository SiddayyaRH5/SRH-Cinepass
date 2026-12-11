import React from "react";

import { Link, useLocation, useNavigate } from "react-router-dom";

import { Eye, EyeOff, Lock, Mail, Ticket } from "lucide-react";

import toast from "react-hot-toast";

import { apiFetch } from "../lib/api";
import { useAuth } from "../context/AuthContext";
import AuthExperience from "../components/AuthExperience";

const SLIDES = [
  "Welcome back to CinePass.",
  "Continue your movie journey.",
  "Your next favourite movie awaits.",
];

export default function Login() {
  const navigate = useNavigate();
  const location = useLocation();

  const { login } = useAuth();

  const [email, setEmail] = React.useState("");
  const [password, setPassword] = React.useState("");
  const [showPassword, setShowPassword] = React.useState(false);
  const [loading, setLoading] = React.useState(false);

  const handleSubmit = async (e) => {
    e.preventDefault();

    if (!email.trim()) {
      toast.error("Please enter your email");
      return;
    }

    if (!password) {
      toast.error("Please enter your password");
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
    } catch (error) {
      toast.error(error?.message || "Invalid email or password");
    } finally {
      setLoading(false);
    }
  };

  return (
    <AuthExperience slides={SLIDES}>
      <div className="mb-8">
        <div className="mb-4 text-[11px] font-semibold uppercase tracking-[0.3em] text-cyan-300">
          SRH CinePass
        </div>

        <h2 className="text-2xl font-semibold leading-tight tracking-[-0.025em] sm:text-3xl xl:text-4xl">
          Welcome Back
        </h2>

        <p className="mt-4 max-w-[420px] text-sm leading-6 text-white/50">
          Sign in to your CinePass account and pick up where the story left off.
        </p>
      </div>

      <form onSubmit={handleSubmit} className="space-y-5">
        <div>
          <label
            htmlFor="login-email"
            className="mb-2.5 flex items-center gap-2 text-xs font-medium text-white/55"
          >
            <Mail size={15} className="text-cyan-300" />
            Email address
          </label>

          <div className="relative">
            <input
              id="login-email"
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="you@example.com"
              autoComplete="email"
              className="h-[52px] w-full rounded-xl border border-white/10 bg-white/[.04] px-4 text-base text-white outline-none transition placeholder:text-white/30 focus:border-cyan-300/60 focus:ring-2 focus:ring-cyan-300/15 sm:text-sm"
            />
          </div>
        </div>

        <div>
          <div className="mb-2.5 flex items-center justify-between gap-3">
            <label
              htmlFor="login-password"
              className="flex items-center gap-2 text-xs font-medium text-white/55"
            >
              <Lock size={15} className="text-cyan-300" />
              Password
            </label>

            <Link
              to="/forgot-password"
              className="text-xs font-medium text-cyan-300 transition hover:text-cyan-200"
            >
              Forgot password?
            </Link>
          </div>

          <div className="relative">
            <input
              id="login-password"
              type={showPassword ? "text" : "password"}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="Enter your password"
              autoComplete="current-password"
              className="h-[52px] w-full rounded-xl border border-white/10 bg-white/[.04] px-4 pr-14 text-base text-white outline-none transition placeholder:text-white/30 focus:border-cyan-300/60 focus:ring-2 focus:ring-cyan-300/15 sm:text-sm"
            />

            <button
              type="button"
              aria-label={showPassword ? "Hide password" : "Show password"}
              onClick={() => setShowPassword((previous) => !previous)}
              className="absolute right-1.5 top-1/2 grid h-11 w-11 -translate-y-1/2 place-items-center rounded-full text-white/55 transition hover:text-cyan-200 focus-visible:outline focus-visible:outline-2 focus-visible:outline-cyan-300"
            >
              {showPassword ? <EyeOff size={18} /> : <Eye size={18} />}
            </button>
          </div>
        </div>

        <button
          type="submit"
          disabled={loading}
          className="mt-2 flex h-[52px] w-full items-center justify-center gap-2 rounded-xl cine-button-primary text-sm font-semibold text-[#031015] shadow-[0_10px_35px_rgba(34,211,238,0.15)] transition hover:bg-cyan-300 disabled:cursor-wait disabled:opacity-50 sm:h-[54px]"
        >
          {loading ? (
            <>
              <span
                className="h-4 w-4 animate-spin rounded-full border-2 border-[#031015]/30 border-t-[#031015]"
                aria-hidden="true"
              />
              Signing in...
            </>
          ) : (
            <>
              <Ticket size={17} />
              Sign in to CinePass
            </>
          )}
        </button>
      </form>

      <div className="mt-6 flex flex-col gap-3 text-center">
        {/* Email/password auth preserved above */}

        {/* Social auth buttons - not yet configured on backend */}
        <div className="grid grid-cols-1 gap-2 sm:grid-cols-2 max-w-md mx-auto">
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

        <div className="mt-4">
          <span className="text-sm text-white/40">Don&apos;t have an account?</span>
          <Link
            to="/signup"
            className="ml-1 text-sm font-medium text-cyan-300 transition hover:text-cyan-200"
          >
            Signup
          </Link>
        </div>
      </div>
    </AuthExperience>
  );
}
