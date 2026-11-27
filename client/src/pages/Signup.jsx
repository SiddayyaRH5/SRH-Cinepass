import React from "react";

import { Link, useNavigate } from "react-router-dom";

import {
  ArrowRight,
  Building2,
  Eye,
  EyeOff,
  Lock,
  Mail,
  User,
} from "lucide-react";

import toast from "react-hot-toast";

import { apiFetch } from "../lib/api";
import AuthExperience from "../components/AuthExperience";

const SLIDES = [
  "Your movie journey starts here.",
  "Discover theatres and exciting shows.",
  "Join CinePass and enjoy movie rewards.",
];

export default function Signup() {
  const navigate = useNavigate();

  const [role, setRole] = React.useState("USER");
  const [name, setName] = React.useState("");
  const [email, setEmail] = React.useState("");
  const [password, setPassword] = React.useState("");
  const [showPassword, setShowPassword] = React.useState(false);
  const [loading, setLoading] = React.useState(false);
  const [googleLoading] = React.useState(false);

  const disabled = loading || googleLoading;

  const handleSubmit = async (e) => {
    e.preventDefault();

    if (!name.trim()) {
      toast.error("Please enter your name");
      return;
    }

    if (!email.trim()) {
      toast.error("Please enter your email");
      return;
    }

    if (password.length < 6) {
      toast.error("Password must contain at least 6 characters");
      return;
    }

    try {
      setLoading(true);

      await apiFetch("/api/auth/signup", {
        method: "POST",
        body: JSON.stringify({
          name: name.trim(),
          email: email.trim().toLowerCase(),
          password: password,
          role: role,
        }),
      });

      toast.success(
        role === "THEATRE_OWNER"
          ? "Theatre owner account created!"
          : "Account created successfully!"
      );

      navigate("/login", { replace: true });
    } catch (error) {
      toast.error(error?.message || "Unable to create account");
    } finally {
      setLoading(false);
    }
  };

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
          Choose how you want to join, then create your account in seconds.
        </p>
      </div>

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
            <span className="block text-sm font-semibold">Movie User</span>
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
            <span className="block text-sm font-semibold">Theatre Owner</span>
            <span className="mt-1 block text-[11px] leading-4 text-white/40">
              Manage theatres, shows and business
            </span>
          </button>
        </div>
      </div>

      <form onSubmit={handleSubmit} className="space-y-4">
        <div>
          <label htmlFor="signup-name" className="mb-2 block text-xs font-medium text-white/50">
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
          <label htmlFor="signup-email" className="mb-2 block text-xs font-medium text-white/50">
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
          <label htmlFor="signup-password" className="mb-2 block text-xs font-medium text-white/50">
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
              aria-label={showPassword ? "Hide password" : "Show password"}
              onClick={() => setShowPassword((previous) => !previous)}
              className="absolute right-1.5 top-1/2 grid h-11 w-11 -translate-y-1/2 place-items-center rounded-full text-white/55 transition hover:text-cyan-200 focus-visible:outline focus-visible:outline-2 focus-visible:outline-cyan-300"
            >
              {showPassword ? <EyeOff size={17} /> : <Eye size={17} />}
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
          className="group flex h-[52px] w-full items-center justify-center gap-2 rounded-xl bg-cyan-300 text-sm font-semibold text-[#061014] transition hover:bg-cyan-200 disabled:cursor-wait disabled:opacity-50 sm:h-[54px]"
        >
          {loading ? "Creating account..." : "Create Account"}
          {!loading && (
            <ArrowRight
              size={17}
              className="transition-transform group-hover:translate-x-1"
            />
          )}
        </button>
      </form>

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
