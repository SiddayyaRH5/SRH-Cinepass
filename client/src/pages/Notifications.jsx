import React from "react";
import { Link } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Bell,
  CalendarClock,
  CheckCheck,
  CreditCard,
  Gift,
  Loader2,
  Megaphone,
  Star,
  Ticket,
  Trash2,
} from "lucide-react";
import toast from "react-hot-toast";

import { useAuth } from "../context/AuthContext";
import {
  clearNotifications,
  deleteNotification,
  getNotificationPreferences,
  getNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  updateNotificationPreferences,
} from "../lib/api";

const CATEGORY_ICON = {
  BOOKINGS: Ticket,
  PAYMENTS: CreditCard,
  REMINDERS: CalendarClock,
  REWARDS: Gift,
  OFFERS: Megaphone,
  WATCHLIST: Star,
  SYSTEM: Bell,
};

const FILTERS = [
  { id: "all", label: "All" },
  { id: "unread", label: "Unread" },
  { id: "BOOKINGS", label: "Bookings" },
  { id: "PAYMENTS", label: "Payments" },
  { id: "REMINDERS", label: "Reminders" },
  { id: "REWARDS", label: "Rewards" },
  { id: "OFFERS", label: "Offers" },
];

const PREFERENCE_FIELDS = [
  ["bookingNotificationsEnabled", "Booking updates"],
  ["paymentNotificationsEnabled", "Payment updates"],
  ["showRemindersEnabled", "Show reminders"],
  ["watchlistNotificationsEnabled", "Watchlist updates"],
  ["rewardNotificationsEnabled", "Rewards"],
  ["promotionalNotificationsEnabled", "Offers & promotions"],
  ["emailNotificationsEnabled", "Email notifications"],
];

function relativeTime(value) {
  if (!value) return "";
  const then = new Date(value).getTime();
  if (Number.isNaN(then)) return "";
  const minutes = Math.max(0, Math.round((Date.now() - then) / 60000));
  if (minutes < 1) return "just now";
  if (minutes < 60) return `${minutes}m ago`;
  const hours = Math.round(minutes / 60);
  if (hours < 24) return `${hours}h ago`;
  return `${Math.round(hours / 24)}d ago`;
}

function Skeleton() {
  return (
    <div className="space-y-2" aria-hidden="true">
      {[0, 1, 2, 3].map((row) => (
        <div key={row} className="animate-cine-pulse rounded-xl border border-[var(--border)] bg-[var(--surface)] p-4">
          <div className="h-3 w-1/3 rounded bg-[var(--surface-soft)]" />
          <div className="mt-2 h-2.5 w-2/3 rounded bg-[var(--surface-soft)]" />
        </div>
      ))}
    </div>
  );
}

