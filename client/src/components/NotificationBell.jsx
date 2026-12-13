import React from "react";
import { Link, useLocation } from "react-router-dom";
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
} from "lucide-react";
import toast from "react-hot-toast";

import { useAuth } from "../context/AuthContext";
import {
  getNotifications,
  getUnreadNotificationCount,
  markAllNotificationsRead,
  markNotificationRead,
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

/**
 * Navbar notification bell: unread badge, recent-notifications popover and
 * shortcuts to the full notification centre. It is rendered only for a
 * signed-in customer; the API itself is authenticated too.
 */
export default function NotificationBell() {
  const { isAuthenticated } = useAuth();
  const queryClient = useQueryClient();
  const location = useLocation();
  const containerRef = React.useRef(null);
  const [open, setOpen] = React.useState(false);

  const unreadQuery = useQuery({
    queryKey: ["notifications", "unread-count"],
    queryFn: getUnreadNotificationCount,
    enabled: isAuthenticated,
    staleTime: 30_000,
    refetchInterval: 60_000,
    refetchOnWindowFocus: true,
  });

  const recentQuery = useQuery({
    queryKey: ["notifications", "recent"],
    queryFn: () => getNotifications({ size: 5 }),
    enabled: isAuthenticated && open,
    staleTime: 15_000,
  });

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ["notifications"] });
  };

  const markOne = useMutation({
    mutationFn: (id) => markNotificationRead(id),
    onSuccess: refresh,
    onError: (error) => toast.error(error?.message || "Could not update the notification."),
  });

  const markAll = useMutation({
    mutationFn: () => markAllNotificationsRead(),
    onSuccess: () => {
      refresh();
      toast.success("All notifications marked as read.");
    },
    onError: (error) => toast.error(error?.message || "Could not update notifications."),
  });

  React.useEffect(() => {
    setOpen(false);
  }, [location.pathname]);

  React.useEffect(() => {
    if (!open) return undefined;

    const onPointerDown = (event) => {
      if (containerRef.current && !containerRef.current.contains(event.target)) {
        setOpen(false);
      }
    };
    const onKeyDown = (event) => {
      if (event.key === "Escape") setOpen(false);
    };

    document.addEventListener("pointerdown", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("pointerdown", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [open]);

  if (!isAuthenticated) return null;

  const unread = Number(unreadQuery.data?.unreadCount || 0);
  const badge = unread > 99 ? "99+" : String(unread);
  const recent = Array.isArray(recentQuery.data?.notifications)
    ? recentQuery.data.notifications
    : [];

  return (
    <div className="relative" ref={containerRef}>
      <button
        type="button"
        aria-label={unread > 0 ? `Notifications, ${unread} unread` : "Notifications"}
        aria-haspopup="dialog"
        aria-expanded={open}
        title="Notifications"
        onClick={() => setOpen((value) => !value)}
        className="cine-icon-button relative grid h-10 w-10 place-items-center rounded-xl text-[var(--text-secondary)] transition hover:text-[var(--text-primary)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--focus-ring)]"
      >
        <Bell size={19} aria-hidden="true" />
        {unread > 0 && (
          <span
            aria-hidden="true"
            className="absolute right-1 top-1 grid min-w-[17px] place-items-center rounded-full bg-[var(--brand)] px-1 text-[9px] font-bold leading-[17px] text-[#031015]"
          >
            {badge}
          </span>
        )}
      </button>

      {open && (
        <div
          role="dialog"
          aria-label="Notifications"
          data-testid="notification-panel"
          className="cine-popover fixed right-3 top-[84px] z-[110] flex max-h-[min(65vh,calc(100dvh-100px))] w-[min(340px,calc(100vw-24px))] animate-cine-scale flex-col overflow-hidden rounded-xl border sm:absolute sm:right-0 sm:top-[calc(100%+10px)] sm:z-50 sm:max-h-[min(60vh,380px)] sm:w-[360px]"
        >
          <div className="flex items-center justify-between border-b border-[var(--border)] px-4 py-3">
            <p className="text-sm font-semibold text-[var(--text-primary)]">Notifications</p>
            {unread > 0 && (
              <button
                type="button"
                onClick={() => markAll.mutate()}
                disabled={markAll.isPending}
                className="inline-flex items-center gap-1 text-[11px] font-medium text-[var(--brand-text)] hover:underline disabled:opacity-60"
              >
                <CheckCheck size={13} aria-hidden="true" /> Mark all read
              </button>
            )}
          </div>

          <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain" data-testid="notification-panel-list">
            {recentQuery.isLoading ? (
              <p className="flex items-center gap-2 px-4 py-8 text-sm text-[var(--text-muted)]">
                <Loader2 size={15} className="animate-spin" /> Loading…
              </p>
            ) : recentQuery.isError ? (
              <div role="alert" className="px-4 py-6 text-sm text-red-300">
                {recentQuery.error?.message || "Could not load notifications."}
                <button type="button" onClick={() => recentQuery.refetch()} className="ml-2 underline">
                  Retry
                </button>
              </div>
            ) : recent.length === 0 ? (
              <div className="flex flex-col items-center px-4 py-6 text-center">
                <span className="grid h-10 w-10 place-items-center rounded-full border border-[var(--border)] bg-[var(--brand-subtle)] text-[var(--brand)]">
                  <Bell size={18} aria-hidden="true" />
                </span>
                <p className="mt-2 text-sm text-[var(--text-muted)]">You have no notifications yet.</p>
                <Link
                  to="/notifications"
                  onClick={() => setOpen(false)}
                  className="mt-1 text-[11px] font-semibold text-[var(--brand-text)] hover:underline"
                >
                  View all notifications
                </Link>
              </div>
            ) : (
              <ul className="divide-y divide-[var(--border)]">
                {recent.map((item) => {
                  const Icon = CATEGORY_ICON[item.category] || Bell;
                  const content = (
                    <>
                      <span className="mt-0.5 grid h-8 w-8 shrink-0 place-items-center rounded-lg border border-[var(--border)] bg-[var(--brand-subtle)] text-[var(--brand)]">
                        <Icon size={15} aria-hidden="true" />
                      </span>
                      <span className="min-w-0 flex-1">
                        <span className="flex items-start justify-between gap-2">
                          <span className={`truncate text-xs ${item.read ? "font-medium text-[var(--text-secondary)]" : "font-semibold text-[var(--text-primary)]"}`}>
                            {item.title}
                          </span>
                          <span className="shrink-0 text-[10px] text-[var(--text-muted)]">
                            {relativeTime(item.createdAt)}
                          </span>
                        </span>
                        <span className="mt-0.5 line-clamp-2 block text-[11px] leading-4 text-[var(--text-muted)]">
                          {item.message}
                        </span>
                      </span>
                      {!item.read && (
                        <span aria-label="Unread" className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-[var(--brand)]" />
                      )}
                    </>
                  );

                  return (
                    <li key={item.id}>
                      {item.actionUrl ? (
                        <Link
                          to={item.actionUrl}
                          onClick={() => {
                            if (!item.read) markOne.mutate(item.id);
                            setOpen(false);
                          }}
                          className="flex items-start gap-2.5 px-4 py-3 transition hover:bg-[var(--hover)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--focus-ring)]"
                        >
                          {content}
                        </Link>
                      ) : (
                        <button
                          type="button"
                          onClick={() => !item.read && markOne.mutate(item.id)}
                          className="flex w-full items-start gap-2.5 px-4 py-3 text-left transition hover:bg-[var(--hover)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--focus-ring)]"
                        >
                          {content}
                        </button>
                      )}
                    </li>
                  );
                })}
              </ul>
            )}
          </div>

          {recent.length > 0 && (
            <div className="border-t border-[var(--border)] p-2">
              <Link
                to="/notifications"
                className="block rounded-lg px-3 py-2 text-center text-xs font-semibold text-[var(--brand-text)] transition hover:bg-[var(--brand-subtle)]"
              >
                View all notifications
              </Link>
            </div>
          )}
        </div>
      )}
    </div>
  );
}
