import React from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router-dom";
import {
  AlertTriangle,
  ArrowRight,
  BellOff,
  CalendarDays,
  CheckCircle2,
  Clapperboard,
  Gift,
  Loader2,
  Lock,
  LogOut,
  Mail,
  MapPin,
  Pencil,
  Phone,
  Save,
  ShieldCheck,
  Ticket,
  Trash2,
  UserRound,
  X,
} from "lucide-react";
import toast from "react-hot-toast";

import { useAuth } from "../context/AuthContext";
import {
  changeMyPassword,
  deleteMyAccount,
  getMyBookings,
  getMyProfile,
  getRewardSummary,
  updateMyProfile,
} from "../lib/api";

// ---------------------------------------------------------------------------
// Small presentational helpers
// ---------------------------------------------------------------------------

function SectionCard({ id, icon: Icon, title, description, children }) {
  return (
    <section
      id={id}
      aria-labelledby={`${id}-title`}
      className="rounded-2xl border border-[var(--border)] bg-[var(--surface)] p-4 shadow-[0_16px_40px_-32px_rgba(5,11,24,0.7)] sm:p-5"
    >
      <div className="flex items-start gap-3">
        <span className="grid h-9 w-9 shrink-0 place-items-center rounded-xl border border-[var(--border)] bg-[var(--brand-subtle)] text-[var(--brand)]">
          <Icon size={17} />
        </span>
        <div className="min-w-0">
          <h2 id={`${id}-title`} className="text-sm font-semibold text-[var(--text-primary)]">
            {title}
          </h2>
          {description && (
            <p className="mt-0.5 text-xs leading-5 text-[var(--text-muted)]">{description}</p>
          )}
        </div>
      </div>
      <div className="mt-4">{children}</div>
    </section>
  );
}

function StatCard({ icon: Icon, label, value, hint }) {
  return (
    <div className="rounded-xl border border-[var(--border)] bg-[var(--surface-soft)] p-3">
      <div className="flex items-center gap-1.5 text-[var(--text-muted)]">
        <Icon size={13} className="text-[var(--brand)]" />
        <span className="text-[10px] font-semibold uppercase tracking-[0.12em]">{label}</span>
      </div>
      <p className="mt-1.5 text-xl font-bold leading-none text-[var(--text-primary)]">{value}</p>
      {hint && <p className="mt-1 text-[10px] text-[var(--text-muted)]">{hint}</p>}
    </div>
  );
}

function Field({ id, label, error, children, hint }) {
  return (
    <label htmlFor={id} className="grid gap-1">
      <span className="text-xs font-medium text-[var(--text-secondary)]">{label}</span>
      {children}
      {error ? (
        <span id={`${id}-error`} className="text-[11px] text-[var(--error)]">{error}</span>
      ) : hint ? (
        <span className="text-[11px] text-[var(--text-muted)]">{hint}</span>
      ) : null}
    </label>
  );
}

const inputClass =
  "w-full rounded-xl border border-[var(--input-border)] bg-[var(--input)] px-3 py-2.5 text-sm text-[var(--text-primary)] outline-none transition placeholder:text-[var(--text-muted)] focus:border-[var(--brand)] focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]";

// ---------------------------------------------------------------------------
// Validation
// ---------------------------------------------------------------------------

const normalizePhone = (value) => String(value || "").replace(/[\s().-]/g, "");

function validateProfile(form) {
  const errors = {};
  const name = form.name.trim().replace(/\s+/g, " ");

  if (name.length < 2 || name.length > 80 || !/[A-Za-z]/.test(name)) {
    errors.name = "Enter a valid name (2-80 characters).";
  }
  if (form.phone.trim()) {
    if (!/^(\+91)?[6-9]\d{9}$/.test(normalizePhone(form.phone))) {
      errors.phone = "Enter a valid Indian mobile number.";
    }
  }
  if (form.postalCode.trim()) {
    const country = form.country.trim();
    const india = !country || country.toLowerCase() === "india" || country.toLowerCase() === "in";
    if (india && !/^[1-9]\d{5}$/.test(form.postalCode.trim())) {
      errors.postalCode = "Enter a valid 6-digit PIN code.";
    }
  }
  return errors;
}

