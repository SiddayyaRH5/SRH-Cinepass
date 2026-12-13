import React from "react";
import { useNavigate, useParams } from "react-router-dom";
import {
  ArrowLeft,
  CalendarDays,
  CheckCircle2,
  Clock3,
  Download,
  Loader2,
  MapPin,
  QrCode,
  RefreshCw,
  Ticket as TicketIcon,
  Users,
  XCircle,
} from "lucide-react";

import BrandLogo from "../components/BrandLogo";
import {
  fetchTicketQrUrl,
  getTicket,
} from "../lib/tickets";
import {
  formatDate,
  formatDateTime,
  formatTime,
} from "../lib/formatters";
import { seatLabels } from "../lib/seatLabels";

const STATUS = {
  BOOKED: {
    label: "Valid for entry",
    icon: CheckCircle2,
    className: "ticket-status ticket-status--success",
  },
  USED: {
    label: "Admitted",
    icon: CheckCircle2,
    className: "ticket-status",
  },
  CANCELLED: {
    label: "Cancelled",
    icon: XCircle,
    className: "ticket-status ticket-status--danger",
  },
  EXPIRED: {
    label: "Expired",
    icon: XCircle,
    className: "ticket-status ticket-status--warning",
  },
};

export default function Ticket() {
  const { ticketId } = useParams();
  const navigate = useNavigate();

  const [ticket, setTicket] = React.useState(null);
  const [loading, setLoading] = React.useState(true);
  const [error, setError] = React.useState("");
  const [qrUrl, setQrUrl] = React.useState(null);
  const [qrError, setQrError] = React.useState("");
  const [qrLoading, setQrLoading] = React.useState(false);

  const loadTicket = React.useCallback(async () => {
    setLoading(true);
    setError("");

    try {
      const data = await getTicket(ticketId);
      setTicket(data);
    } catch (requestError) {
      setError(
        requestError.message ||
          "This ticket could not be loaded. Please try again."
      );
    } finally {
      setLoading(false);
    }
  }, [ticketId]);

  React.useEffect(() => {
    let active = true;

    setLoading(true);
    setError("");

    getTicket(ticketId)
      .then((data) => {
        if (active) setTicket(data);
      })
      .catch((requestError) => {
        if (active) {
          setError(
            requestError.message ||
              "This ticket does not exist or is no longer available."
          );
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, [ticketId]);

  React.useEffect(() => {
    let active = true;
    let objectUrl = null;

    if (!ticket?.ticketId) return undefined;

    setQrLoading(true);
    setQrError("");
    setQrUrl(null);

    fetchTicketQrUrl(ticket.ticketId)
      .then((url) => {
        objectUrl = url;

        if (active) {
          setQrUrl(url);
        } else {
          URL.revokeObjectURL(url);
        }
      })
      .catch((requestError) => {
        if (active) {
          setQrError(
            requestError.message ||
              "The QR code could not be loaded. Please try again."
          );
        }
      })
      .finally(() => {
        if (active) setQrLoading(false);
      });

    return () => {
      active = false;

      if (objectUrl) {
        URL.revokeObjectURL(objectUrl);
      }
    };
  }, [ticket?.ticketId]);

  if (loading) {
    return (
      <main className="min-h-screen px-4 pb-20 pt-32 sm:px-6">
        <div className="mx-auto max-w-[1100px] animate-pulse">
          <div className="h-5 w-32 rounded-full bg-[var(--surface-soft)]" />
          <div className="mt-8 grid gap-6 lg:grid-cols-[1fr_330px]">
            <div className="h-[520px] rounded-[28px] border border-[var(--border)] bg-[var(--surface-soft)]" />
            <div className="h-[420px] rounded-[28px] border border-[var(--border)] bg-[var(--surface-soft)]" />
          </div>
        </div>
      </main>
    );
  }

  if (error || !ticket) {
    return (
      <main className="min-h-screen px-5 pb-20 pt-36 text-center">
        <TicketIcon size={44} className="mx-auto text-[var(--error)]" />

        <h1 className="mt-5 text-2xl font-semibold">Ticket unavailable</h1>

        <p className="mx-auto mt-2 max-w-md text-sm text-[var(--text-secondary)]">
          {error || "This ticket does not exist or is no longer available."}
        </p>

        <div className="mt-7 flex flex-wrap justify-center gap-3">
          <button
            type="button"
            onClick={loadTicket}
            className="flex items-center gap-2 rounded-full bg-cyan-300 px-6 py-3 text-sm font-semibold text-slate-950 transition hover:bg-cyan-200"
          >
            <RefreshCw size={16} />
            Try again
          </button>

          <button
            type="button"
            onClick={() => navigate("/My-Bookings")}
            className="rounded-full border border-[var(--border-strong)] px-6 py-3 text-sm text-[var(--text-secondary)] transition hover:border-[var(--brand)] hover:text-[var(--text-primary)]"
          >
            My bookings
          </button>
        </div>
      </main>
    );
  }

  const status = STATUS[ticket.status] || STATUS.BOOKED;
  const StatusIcon = status.icon;
  const seats = seatLabels(ticket.seatNumbers);
  const admitted = ticket.status === "USED";

  return (
    <main className="min-h-screen px-4 pb-24 pt-24 sm:px-6 sm:pb-20 sm:pt-28 lg:px-10">
      <div className="mx-auto max-w-[1120px]">
        <div className="no-print mb-5 flex flex-col justify-between gap-4 sm:mb-7 sm:flex-row sm:items-end">
          <div>
            <button
              type="button"
              onClick={() => navigate("/My-Bookings")}
              className="mb-5 flex items-center gap-2 text-sm text-[var(--text-secondary)] transition hover:text-[var(--text-primary)]"
            >
              <ArrowLeft size={17} />
              My bookings
            </button>

            <p className="text-xs font-semibold uppercase tracking-[.25em] text-[var(--brand-text)]">
              SRH CinePass digital ticket
            </p>

            <h1 className="mt-2 text-2xl font-semibold sm:text-4xl">
              {admitted ? "Your movie ticket" : "Your cinema ticket"}
            </h1>
          </div>

          <div className="flex flex-wrap gap-3">
            <button
              type="button"
              onClick={() => window.print()}
              disabled={!qrUrl}
              title={
                qrUrl
                  ? "Print or save this ticket as a PDF"
                  : "The ticket QR code must load before printing"
              }
              className="flex items-center gap-2 rounded-full bg-cyan-300 px-5 py-3 text-sm font-semibold text-slate-950 transition hover:bg-cyan-200 disabled:cursor-not-allowed disabled:opacity-40"
            >
              <Download size={17} />
              Download / Print
            </button>
          </div>
        </div>

        <article className="print-area ticket-card overflow-hidden rounded-[24px] border sm:rounded-[28px]">
          <div className="grid grid-cols-1 md:grid-cols-[minmax(0,1fr)_300px] lg:grid-cols-[minmax(0,1fr)_330px]">
            <div className="ticket-panel relative min-w-0 p-5 sm:p-7 lg:p-8">
              <div className="flex flex-wrap items-start justify-between gap-4">
                <div className="ticket-brand flex min-w-0 items-center gap-3">
                  <BrandLogo variant="ticket" />

                  <div className="min-w-0">
                    <p className="text-sm font-semibold tracking-wide text-[var(--ticket-text)]">
                      SRH CinePass
                    </p>

                    <p className="ticket-label text-[10px] uppercase tracking-[.22em]">
                      Digital cinema ticket
                    </p>
                  </div>
                </div>

                <span
                  className={`flex items-center gap-1.5 rounded-full px-3 py-1.5 text-[10px] font-semibold uppercase tracking-wider ${status.className}`}
                >
                  <StatusIcon size={12} />
                  {status.label}
                </span>
              </div>

              <div className="mt-5 grid grid-cols-[minmax(0,0.84fr)_minmax(0,1.16fr)] items-start gap-2.5 sm:mt-8 sm:gap-6 md:grid-cols-[auto_minmax(0,1fr)] md:items-start">
                <div className="min-w-0">
                  <div className="aspect-[2/3] w-full max-w-[148px] overflow-hidden rounded-2xl border border-[var(--ticket-border)] bg-[var(--brand-subtle)] sm:max-w-[170px] md:h-40 md:w-28 md:max-w-none md:aspect-auto">
                    {ticket.moviePosterUrl ? (
                      <img
                        src={ticket.moviePosterUrl}
                        alt={ticket.movieTitle || "Movie poster"}
                        className="h-full w-full object-cover"
                      />
                    ) : (
                      <div className="grid h-full min-h-[180px] place-items-center text-[var(--ticket-accent)] md:min-h-0">
                        <TicketIcon size={34} />
                      </div>
                    )}
                  </div>

                  <p className="ticket-accent mt-3 text-[10px] font-semibold uppercase tracking-[.2em] md:hidden">
                    Now showing
                  </p>
                  <h2 className="mt-1 break-words text-[1.05rem] font-semibold leading-tight text-[var(--ticket-text)] sm:text-2xl md:hidden">
                    {ticket.movieTitle || "Movie"}
                  </h2>
                  <p className="ticket-muted mt-2 flex items-start gap-1.5 break-words text-[11px] leading-4 sm:text-sm md:hidden">
                    <MapPin size={13} className="mt-0.5 shrink-0 text-[var(--ticket-accent)]" />
                    <span className="min-w-0">
                      {ticket.theatreName || "Theatre"}
                      {ticket.theatreCity ? ` · ${ticket.theatreCity}` : ""}
                    </span>
                  </p>
                  {ticket.screenNumber ? (
                    <p className="ticket-muted mt-1 text-[11px] sm:text-sm md:hidden">
                      Screen {ticket.screenNumber}
                    </p>
                  ) : null}
                </div>

                <div className="min-w-0 md:hidden">
                  <div className="ticket-qr-frame relative mx-auto w-full max-w-[176px] overflow-hidden rounded-2xl border border-[var(--ticket-border)] bg-white p-2 shadow-[0_16px_36px_rgba(0,0,0,.16)] sm:max-w-[200px]">
                    {qrLoading ? (
                      <div className="grid aspect-square w-full place-items-center bg-slate-100 text-slate-500">
                        <Loader2 className="animate-spin" size={24} />
                      </div>
                    ) : qrUrl ? (
                      <img
                        src={qrUrl}
                        alt="SRH CinePass ticket QR code"
                        className="ticket-qr aspect-square w-full object-contain"
                      />
                    ) : (
                      <div className="grid aspect-square w-full place-items-center bg-slate-100 px-3 text-center text-[11px] text-slate-500">
                        {qrError || "QR code unavailable"}
                      </div>
                    )}

                    {ticket.status !== "BOOKED" && (
                      <div className="absolute inset-0 grid place-items-center bg-slate-950/70 backdrop-blur-[1px]">
                        <span className="rotate-[-8deg] rounded-xl border-2 border-white/70 px-3 py-1.5 text-sm font-bold uppercase tracking-widest text-white">
                          {status.label}
                        </span>
                      </div>
                    )}
                  </div>
                  <p className="ticket-accent mt-2.5 text-center text-[10px] font-semibold uppercase tracking-[.22em]">
                    Scan for entry
                  </p>
                  <p className="ticket-label mt-1 text-center text-[9px] uppercase tracking-[.14em]">
                    Show at theatre entrance
                  </p>
                  <p className="ticket-muted mt-2 break-all text-center font-mono text-[10px] leading-4 sm:text-xs">
                    {ticket.ticketReference || "—"}
                  </p>
                </div>

                <div className="hidden min-w-0 md:block">
                  <p className="ticket-accent text-[10px] font-semibold uppercase tracking-[.24em]">
                    Now showing
                  </p>

                  <h2 className="mt-2 break-words text-2xl font-semibold leading-tight text-[var(--ticket-text)] sm:text-3xl lg:text-4xl">
                    {ticket.movieTitle || "Movie"}
                  </h2>

                  <p className="ticket-muted mt-3 flex items-start gap-2 break-words text-sm">
                    <MapPin size={15} className="mt-0.5 shrink-0 text-[var(--ticket-accent)]" />
                    <span className="min-w-0">
                      {ticket.theatreName || "Theatre"}
                      {ticket.theatreCity ? ` · ${ticket.theatreCity}` : ""}
                    </span>
                  </p>

                  {ticket.screenNumber ? (
                    <p className="ticket-muted mt-1 text-sm">
                      Screen {ticket.screenNumber}
                    </p>
                  ) : null}
                </div>
              </div>

              <div className="ticket-divider my-6 border-t border-dashed sm:my-7" />

              <div className="grid grid-cols-2 gap-x-3 gap-y-4 sm:gap-5 lg:grid-cols-3">
                <Detail
                  icon={CalendarDays}
                  label="Show date"
                  value={formatDate(ticket.showDate)}
                />

                <Detail
                  icon={Clock3}
                  label="Show time"
                  value={formatTime(ticket.showTime)}
                />

                <Detail
                  icon={Users}
                  label="Seats"
                  value={seats.length ? seats.join(", ") : "—"}
                />

                <Detail
                  label="Ticket quantity"
                  value={`${ticket.quantity ?? seats.length} ticket${
                    (ticket.quantity ?? seats.length) === 1 ? "" : "s"
                  }`}
                />

                <Detail
                  label="Booking reference"
                  value={ticket.ticketReference || "—"}
                  mono
                />

                <Detail
                  label="Booked on"
                  value={formatDateTime(ticket.bookingTimestamp)}
                />
              </div>

              {Array.isArray(ticket.seats) && ticket.seats.length > 0 && (
                <div className="ticket-note mt-6 rounded-2xl border p-4">
                  <p className="ticket-label text-[10px] font-semibold uppercase tracking-[.22em]">
                    Seat status
                  </p>
                  <div className="mt-3 flex flex-wrap gap-2">
                    {ticket.seats.map((seat) => {
                      const seatStatus = String(seat.status || "ACTIVE").toUpperCase();
                      const tone =
                        seatStatus === "CANCELLED"
                          ? "ticket-seat ticket-seat--danger line-through"
                          : seatStatus === "ADMITTED"
                            ? "ticket-seat ticket-seat--success"
                            : "ticket-seat";

                      return (
                        <span
                          key={`${seat.seatNumber}-${seatStatus}`}
                          className={`rounded-full px-3 py-1.5 text-xs font-semibold ${tone}`}
                        >
                          {seat.seatNumber} · {seatStatus.toLowerCase()}
                        </span>
                      );
                    })}
                  </div>
                </div>
              )}

              <div className="ticket-divider mt-7 flex flex-col justify-between gap-3 border-t pt-5 sm:flex-row sm:items-center">
                <div className="min-w-0">
                  <p className="ticket-label text-[10px] uppercase tracking-[.22em]">
                    Guest
                  </p>

                  <p className="mt-1 break-words text-sm font-medium text-[var(--ticket-text)]">
                    {ticket.customerName || "SRH CinePass customer"}
                  </p>
                </div>

                <div className="min-w-0 sm:text-right">
                  <p className="ticket-label text-[10px] uppercase tracking-[.22em]">
                    Booking status
                  </p>

                  <p className="ticket-accent mt-1 break-words text-sm font-semibold">
                    {ticket.bookingStatus || "CONFIRMED"}
                  </p>
                </div>
              </div>

              <div className="ticket-note mt-5 rounded-2xl border p-4 text-[11px] leading-5">
                Present this QR code at the theatre entrance. The QR code is
                checked online by authorised staff and can be used only once.
              </div>

              <div className="mt-4 flex items-center justify-between gap-3 border-t border-dashed border-[var(--ticket-divider)] pt-4 text-[10px] uppercase tracking-[.16em] text-[var(--ticket-label)] md:hidden">
                <span>{ticket.status === "BOOKED" ? "Single entry \u00b7 Non-transferable" : status.label}</span>
                <span className="text-right">Issued {formatDateTime(ticket.issuedAt)}</span>
              </div>
            </div>

            <aside className="ticket-entry-panel relative hidden min-w-0 flex-col justify-between border-t p-5 sm:p-7 md:flex lg:border-l lg:border-t-0 lg:p-8">
              <div>
                <div className="flex items-center justify-between gap-3">
                  <p className="ticket-accent text-[10px] font-semibold uppercase tracking-[.24em]">
                    Entry pass
                  </p>

                  <QrCode size={18} className="ticket-accent shrink-0 opacity-70" />
                </div>

                <div className="ticket-qr-frame relative mx-auto mt-5 w-full max-w-[260px] overflow-hidden rounded-2xl border border-[var(--ticket-border)] p-3 shadow-[0_20px_50px_rgba(0,0,0,.18)]">
                  {qrLoading ? (
                    <div className="grid aspect-square w-full place-items-center bg-slate-100 text-slate-500">
                      <Loader2 className="animate-spin" size={26} />
                    </div>
                  ) : qrUrl ? (
                    <img
                      src={qrUrl}
                      alt="SRH CinePass ticket QR code"
                      className="ticket-qr aspect-square w-full max-w-[230px] object-contain"
                    />
                  ) : (
                    <div className="grid aspect-square w-full place-items-center bg-slate-100 px-5 text-center text-xs text-slate-500">
                      {qrError || "QR code unavailable"}
                    </div>
                  )}

                  {ticket.status !== "BOOKED" && (
                    <div className="absolute inset-0 grid place-items-center bg-slate-950/70 backdrop-blur-[1px]">
                      <span className="rotate-[-8deg] rounded-xl border-2 border-white/70 px-4 py-2 text-lg font-bold uppercase tracking-widest text-white">
                        {status.label}
                      </span>
                    </div>
                  )}
                </div>

                <p className="ticket-label mt-4 text-center text-[10px] uppercase tracking-[.2em]">
                  Scan at entrance
                </p>

                <p className="ticket-muted mt-2 break-all text-center font-mono text-sm">
                  {ticket.ticketReference}
                </p>
              </div>

              <div className="ticket-divider mt-6 border-t pt-4 text-center">
                <p className="ticket-label text-[10px] uppercase tracking-[.2em]">
                  {ticket.status === "BOOKED"
                    ? "Single entry · Non-transferable"
                    : status.label}
                </p>

                <p className="ticket-label mt-2 text-[10px]">
                  Issued {formatDateTime(ticket.issuedAt)}
                </p>
              </div>
            </aside>
          </div>
        </article>

        <div className="no-print mt-6 flex flex-col justify-between gap-3 rounded-2xl border border-[var(--border)] bg-[var(--surface-soft)] p-4 text-xs text-[var(--text-secondary)] sm:flex-row sm:items-center">
          <p>
            Tip: choose <span className="text-[var(--text-primary)]">Save as PDF</span> in
            your browser&apos;s print dialog to download this ticket.
          </p>

          <p className="text-[var(--text-muted)]">
            Ticket reference {ticket.ticketReference}
          </p>
        </div>
      </div>
    </main>
  );
}

function Detail({ icon: Icon, label, value, mono = false }) {
  return (
    <div className="min-w-0">
      <p className="ticket-label flex items-center gap-1.5 text-[10px] uppercase tracking-[.2em]">
        {Icon ? <Icon size={12} className="ticket-accent shrink-0" /> : null}
        {label}
      </p>

      <p
        className={`ticket-muted mt-1.5 break-words text-sm ${
          mono ? "font-mono" : ""
        }`}
      >
        {value || "—"}
      </p>
    </div>
  );
}
