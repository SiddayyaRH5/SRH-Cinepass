import React from "react";
import { Link } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { LifeBuoy, Plus } from "lucide-react";

import { useAuth } from "../context/AuthContext";
import PageShell from "../components/PageShell";
import { getSupportTickets } from "../lib/supportApi";
import {
  CATEGORY_LABELS,
  STATUS_LABELS,
  STATUS_STYLES,
} from "../lib/supportConstants";

export default function SupportTickets() {
  const { isAuthenticated } = useAuth();

  const ticketsQuery = useQuery({
    queryKey: ["support", "tickets"],
    queryFn: getSupportTickets,
    enabled: isAuthenticated,
  });

  if (!isAuthenticated) {
    return (
      <PageShell className="max-w-3xl px-5 pb-16 text-center">
        <LifeBuoy className="mx-auto mb-4 text-primary" size={42} />
        <h1 className="text-2xl font-semibold">My support tickets</h1>
        <p className="mt-2 text-sm text-white/55">Please sign in to view your tickets.</p>
        <Link to="/login" className="mt-6 inline-block rounded-full bg-primary px-6 py-2.5 text-sm font-semibold text-ink">
          Sign in
        </Link>
      </PageShell>
    );
  }

  return (
    <PageShell className="max-w-5xl px-5 pb-16 sm:px-8">
      <div className="mb-7 flex flex-wrap items-center justify-between gap-4">
        <div>
          <p className="mb-1 text-[11px] font-semibold uppercase tracking-[.2em] text-primary">
            Support history
          </p>
          <h1 className="text-3xl font-semibold tracking-tight">My tickets</h1>
        </div>
        <Link
          to="/support"
          className="inline-flex items-center gap-2 rounded-full bg-primary px-5 py-2.5 text-sm font-semibold text-ink"
        >
          <Plus size={15} /> New ticket
        </Link>
      </div>

      {ticketsQuery.isLoading && (
        <p className="py-10 text-center text-sm text-white/45">Loading tickets…</p>
      )}

      {ticketsQuery.isError && (
        <div className="rounded-xl border border-rose-400/20 bg-rose-400/[.06] p-5 text-sm text-rose-200">
          <p>Could not load your tickets.</p>
          <button type="button" onClick={() => ticketsQuery.refetch()} className="mt-2 text-xs font-semibold underline">
            Retry
          </button>
        </div>
      )}

      {ticketsQuery.isSuccess && ticketsQuery.data?.length === 0 && (
        <div className="cine-glass rounded-2xl p-10 text-center">
          <p className="text-sm text-white/50">You have not created any support tickets yet.</p>
          <Link to="/support" className="mt-3 inline-block text-sm font-semibold text-primary hover:underline">
            Create one now
          </Link>
        </div>
      )}

      {ticketsQuery.data?.length > 0 && (
        <ul className="space-y-3">
          {ticketsQuery.data.map((ticket) => (
            <li key={ticket.ticketId}>
              <Link
                to={`/support/tickets/${ticket.ticketId}`}
                className="cine-glass block rounded-2xl p-5 transition hover:border-primary/40"
              >
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <h2 className="text-base font-semibold">{ticket.subject}</h2>
                    <p className="mt-1 text-[11px] text-white/40">
                      {ticket.ticketReference} · {CATEGORY_LABELS[ticket.category] || ticket.category} · {ticket.createdAt}
                    </p>
                  </div>
                  <span className={`rounded-full border px-3 py-1 text-[10px] font-semibold uppercase tracking-wide ${STATUS_STYLES[ticket.status] || ""}`}>
                    {STATUS_LABELS[ticket.status] || ticket.status}
                  </span>
                </div>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </PageShell>
  );
}
