import React from "react";
import { useNavigate } from "react-router-dom";
import {
  ArrowLeft,
  CalendarDays,
  CheckCircle2,
  Clock3,
  QrCode,
  Users,
  IndianRupee,
  Ticket,
  Loader2,
  XCircle,
  MapPin,
  ChevronRight,
} from "lucide-react";
import toast from "react-hot-toast";
import { getMyBookings } from "../lib/api";
import { getMyTickets } from "../lib/tickets";
import { seatLabels } from "../lib/seatLabels";
import { formatDate, formatDateTime, formatTime } from "../lib/formatters";
import { useAuth } from "../context/AuthContext";
import CancellationDialog from "../components/CancellationDialog";

const TICKET_STATUS = {
  BOOKED: {
    label: "Valid for entry",
    className:
      "bg-emerald-400/12 text-emerald-300 border border-emerald-400/20",
  },
  USED: {
    label: "Admitted",
    className: "bg-white/10 text-[var(--text-secondary)] border border-[var(--border)]",
  },
  CANCELLED: {
    label: "Cancelled",
    className: "bg-red-400/10 text-red-300 border border-red-400/20",
  },
  EXPIRED: {
    label: "Expired",
    className: "bg-amber-400/10 text-amber-200 border border-amber-400/20",
  },
};