export default function Notifications() {
  const { isAuthenticated } = useAuth();
  const queryClient = useQueryClient();
  const [filter, setFilter] = React.useState("all");
  const [page, setPage] = React.useState(0);

  const unreadOnly = filter === "unread";
  const category = filter !== "all" && filter !== "unread" ? filter : undefined;

  const listQuery = useQuery({
    queryKey: ["notifications", "page", page, filter],
    queryFn: () => getNotifications({ page, size: 10, category, unreadOnly }),
    enabled: isAuthenticated,
    staleTime: 15_000,
  });

  const preferencesQuery = useQuery({
    queryKey: ["notifications", "preferences"],
    queryFn: getNotificationPreferences,
    enabled: isAuthenticated,
    staleTime: 60_000,
  });

  const refresh = () => queryClient.invalidateQueries({ queryKey: ["notifications"] });

  const markOne = useMutation({
    mutationFn: (id) => markNotificationRead(id),
    onMutate: async (id) => {
      await queryClient.cancelQueries({ queryKey: ["notifications"] });
      const previousQueries = queryClient.getQueriesData({ queryKey: ["notifications", "page"] });
      queryClient.setQueriesData({ queryKey: ["notifications", "page"] }, (old) => {
        if (!old || !Array.isArray(old.notifications)) return old;
        let decremented = 0;
        const notifications = old.notifications.map((entry) => {
          if (entry.id === id && !entry.read) {
            decremented = 1;
            return { ...entry, read: true };
          }
          return entry;
        });
        return {
          ...old,
          notifications,
          unreadCount: Math.max(0, Number(old.unreadCount || 0) - decremented),
        };
      });
      return { previousQueries };
    },
    onError: (error, _id, context) => {
      if (context?.previousQueries) {
        context.previousQueries.forEach(([key, data]) => {
          queryClient.setQueryData(key, data);
        });
      }
      toast.error(error?.message || "Could not update the notification.");
    },
    onSettled: refresh,
  });
  const markAll = useMutation({
    mutationFn: () => markAllNotificationsRead(),
    onSuccess: () => {
      refresh();
      toast.success("All notifications marked as read.");
    },
    onError: (error) => toast.error(error?.message || "Could not update notifications."),
  });
  const removeOne = useMutation({
    mutationFn: (id) => deleteNotification(id),
    onSuccess: refresh,
    onError: (error) => toast.error(error?.message || "Could not delete the notification."),
  });
  const clearAll = useMutation({
    mutationFn: () => clearNotifications(),
    onSuccess: () => {
      refresh();
      toast.success("All notifications cleared.");
    },
    onError: (error) => toast.error(error?.message || "Could not clear notifications."),
  });
  const savePreferences = useMutation({
    mutationFn: (payload) => updateNotificationPreferences(payload),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["notifications", "preferences"] });
      toast.success("Notification preferences saved.");
    },
    onError: (error) => toast.error(error?.message || "Could not save preferences."),
  });

  const togglePreference = (key, current) => {
    savePreferences.mutate({ [key]: !current });
  };

  const data = listQuery.data;
  const items = Array.isArray(data?.notifications) ? data.notifications : [];
  const unreadCount = Number(data?.unreadCount || 0);

  React.useEffect(() => {
    setPage(0);
  }, [filter]);

  if (!isAuthenticated) {
    return (
      <main className="cine-page mx-auto max-w-3xl px-4 py-16 text-center">
        <Bell size={28} className="mx-auto text-[var(--brand)]" />
        <h1 className="mt-3 text-xl font-semibold text-[var(--text-primary)]">Sign in to see notifications</h1>
        <Link to="/login" className="cine-button-primary mt-5 inline-block px-5 py-2.5 text-sm font-semibold">
          Sign in
        </Link>
      </main>
    );
  }

  return (
    <main className="cine-page min-h-screen bg-[var(--page)] pb-10">
      <div className="mx-auto max-w-4xl px-4 sm:px-6 lg:px-8">
        <header className="mt-4 flex flex-wrap items-end justify-between gap-3">
          <div>
            <p className="cine-section-eyebrow">Your account</p>
            <h1 className="mt-1 text-2xl font-bold tracking-tight text-[var(--text-primary)] sm:text-3xl">
              Notifications
            </h1>
            <p className="mt-1 text-sm text-[var(--text-muted)]">
              {unreadCount > 0 ? `${unreadCount} unread` : "You are all caught up."}
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={() => markAll.mutate()}
              disabled={markAll.isPending || unreadCount === 0}
              className="inline-flex items-center gap-1.5 rounded-full border border-[var(--brand)] px-4 py-2 text-xs font-semibold text-[var(--brand-text)] transition hover:bg-[var(--brand-subtle)] disabled:opacity-50"
            >
              <CheckCheck size={14} /> Mark all read
            </button>
            <button
              type="button"
              onClick={() => {
                if (window.confirm("Clear all notifications? This cannot be undone.")) {
                  clearAll.mutate();
                }
              }}
              disabled={clearAll.isPending || items.length === 0}
              className="inline-flex items-center gap-1.5 rounded-full border border-red-400/30 px-4 py-2 text-xs font-medium text-red-300 transition hover:bg-red-400/10 disabled:opacity-50"
            >
              <Trash2 size={14} /> Clear all
            </button>
          </div>
        </header>

        <div role="tablist" aria-label="Notification filters" className="mt-4 flex gap-2 overflow-x-auto pb-1">
          {FILTERS.map((entry) => (
            <button
              key={entry.id}
              role="tab"
              aria-selected={filter === entry.id}
              onClick={() => setFilter(entry.id)}
              className={`shrink-0 rounded-full border px-3.5 py-1.5 text-xs font-medium transition ${
                filter === entry.id
                  ? "border-[var(--brand)] bg-[var(--brand-subtle)] text-[var(--brand-text)]"
                  : "border-[var(--border)] text-[var(--text-secondary)] hover:border-[var(--brand)] hover:text-[var(--text-primary)]"
              }`}
            >
              {entry.label}
            </button>
          ))}
        </div>

        <section aria-label="Notification list" className="mt-4">
          {listQuery.isLoading ? (
            <Skeleton />
          ) : listQuery.isError ? (
            <div role="alert" className="rounded-xl border border-red-400/25 bg-red-400/[.07] p-4 text-sm text-red-200">
              {listQuery.error?.message || "Could not load notifications."}
              <button type="button" onClick={() => listQuery.refetch()} className="ml-3 underline">
                Retry
              </button>
            </div>
          ) : items.length === 0 ? (
            <div className="rounded-2xl border border-dashed border-[var(--border)] px-4 py-12 text-center text-sm text-[var(--text-muted)]">
              <Bell size={22} className="mx-auto mb-2 opacity-60" />
              {filter === "all" ? "You have no notifications yet." : "No notifications match this filter."}
            </div>
          ) : (
            <ul className="space-y-2">
              {items.map((item) => {
                const Icon = CATEGORY_ICON[item.category] || Bell;
                return (
                  <li
                    key={item.id}
                    className={`rounded-xl border p-3.5 transition ${
                      item.read
                        ? "border-[var(--border)] bg-[var(--surface)]"
                        : "border-[rgba(8,185,245,0.35)] bg-[var(--brand-subtle)]"
                    }`}
                  >
                    <div className="flex items-start gap-3">
                      <span className="mt-0.5 grid h-9 w-9 shrink-0 place-items-center rounded-lg border border-[var(--border)] bg-[var(--surface)] text-[var(--brand)]">
                        <Icon size={16} aria-hidden="true" />
                      </span>
                      <div className="min-w-0 flex-1">
                        <div className="flex flex-wrap items-center justify-between gap-2">
                          <p className={`text-sm ${item.read ? "font-medium text-[var(--text-secondary)]" : "font-semibold text-[var(--text-primary)]"}`}>
                            {item.title}
                            {!item.read && (
                              <span className="ml-2 rounded-full bg-[var(--brand)] px-1.5 py-0.5 text-[9px] font-bold uppercase tracking-wide text-[#031015]">
                                New
                              </span>
                            )}
                          </p>
                          <span className="text-[10px] text-[var(--text-muted)]">{relativeTime(item.createdAt)}</span>
                        </div>
                        <p className="mt-1 text-xs leading-5 text-[var(--text-muted)]">{item.message}</p>
                        <div className="mt-2 flex flex-wrap items-center gap-3">
                          {item.actionUrl && (
                            <Link
                              to={item.actionUrl}
                              onClick={() => !item.read && markOne.mutate(item.id)}
                              className="text-[11px] font-semibold text-[var(--brand-text)] hover:underline"
                            >
                              Open
                            </Link>
                          )}
                          {!item.read && (
                            <button
                              type="button"
                              onClick={() => markOne.mutate(item.id)}
                              className="text-[11px] text-[var(--text-secondary)] hover:text-[var(--text-primary)] hover:underline"
                            >
                              Mark read
                            </button>
                          )}
                          <button
                            type="button"
                            onClick={() => removeOne.mutate(item.id)}
                            className="inline-flex items-center gap-1 text-[11px] text-[var(--text-muted)] hover:text-red-300"
                          >
                            <Trash2 size={11} /> Delete
                          </button>
                        </div>
                      </div>
                    </div>
                  </li>
                );
              })}
            </ul>
          )}

          {data && data.totalPages > 1 && (
            <div className="mt-4 flex items-center justify-between">
              <button
                type="button"
                disabled={page === 0}
                onClick={() => setPage((value) => Math.max(0, value - 1))}
                className="rounded-full border border-[var(--border)] px-4 py-2 text-xs text-[var(--text-secondary)] disabled:opacity-40"
              >
                Previous
              </button>
              <span className="text-xs text-[var(--text-muted)]">
                Page {data.page + 1} of {data.totalPages}
              </span>
              <button
                type="button"
                disabled={page + 1 >= data.totalPages}
                onClick={() => setPage((value) => value + 1)}
                className="rounded-full border border-[var(--border)] px-4 py-2 text-xs text-[var(--text-secondary)] disabled:opacity-40"
              >
                Next
              </button>
            </div>
          )}
        </section>

        <section
          aria-labelledby="notification-preferences"
          className="mt-6 rounded-2xl border border-[var(--border)] bg-[var(--surface)] p-4 sm:p-5"
        >
          <h2 id="notification-preferences" className="text-sm font-semibold text-[var(--text-primary)]">
            Notification preferences
          </h2>
          <p className="mt-1 text-xs text-[var(--text-muted)]">
            Essential booking and payment notices are always delivered in-app.
          </p>

          {preferencesQuery.isLoading ? (
            <p className="mt-3 flex items-center gap-2 text-sm text-[var(--text-muted)]">
              <Loader2 size={15} className="animate-spin" /> Loading preferences…
            </p>
          ) : preferencesQuery.isError ? (
            <div role="alert" className="mt-3 text-sm text-red-300">
              {preferencesQuery.error?.message || "Could not load preferences."}
              <button type="button" onClick={() => preferencesQuery.refetch()} className="ml-2 underline">
                Retry
              </button>
            </div>
          ) : (
            <ul className="mt-3 grid gap-2 sm:grid-cols-2">
              {PREFERENCE_FIELDS.map(([key, label]) => {
                const current = Boolean(preferencesQuery.data?.[key]);
                return (
                  <li key={key} className="flex items-center justify-between gap-3 rounded-xl bg-[var(--surface-soft)] px-3 py-2.5">
                    <span className="text-xs text-[var(--text-secondary)]">{label}</span>
                    <button
                      type="button"
                      role="switch"
                      aria-checked={current}
                      aria-label={label}
                      onClick={() => togglePreference(key, current)}
                      disabled={savePreferences.isPending}
                      className={`relative h-5 w-9 shrink-0 rounded-full transition ${
                        current ? "bg-[var(--brand)]" : "bg-[var(--border-strong)]"
                      } disabled:opacity-60`}
                    >
                      <span
                        aria-hidden="true"
                        className={`absolute top-0.5 h-4 w-4 rounded-full bg-white transition-all ${
                          current ? "left-[1.15rem]" : "left-0.5"
                        }`}
                      />
                    </button>
                  </li>
                );
              })}
            </ul>
          )}
        </section>
      </div>
    </main>
  );
}