const EMPTY_FORM = {
  name: "",
  phone: "",
  addressLine1: "",
  addressLine2: "",
  city: "",
  state: "",
  postalCode: "",
  country: "India",
};

function toForm(profile) {
  return {
    name: profile?.name ?? "",
    phone: profile?.phone ?? "",
    addressLine1: profile?.addressLine1 ?? "",
    addressLine2: profile?.addressLine2 ?? "",
    city: profile?.city ?? "",
    state: profile?.state ?? "",
    postalCode: profile?.postalCode ?? "",
    country: profile?.country ?? "India",
  };
}

function initialsOf(name) {
  const parts = String(name || "").trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return "CP";
  return (parts[0][0] + (parts.length > 1 ? parts[parts.length - 1][0] : "")).toUpperCase();
}

function hasAddress(profile) {
  return Boolean(profile?.addressLine1 || profile?.city || profile?.postalCode);
}

// ---------------------------------------------------------------------------
// Page
// ---------------------------------------------------------------------------

export default function Profile() {
  const { user, isAuthenticated, logout, updateUser } = useAuth();
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const profileKey = ["profile", "me", user?.id];

  const profileQuery = useQuery({
    queryKey: profileKey,
    queryFn: getMyProfile,
    enabled: isAuthenticated,
    staleTime: 60_000,
  });

  const bookingsQuery = useQuery({
    queryKey: ["bookings", "me", user?.id],
    queryFn: getMyBookings,
    enabled: isAuthenticated,
    staleTime: 60_000,
  });

  const rewardsQuery = useQuery({
    queryKey: ["rewards", "summary", user?.id],
    queryFn: getRewardSummary,
    enabled: isAuthenticated,
    staleTime: 60_000,
    retry: false,
  });

  const profile = profileQuery.data;

  const [editing, setEditing] = React.useState(false);
  const [form, setForm] = React.useState(EMPTY_FORM);
  const [errors, setErrors] = React.useState({});

  const [passwordForm, setPasswordForm] = React.useState({
    currentPassword: "",
    newPassword: "",
    confirmPassword: "",
  });
  const [passwordErrors, setPasswordErrors] = React.useState({});

  const [deleteOpen, setDeleteOpen] = React.useState(false);
  const [deleteForm, setDeleteForm] = React.useState({ password: "", confirmation: "" });

  const updateField = (key, value) => setForm((current) => ({ ...current, [key]: value }));

  const startEditing = () => {
    setForm(toForm(profile));
    setErrors({});
    setEditing(true);
  };

  const saveMutation = useMutation({
    mutationFn: (payload) => updateMyProfile(payload),
    onSuccess: (updated) => {
      queryClient.setQueryData(profileKey, updated);
      updateUser?.({ name: updated.name });
      setEditing(false);
      toast.success("Profile updated.");
    },
    onError: (error) => toast.error(error?.message || "Could not save your profile."),
  });

  const submitProfile = (event) => {
    event.preventDefault();
    if (saveMutation.isPending) return;

    const nextErrors = validateProfile(form);
    setErrors(nextErrors);
    if (Object.keys(nextErrors).length > 0) return;

    saveMutation.mutate({
      name: form.name.trim(),
      phone: form.phone.trim() || null,
      addressLine1: form.addressLine1.trim() || null,
      addressLine2: form.addressLine2.trim() || null,
      city: form.city.trim() || null,
      state: form.state.trim() || null,
      postalCode: form.postalCode.trim() || null,
      country: form.country.trim() || null,
    });
  };

  const passwordMutation = useMutation({
    mutationFn: (payload) => changeMyPassword(payload),
    onSuccess: () => {
      toast.success("Password changed. Please sign in again.");
      logout();
      navigate("/login");
    },
    onError: (error) => toast.error(error?.message || "Could not change your password."),
  });

  const submitPassword = (event) => {
    event.preventDefault();
    if (passwordMutation.isPending) return;

    const nextErrors = {};
    if (!passwordForm.currentPassword) nextErrors.currentPassword = "Enter your current password.";
    if (passwordForm.newPassword.length < 6) nextErrors.newPassword = "Use at least 6 characters.";
    if (passwordForm.confirmPassword !== passwordForm.newPassword) {
      nextErrors.confirmPassword = "Passwords do not match.";
    }
    setPasswordErrors(nextErrors);
    if (Object.keys(nextErrors).length > 0) return;

    passwordMutation.mutate({
      currentPassword: passwordForm.currentPassword,
      newPassword: passwordForm.newPassword,
    });
  };

  const deleteMutation = useMutation({
    mutationFn: (payload) => deleteMyAccount(payload),
    onSuccess: () => {
      toast.success("Your account has been closed.");
      logout();
      navigate("/");
    },
    onError: (error) => toast.error(error?.message || "Could not close your account."),
  });

  React.useEffect(() => {
    if (!deleteOpen) return undefined;
    const onKeyDown = (event) => {
      if (event.key === "Escape") setDeleteOpen(false);
    };
    document.addEventListener("keydown", onKeyDown);
    return () => document.removeEventListener("keydown", onKeyDown);
  }, [deleteOpen]);

  if (!isAuthenticated) {
    return (
      <main className="cine-page mx-auto max-w-3xl px-4 py-16 text-center">
        <UserRound size={28} className="mx-auto text-[var(--brand)]" />
        <h1 className="mt-3 text-xl font-semibold text-[var(--text-primary)]">Sign in to view your profile</h1>
        <button
          type="button"
          onClick={() => navigate("/login")}
          className="cine-button-primary mt-5 px-5 py-2.5 text-sm font-semibold"
        >
          Sign in
        </button>
      </main>
    );
  }

  const bookings = Array.isArray(bookingsQuery.data) ? bookingsQuery.data : [];
  const confirmed = bookings.filter((b) => String(b.status || "").toUpperCase() === "CONFIRMED");
  const cancelled = bookings.filter((b) => String(b.status || "").toUpperCase() === "CANCELLED");
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  const isPast = (b) => {
    const date = b.show?.showDate;
    return date ? new Date(`${date}T00:00:00`) < today : false;
  };
  const upcoming = confirmed.filter((b) => !isPast(b));
  const watchedTitles = new Set(
    confirmed.filter(isPast).map((b) => b.show?.movie?.title).filter(Boolean)
  );

  const summary = rewardsQuery.data;
  const rewardsAvailable = Boolean(summary) && !rewardsQuery.isError;
  const displayName = profile?.name || user?.name || "CinePass member";

  return (
    <main className="cine-page min-h-screen bg-[var(--page)] pb-10">
      <div className="mx-auto max-w-5xl px-4 sm:px-6 lg:px-8">

        {/* HERO */}
        <section className="relative mt-4 overflow-hidden rounded-3xl border border-[var(--border)] bg-[var(--surface)] p-5 sm:p-6">
          <div
            aria-hidden="true"
            className="pointer-events-none absolute inset-0 bg-[radial-gradient(circle_at_15%_0%,var(--brand-subtle),transparent_60%)]"
          />
          <div className="relative flex flex-wrap items-start justify-between gap-4">
            <div className="flex min-w-0 items-center gap-4">
              <span
                aria-hidden="true"
                className="grid h-16 w-16 shrink-0 place-items-center rounded-2xl border border-[rgba(8,185,245,0.35)] bg-[linear-gradient(135deg,rgba(8,185,245,0.22),rgba(37,99,235,0.22))] text-xl font-bold text-[var(--brand-text)] sm:h-20 sm:w-20 sm:text-2xl"
              >
                {initialsOf(displayName)}
              </span>
              <div className="min-w-0">
                <p className="cine-section-eyebrow">My account</p>
                <h1 className="mt-1 truncate text-2xl font-bold tracking-tight text-[var(--text-primary)] sm:text-3xl">
                  {displayName}
                </h1>
                <p className="mt-1 flex min-w-0 items-center gap-1.5 truncate text-sm text-[var(--text-secondary)]">
                  <Mail size={14} className="shrink-0 text-[var(--brand)]" />
                  <span className="truncate">{profile?.email || user?.email}</span>
                </p>
                <p className="mt-1 flex items-center gap-1.5 text-xs text-[var(--text-muted)]">
                  <Phone size={13} className="shrink-0 text-[var(--brand)]" />
                  {profile?.phone || "No phone number added"}
                </p>
              </div>
            </div>

            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                onClick={editing ? () => setEditing(false) : startEditing}
                className="cine-button-secondary inline-flex items-center gap-1.5 px-4 py-2 text-xs font-semibold"
              >
                {editing ? <X size={14} /> : <Pencil size={14} />}
                {editing ? "Close editor" : "Edit profile"}
              </button>
              <button
                type="button"
                onClick={() => {
                  logout();
                  navigate("/");
                }}
                className="inline-flex items-center gap-1.5 rounded-full border border-[var(--border)] px-4 py-2 text-xs font-medium text-[var(--text-secondary)] transition hover:border-[var(--brand)] hover:text-[var(--text-primary)]"
              >
                <LogOut size={14} />
                Log out
              </button>
            </div>
          </div>
        </section>

        {profileQuery.isError && (
          <div role="alert" className="mt-4 rounded-xl border border-red-400/25 bg-red-400/[.07] px-4 py-3 text-sm text-red-200">
            {profileQuery.error?.message || "Could not load your profile."}
            <button type="button" onClick={() => profileQuery.refetch()} className="ml-3 underline">
              Retry
            </button>
          </div>
        )}

        {/* OVERVIEW */}
        <section aria-label="Account overview" className="mt-5">
          <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-3 lg:grid-cols-5">
            <StatCard
              icon={Ticket}
              label="Bookings"
              value={bookingsQuery.isLoading ? "…" : bookings.length}
              hint={bookingsQuery.isError ? "Unavailable" : "All time"}
            />
            <StatCard
              icon={CheckCircle2}
              label="Confirmed"
              value={bookingsQuery.isLoading ? "…" : confirmed.length}
            />
            <StatCard
              icon={CalendarDays}
              label="Upcoming"
              value={bookingsQuery.isLoading ? "…" : upcoming.length}
            />
            <StatCard
              icon={X}
              label="Cancelled"
              value={bookingsQuery.isLoading ? "…" : cancelled.length}
            />
            <StatCard
              icon={Clapperboard}
              label="Movies watched"
              value={bookingsQuery.isLoading ? "…" : watchedTitles.size}
              hint="From past confirmed shows"
            />
          </div>
          {bookingsQuery.isError && (
            <p role="alert" className="mt-2 text-xs text-red-300">
              Booking statistics are unavailable right now.
              <button type="button" onClick={() => bookingsQuery.refetch()} className="ml-2 underline">
                Retry
              </button>
            </p>
          )}
        </section>

        <div className="mt-5 grid gap-4 lg:grid-cols-2">

          {/* PERSONAL INFORMATION */}
          <SectionCard
            id="personal"
            icon={UserRound}
            title="Personal information"
            description="Only you can see and change these details."
          >
            {profileQuery.isLoading ? (
              <p className="flex items-center gap-2 text-sm text-[var(--text-muted)]">
                <Loader2 size={15} className="animate-spin" /> Loading your details…
              </p>
            ) : editing ? (
              <form onSubmit={submitProfile} className="grid gap-3" noValidate>
                <Field id="profile-name" label="Full name" error={errors.name}>
                  <input
                    id="profile-name"
                    value={form.name}
                    onChange={(event) => updateField("name", event.target.value)}
                    maxLength={80}
                    required
                    aria-invalid={Boolean(errors.name)}
                    aria-describedby={errors.name ? "profile-name-error" : undefined}
                    className={inputClass}
                  />
                </Field>
                <Field id="profile-phone" label="Phone number" error={errors.phone} hint="Indian mobile number">
                  <input
                    id="profile-phone"
                    type="tel"
                    value={form.phone}
                    onChange={(event) => updateField("phone", event.target.value)}
                    maxLength={20}
                    aria-invalid={Boolean(errors.phone)}
                    aria-describedby={errors.phone ? "profile-phone-error" : undefined}
                    className={inputClass}
                  />
                </Field>
                <div className="grid gap-3 sm:grid-cols-2">
                  <Field id="profile-address1" label="Address line 1">
                    <input id="profile-address1" value={form.addressLine1} onChange={(e) => updateField("addressLine1", e.target.value)} maxLength={255} className={inputClass} />
                  </Field>
                  <Field id="profile-address2" label="Address line 2 (optional)">
                    <input id="profile-address2" value={form.addressLine2} onChange={(e) => updateField("addressLine2", e.target.value)} maxLength={255} className={inputClass} />
                  </Field>
                  <Field id="profile-city" label="City">
                    <input id="profile-city" value={form.city} onChange={(e) => updateField("city", e.target.value)} maxLength={100} className={inputClass} />
                  </Field>
                  <Field id="profile-state" label="State">
                    <input id="profile-state" value={form.state} onChange={(e) => updateField("state", e.target.value)} maxLength={100} className={inputClass} />
                  </Field>
                  <Field id="profile-postal" label="PIN / Postal code" error={errors.postalCode}>
                    <input id="profile-postal" value={form.postalCode} onChange={(e) => updateField("postalCode", e.target.value)} maxLength={20} aria-invalid={Boolean(errors.postalCode)} className={inputClass} />
                  </Field>
                  <Field id="profile-country" label="Country">
                    <input id="profile-country" value={form.country} onChange={(e) => updateField("country", e.target.value)} maxLength={100} className={inputClass} />
                  </Field>
                </div>
                <div className="flex flex-wrap gap-2 pt-1">
                  <button
                    type="submit"
                    disabled={saveMutation.isPending}
                    className="cine-button-primary inline-flex items-center gap-2 px-4 py-2.5 text-sm font-semibold disabled:opacity-60"
                  >
                    {saveMutation.isPending ? <Loader2 size={15} className="animate-spin" /> : <Save size={15} />}
                    Save changes
                  </button>
                  <button
                    type="button"
                    onClick={() => setEditing(false)}
                    className="rounded-full border border-[var(--border)] px-4 py-2.5 text-sm text-[var(--text-secondary)] transition hover:border-[var(--brand)] hover:text-[var(--text-primary)]"
                  >
                    Cancel
                  </button>
                </div>
              </form>
            ) : (
              <div className="grid gap-2.5 text-sm">
                <div className="flex justify-between gap-3">
                  <span className="text-[var(--text-muted)]">Name</span>
                  <span className="truncate font-medium text-[var(--text-primary)]">{profile?.name || "—"}</span>
                </div>
                <div className="flex justify-between gap-3">
                  <span className="text-[var(--text-muted)]">Email</span>
                  <span className="truncate text-[var(--text-primary)]">{profile?.email || user?.email}</span>
                </div>
                <div className="flex justify-between gap-3">
                  <span className="text-[var(--text-muted)]">Phone</span>
                  <span className="text-[var(--text-primary)]">{profile?.phone || "Not added"}</span>
                </div>
                <div className="flex items-start justify-between gap-3">
                  <span className="flex items-center gap-1.5 text-[var(--text-muted)]"><MapPin size={13} /> Address</span>
                  <span className="max-w-[60%] text-right text-[var(--text-primary)]">
                    {hasAddress(profile) ? (
                      [
                        profile.addressLine1,
                        profile.addressLine2,
                        [profile.city, profile.state, profile.postalCode].filter(Boolean).join(", "),
                        profile.country,
                      ].filter(Boolean).join(" · ")
                    ) : (
                      "Not added"
                    )}
                  </span>
                </div>
                <p className="mt-1 text-[11px] leading-5 text-[var(--text-muted)]">
                  Email changes go through a verified email flow and are not editable here.
                </p>
                <button
                  type="button"
                  onClick={startEditing}
                  className="mt-1 inline-flex w-fit items-center gap-1.5 text-xs font-semibold text-[var(--brand-text)] hover:underline"
                >
                  <Pencil size={12} /> Edit details
                </button>
              </div>
            )}
          </SectionCard>

          {/* BOOKINGS */}
          <SectionCard
            id="bookings"
            icon={Ticket}
            title="My bookings"
            description="Your real booking history, summarised."
          >
            <div className="grid grid-cols-3 gap-2 text-center">
              <div className="rounded-xl bg-[var(--surface-soft)] p-2.5">
                <p className="text-lg font-bold text-[var(--text-primary)]">{bookings.length}</p>
                <p className="text-[10px] uppercase tracking-wider text-[var(--text-muted)]">Total</p>
              </div>
              <div className="rounded-xl bg-[var(--surface-soft)] p-2.5">
                <p className="text-lg font-bold text-[var(--text-primary)]">{upcoming.length}</p>
                <p className="text-[10px] uppercase tracking-wider text-[var(--text-muted)]">Upcoming</p>
              </div>
              <div className="rounded-xl bg-[var(--surface-soft)] p-2.5">
                <p className="text-lg font-bold text-[var(--text-primary)]">{cancelled.length}</p>
                <p className="text-[10px] uppercase tracking-wider text-[var(--text-muted)]">Cancelled</p>
              </div>
            </div>
            <button
              type="button"
              onClick={() => navigate("/My-Bookings")}
              className="mt-3 inline-flex items-center gap-1.5 text-xs font-semibold text-[var(--brand-text)] hover:underline"
            >
              View all bookings <ArrowRight size={13} />
            </button>
          </SectionCard>

          {/* REWARDS */}
          <SectionCard
            id="rewards"
            icon={Gift}
            title="Rewards & offers"
            description="Your CinePass membership rewards."
          >
            {rewardsQuery.isLoading ? (
              <p className="flex items-center gap-2 text-sm text-[var(--text-muted)]">
                <Loader2 size={15} className="animate-spin" /> Loading rewards…
              </p>
            ) : rewardsAvailable ? (
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div>
                  <p className="text-[11px] uppercase tracking-[0.14em] text-[var(--text-muted)]">Tier</p>
                  <p className="text-lg font-bold text-[var(--brand-text)]">{summary.tier || "Member"}</p>
                  <p className="text-xs text-[var(--text-secondary)]">
                    {summary.lifetimePoints ?? 0} lifetime points
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => navigate("/rewards")}
                  className="inline-flex items-center gap-1.5 rounded-full border border-[var(--brand)] px-3.5 py-2 text-xs font-semibold text-[var(--brand-text)] transition hover:bg-[var(--brand-subtle)]"
                >
                  Explore rewards <ArrowRight size={13} />
                </button>
              </div>
            ) : (
              <p className="text-sm text-[var(--text-muted)]">
                Rewards are unavailable right now. Your points and tier are never estimated.
              </p>
            )}
          </SectionCard>

          {/* NOTIFICATIONS */}
          <SectionCard
            id="notifications"
            icon={BellOff}
            title="Notifications"
            description="What CinePass sends you."
          >
            <p className="text-sm leading-6 text-[var(--text-secondary)]">
              Booking confirmations and account emails are sent to{" "}
              <span className="font-medium text-[var(--text-primary)]">{profile?.email || user?.email}</span>.
              Marketing preferences are not available yet, so no controls are shown.
            </p>
          </SectionCard>

          {/* SECURITY */}
          <SectionCard
            id="security"
            icon={ShieldCheck}
            title="Security & privacy"
            description="Protect your account."
          >
            <form onSubmit={submitPassword} className="grid gap-3" noValidate>
              <Field id="current-password" label="Current password" error={passwordErrors.currentPassword}>
                <input
                  id="current-password"
                  type="password"
                  autoComplete="current-password"
                  value={passwordForm.currentPassword}
                  onChange={(e) => setPasswordForm((f) => ({ ...f, currentPassword: e.target.value }))}
                  className={inputClass}
                />
              </Field>
              <div className="grid gap-3 sm:grid-cols-2">
                <Field id="new-password" label="New password" error={passwordErrors.newPassword}>
                  <input
                    id="new-password"
                    type="password"
                    autoComplete="new-password"
                    value={passwordForm.newPassword}
                    onChange={(e) => setPasswordForm((f) => ({ ...f, newPassword: e.target.value }))}
                    className={inputClass}
                  />
                </Field>
                <Field id="confirm-password" label="Confirm new password" error={passwordErrors.confirmPassword}>
                  <input
                    id="confirm-password"
                    type="password"
                    autoComplete="new-password"
                    value={passwordForm.confirmPassword}
                    onChange={(e) => setPasswordForm((f) => ({ ...f, confirmPassword: e.target.value }))}
                    className={inputClass}
                  />
                </Field>
              </div>
              <button
                type="submit"
                disabled={passwordMutation.isPending}
                className="inline-flex w-fit items-center gap-2 rounded-full border border-[var(--brand)] px-4 py-2.5 text-sm font-semibold text-[var(--brand-text)] transition hover:bg-[var(--brand-subtle)] disabled:opacity-60"
              >
                {passwordMutation.isPending ? <Loader2 size={15} className="animate-spin" /> : <Lock size={15} />}
                Change password
              </button>
              <p className="text-[11px] leading-5 text-[var(--text-muted)]">
                Changing your password signs out all devices, including this one.
              </p>
            </form>
          </SectionCard>

          {/* DANGER ZONE */}
          <SectionCard
            id="account"
            icon={AlertTriangle}
            title="Account management"
            description="Close your CinePass account."
          >
            <div className="rounded-xl border border-red-400/25 bg-red-400/[.06] p-3.5">
              <p className="text-sm font-semibold text-red-200">Danger zone</p>
              <p className="mt-1 text-xs leading-5 text-red-200/70">
                Closing your account signs you out permanently. Booking, payment, ticket and
                reward records are retained as required by law, and your personal details are
                anonymised.
              </p>
              <button
                type="button"
                onClick={() => {
                  setDeleteForm({ password: "", confirmation: "" });
                  setDeleteOpen(true);
                }}
                className="mt-3 inline-flex items-center gap-1.5 rounded-full border border-red-400/40 px-4 py-2 text-xs font-semibold text-red-200 transition hover:bg-red-400/10"
              >
                <Trash2 size={13} /> Delete account
              </button>
            </div>
          </SectionCard>
        </div>
      </div>

      {/* DELETE DIALOG */}
      {deleteOpen && (
        <div
          className="fixed inset-0 z-[150] flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm"
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) setDeleteOpen(false);
          }}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="delete-title"
            className="w-full max-w-md rounded-2xl border border-[var(--border)] bg-[var(--elevated)] p-5 shadow-2xl"
          >
            <div className="flex items-start gap-3">
              <span className="grid h-10 w-10 shrink-0 place-items-center rounded-full bg-red-400/10 text-red-300">
                <AlertTriangle size={18} />
              </span>
              <div>
                <h2 id="delete-title" className="text-base font-semibold text-[var(--text-primary)]">
                  Delete your account?
                </h2>
                <p className="mt-1 text-xs leading-5 text-[var(--text-muted)]">
                  This closes your account permanently. Your personal details are erased and
                  you are signed out everywhere. Financial and audit records stay retained.
                </p>
              </div>
            </div>

            <form
              className="mt-4 grid gap-3"
              onSubmit={(event) => {
                event.preventDefault();
                if (deleteMutation.isPending) return;
                if (deleteForm.confirmation.trim().toUpperCase() !== "DELETE") return;
                if (!deleteForm.password) return;
                deleteMutation.mutate({
                  password: deleteForm.password,
                  confirmation: "DELETE",
                });
              }}
            >
              <Field id="delete-password" label="Current password">
                <input
                  id="delete-password"
                  type="password"
                  autoComplete="current-password"
                  value={deleteForm.password}
                  onChange={(e) => setDeleteForm((f) => ({ ...f, password: e.target.value }))}
                  className={inputClass}
                />
              </Field>
              <Field id="delete-confirm" label='Type "DELETE" to confirm'>
                <input
                  id="delete-confirm"
                  value={deleteForm.confirmation}
                  onChange={(e) => setDeleteForm((f) => ({ ...f, confirmation: e.target.value }))}
                  className={inputClass}
                />
              </Field>
              <div className="flex flex-wrap justify-end gap-2 pt-1">
                <button
                  type="button"
                  onClick={() => setDeleteOpen(false)}
                  className="rounded-full border border-[var(--border)] px-4 py-2 text-sm text-[var(--text-secondary)] transition hover:border-[var(--brand)] hover:text-[var(--text-primary)]"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={
                    deleteMutation.isPending ||
                    !deleteForm.password ||
                    deleteForm.confirmation.trim().toUpperCase() !== "DELETE"
                  }
                  className="inline-flex items-center gap-1.5 rounded-full bg-red-500 px-4 py-2 text-sm font-semibold text-white transition hover:bg-red-600 disabled:cursor-not-allowed disabled:opacity-50"
                >
                  {deleteMutation.isPending ? <Loader2 size={15} className="animate-spin" /> : <Trash2 size={14} />}
                  Delete permanently
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </main>
  );
}