export default function MyBookings() {
  const navigate = useNavigate();
  const { isAuthenticated } = useAuth();

  const [bookings, setBookings] = React.useState([]);
  const [ticketsByBooking, setTicketsByBooking] = React.useState({});
  const [loading, setLoading] = React.useState(true);

  React.useEffect(() => {
    if (!isAuthenticated) {
      setLoading(false);
      return;
    }

    let active = true;

    Promise.allSettled([getMyBookings(), getMyTickets()])
      .then(([bookingsResult, ticketsResult]) => {
        if (!active) return;

        if (bookingsResult.status === "fulfilled") {
          let nextBookings = Array.isArray(bookingsResult.value)
            ? bookingsResult.value
            : [];

          nextBookings = nextBookings.sort((a, b) => {
            const aDate = new Date(a.bookingDate);
            const bDate = new Date(b.bookingDate);
            if (isNaN(aDate) && isNaN(bDate)) return 0;
            if (isNaN(aDate)) return 1;
            if (isNaN(bDate)) return -1;
            return bDate - aDate;
          });

          setBookings(nextBookings);
        } else {
          toast.error(bookingsResult.reason?.message || "Unable to load bookings");
        }

        if (ticketsResult.status === "fulfilled") {
          const tickets = Array.isArray(ticketsResult.value) ? ticketsResult.value : [];
          setTicketsByBooking(
            tickets.reduce((map, ticket) => {
              if (ticket?.bookingId != null) map[ticket.bookingId] = ticket;
              return map;
            }, {})
          );
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, [isAuthenticated]);

  if (!isAuthenticated) {
    return (
      <main className="min-h-screen px-5 pt-36 text-center text-[var(--text-primary)]">
        <Ticket size={42} className="mx-auto text-[var(--brand-text)]" />
        <h1 className="mt-5 text-3xl font-semibold">Your tickets are waiting</h1>
        <p className="mt-2 text-[var(--text-muted)]">Sign in to view your booking history.</p>
        <button
          onClick={() => navigate("/login")}
          className="mt-7 rounded-full bg-[var(--brand)] px-6 py-3 text-sm font-semibold text-white transition hover:bg-[var(--brand-strong)]"
        >
          Sign in
        </button>
      </main>
    );
  }

  if (loading) {
    return (
      <main className="min-h-screen bg-[var(--page)] pt-28">
        <div className="mx-auto max-w-[1100px] px-5 sm:px-8">
          <div className="mb-8 h-8 w-40 animate-pulse rounded-full bg-[var(--surface-soft)]" />
          <div className="space-y-5">
            {[1, 2].map((i) => (
              <div key={i} className="h-[260px] animate-pulse rounded-[28px] border border-[var(--border)] bg-[var(--surface-soft)]" />
            ))}
          </div>
        </div>
      </main>
    );
  }

  return (
    <main className="min-h-screen bg-[var(--page)] px-4 pb-24 pt-28 text-[var(--text-primary)] sm:px-8 lg:px-12 md:pb-20">
      <div className="mx-auto max-w-[1100px]">
        <button
          onClick={() => navigate(-1)}
          className="mb-6 flex items-center gap-2 text-sm text-[var(--text-muted)] transition hover:text-[var(--text-primary)]"
        >
          <ArrowLeft size={17} />
          Back
        </button>

        <div className="mb-8 sm:mb-10">
          <p className="text-xs font-semibold uppercase tracking-[.25em] text-[var(--brand-text)]">
            Your cinema history
          </p>
          <h1 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">My Bookings</h1>
          <p className="mt-2 text-sm text-[var(--text-muted)]">
            {bookings.length} booking{bookings.length !== 1 ? "s" : ""} · tap a ticket to view your QR pass
          </p>
        </div>

        {bookings.length ? (
          <div className="space-y-5 sm:space-y-6">
            {bookings.map((booking, index) => (
              <Booking
                key={booking.id}
                booking={booking}
                ticket={ticketsByBooking[booking.id]}
                index={index}
              />
            ))}
          </div>
        ) : (
          <div className="rounded-[28px] border border-[var(--border)] bg-[linear-gradient(180deg,var(--surface),var(--surface-soft))] p-12 text-center shadow-[0_24px_60px_-40px_rgba(0,0,0,0.6)] sm:p-14">
            <div className="mx-auto flex h-16 w-16 items-center justify-center rounded-2xl border border-[var(--border)] bg-[var(--brand-subtle)]">
              <Ticket size={30} className="text-[var(--brand-text)]" />
            </div>
            <h2 className="mt-5 text-xl font-semibold">No bookings yet</h2>
            <p className="mx-auto mt-2 max-w-sm text-sm text-[var(--text-muted)]">
              Your next movie night is one tap away. Book a show and your digital ticket will appear here.
            </p>
            <button
              onClick={() => navigate("/movies")}
              className="mt-6 rounded-full bg-[var(--brand)] px-6 py-3 text-sm font-semibold text-white transition hover:bg-[var(--brand-strong)]"
            >
              Browse movies
            </button>
          </div>
        )}
      </div>
    </main>
  );
}

function Booking({ booking: b, ticket, index = 0 }) {
  const navigate = useNavigate();
  const [cancelOpen, setCancelOpen] = React.useState(false);

  const s = b.show || {};
  const m = s.movie || {};
  const t = s.theatre || {};
  const loc = t.location || {};
  const seats = Array.isArray(b.seatNumbers) ? b.seatNumbers : [];
  const cancelled = String(b.status || "").toUpperCase() === "CANCELLED";
  const ticketStatus = cancelled ? TICKET_STATUS.CANCELLED : TICKET_STATUS[ticket?.status] || null;
  const canViewTicket = Boolean(ticket?.ticketId);
  const confirmed = String(b.status || "").toUpperCase() === "CONFIRMED";
  const screenLabel = s.screenName || s.screen || (s.screenNumber ? `Screen ${s.screenNumber}` : null);

  const openTicket = () => {
    if (canViewTicket) navigate(`/tickets/${ticket.ticketId}`);
  };

  return (
    <article
      className="group overflow-hidden rounded-[28px] border border-[var(--border)] bg-[linear-gradient(180deg,color-mix(in_srgb,var(--surface)_96%,#08111f),var(--surface))] shadow-[0_20px_60px_-36px_rgba(0,0,0,0.75)] transition-[transform,border-color,box-shadow] duration-300 hover:-translate-y-[2px] hover:border-[color-mix(in_srgb,var(--brand)_45%,var(--border))] hover:shadow-[0_28px_70px_-38px_rgba(8,185,245,0.35)] motion-reduce:transition-none motion-reduce:hover:transform-none"
      style={{ animationDelay: `${Math.min(index, 6) * 40}ms` }}
    >
      <div className="grid md:grid-cols-[180px_1fr]">
        <button
          type="button"
          onClick={openTicket}
          disabled={!canViewTicket}
          className={`relative min-h-[220px] overflow-hidden text-left md:min-h-full ${canViewTicket ? "cursor-pointer" : "cursor-default"}`}
          aria-label={canViewTicket ? `Open ticket for ${m.title || "movie"}` : undefined}
        >
          {m.posterUrl ? (
            <img
              src={m.posterUrl}
              alt={m.title || "Movie poster"}
              className="absolute inset-0 h-full w-full object-cover transition-transform duration-500 group-hover:scale-[1.03] motion-reduce:transition-none"
              loading="lazy"
            />
          ) : (
            <div className="absolute inset-0 bg-[linear-gradient(135deg,#0f1f35,#09111f)]" />
          )}
          <div className="absolute inset-0 bg-gradient-to-t from-black/80 via-black/20 to-black/10 md:bg-gradient-to-r md:from-transparent md:via-black/10 md:to-black/35" />
          <div className="absolute inset-x-0 bottom-0 p-4 md:hidden">
            <p className="text-[10px] font-semibold uppercase tracking-[0.2em] text-cyan-200/90">Digital ticket</p>
          </div>
          {canViewTicket && (
            <div className="absolute right-3 top-3 rounded-full border border-white/15 bg-black/35 px-2.5 py-1 text-[10px] font-semibold uppercase tracking-[0.12em] text-white/90 backdrop-blur-sm">
              Tap to open
            </div>
          )}
        </button>

        <div className="relative p-5 sm:p-6">
          <div className="flex items-start justify-between gap-4">
            <div className="min-w-0">
              <div className="flex flex-wrap items-center gap-2">
                <span className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-[10px] font-semibold uppercase tracking-wider ${ticketStatus?.className || "bg-emerald-400/12 text-emerald-300 border border-emerald-400/20"}`}>
                  <CheckCircle2 size={12} />
                  {ticketStatus?.label || b.status || "CONFIRMED"}
                </span>
                {confirmed && canViewTicket && (
                  <span className="inline-flex items-center gap-1 rounded-full border border-[var(--border)] bg-[var(--surface-soft)] px-2.5 py-1 text-[10px] font-medium text-[var(--text-muted)]">
                    <QrCode size={11} /> QR ready
                  </span>
                )}
              </div>

              <h2 className="mt-3 text-xl font-semibold tracking-tight text-[var(--text-primary)] sm:text-2xl">
                {m.title || "Movie"}
              </h2>
              <p className="mt-1 flex items-center gap-1.5 text-sm text-[var(--text-muted)]">
                <MapPin size={14} className="shrink-0 text-[var(--brand-text)]" />
                <span className="truncate">{t.name || "Theatre"}{loc.city ? ` · ${loc.city}` : ""}</span>
              </p>
            </div>

            <div className="shrink-0 text-right">
              <p className="text-[10px] uppercase tracking-[0.14em] text-[var(--text-subtle)]">Booking</p>
              <p className="mt-1 font-mono text-sm text-[var(--text-secondary)]">#{b.id}</p>
            </div>
          </div>

          <div className="mt-5 grid gap-3 border-t border-dashed border-[var(--border)] pt-5 sm:grid-cols-2 lg:grid-cols-4">
            <Info icon={CalendarDays} label="Date" value={formatDate(s.showDate)} />
            <Info icon={Clock3} label="Show time" value={formatTime(s.showTime)} />
            <Info icon={Users} label="Seats" value={seats.length ? seatLabels(seats).join(", ") : "—"} />
            <Info icon={Ticket} label="Screen / Qty" value={`${screenLabel || "Screen TBA"} · ${seats.length || b.seatCount || 0} ticket${(seats.length || b.seatCount || 0) === 1 ? "" : "s"}`} />
          </div>

          <div className="mt-5 flex flex-col justify-between gap-4 border-t border-[var(--border)] pt-5 sm:flex-row sm:items-end">
            <div>
              <p className="text-[10px] uppercase tracking-[0.14em] text-[var(--text-subtle)]">Booked on</p>
              <p className="mt-1 text-xs text-[var(--text-muted)]">{formatDateTime(b.bookingDate)}</p>
            </div>

            <div className="flex flex-wrap items-center gap-3">
              {confirmed && (
                <button
                  type="button"
                  onClick={() => setCancelOpen(true)}
                  className="inline-flex items-center gap-2 rounded-full border border-[var(--border)] px-4 py-2.5 text-xs font-medium text-[var(--text-secondary)] transition hover:border-red-400/30 hover:text-red-300"
                >
                  <XCircle size={15} />
                  Cancel
                </button>
              )}

              {canViewTicket && (
                <button
                  type="button"
                  onClick={openTicket}
                  className="inline-flex items-center gap-2 rounded-full bg-[var(--brand)] px-5 py-2.5 text-xs font-semibold text-white shadow-[0_10px_24px_-14px_rgba(8,185,245,0.8)] transition hover:bg-[var(--brand-strong)]"
                >
                  <QrCode size={15} />
                  View Ticket
                  <ChevronRight size={14} />
                </button>
              )}

              {m.id && confirmed && (
                <button
                  type="button"
                  onClick={() => navigate(`/movie/${m.id}#audience-reviews`)}
                  className="rounded-full border border-[var(--border)] px-4 py-2.5 text-xs font-medium text-[var(--text-secondary)] transition hover:border-[color-mix(in_srgb,var(--brand)_45%,var(--border))] hover:text-[var(--brand-text)]"
                >
                  Review
                </button>
              )}

              <p className="ml-auto flex items-center gap-1 text-xl font-semibold text-[var(--text-primary)] sm:ml-2">
                <IndianRupee size={18} className="text-[var(--brand-text)]" />
                {Number(b.totalAmount || 0).toLocaleString("en-IN")}
              </p>
            </div>
          </div>
        </div>
      </div>

      {cancelOpen && <CancellationDialog booking={b} onClose={() => setCancelOpen(false)} />}
    </article>
  );
}

function Info({ icon: Icon, label, value }) {
  return (
    <div className="flex gap-3">
      {Icon ? (
        <div className="mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-[var(--brand-subtle)] text-[var(--brand-text)]">
          <Icon size={15} />
        </div>
      ) : null}
      <div className="min-w-0">
        <p className="text-[10px] uppercase tracking-wider text-[var(--text-subtle)]">{label}</p>
        <p className="mt-1 break-words text-sm text-[var(--text-primary)]">{value}</p>
      </div>
    </div>
  );
}
