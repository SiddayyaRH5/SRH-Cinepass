import React, { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, LifeBuoy, MessageSquarePlus, Send, ShieldCheck } from "lucide-react";
import toast from "react-hot-toast";

import { useAuth } from "../context/AuthContext";
import PageShell from "../components/PageShell";
import {
  createSupportTicket,
  getSupportTickets,
} from "../lib/supportApi";
import {
  CATEGORY_LABELS,
  PRIORITY_LABELS,
  STATUS_LABELS,
  STATUS_STYLES,
  SUPPORT_CATEGORIES,
  SUPPORT_PRIORITIES,
} from "../lib/supportConstants";

function FieldError({ message }) {
  if (!message) return null;
  return <p className="mt-1 text-xs text-rose-300">{message}</p>;
}

export default function Support() {
  const navigate = useNavigate();
  const { isAuthenticated } = useAuth();
  const queryClient = useQueryClient();

  const [subject, setSubject] = useState("");
  const [description, setDescription] = useState("");
  const [category, setCategory] = useState("BOOKING");
  const [priority, setPriority] = useState("MEDIUM");
  const [errors, setErrors] = useState({});

  const ticketsQuery = useQuery({
    queryKey: ["support", "tickets"],
    queryFn: getSupportTickets,
    enabled: isAuthenticated,
  });

  const createMutation = useMutation({
    mutationFn: (payload) => createSupportTicket(payload),
    onSuccess: (ticket) => {
      queryClient.invalidateQueries({ queryKey: ["support", "tickets"] });
      toast.success(`Ticket ${ticket.ticketReference} created`);
      setSubject("");
      setDescription("");
      setCategory("BOOKING");
      setPriority("MEDIUM");
      navigate(`/support/tickets/${ticket.ticketId}`);
    },
    onError: (error) => toast.error(error.message || "Could not create ticket"),
  });

  function validate() {
    const next = {};
    if (!subject.trim()) next.subject = "Subject is required";
    else if (subject.trim().length > 255) next.subject = "Subject must be 255 characters or fewer";
    if (!description.trim()) next.description = "Description is required";
    else if (description.trim().length > 4000)
      next.description = "Description must be 4000 characters or fewer";
    setErrors(next);
    return Object.keys(next).length === 0;
  }

  function submit(event) {
    event.preventDefault();
    if (!validate()) return;
    createMutation.mutate({
      subject: subject.trim(),
      description: description.trim(),
      category,
      priority,
    });
  }

  if (!isAuthenticated) {
    return (
      <PageShell className="max-w-3xl px-5 pb-16 text-center">
        <LifeBuoy className="mx-auto mb-4 text-primary" size={42} />
        <h1 className="text-2xl font-semibold">Customer Support</h1>
        <p className="mt-2 text-white/55">
          Please sign in to create support tickets and track their status.
        </p>
        <Link
          to="/login"
          className="mt-6 inline-block rounded-full bg-primary px-6 py-2.5 text-sm font-semibold text-ink"
        >
          Sign in
        </Link>
      </PageShell>
    );
  }

  return (
    <PageShell className="max-w-6xl px-5 pb-16 sm:px-8">
      <div className="mb-8 flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="mb-1 text-[11px] font-semibold uppercase tracking-[.2em] text-primary">
            We are here to help
          </p>
          <h1 className="text-3xl font-semibold tracking-tight sm:text-4xl">
            Customer Support
          </h1>
          <p className="mt-2 max-w-xl text-sm text-white/50">
            Create a ticket, reply to our agents and track progress. You can
            also chat with the AI assistant at any time.
          </p>
        </div>
        <Link
          to="/support/tickets"
          className="inline-flex items-center gap-2 rounded-full border border-white/15 px-4 py-2 text-sm text-white/70 transition hover:border-primary/50 hover:text-primary"
        >
          <ArrowLeft size={15} /> My tickets
        </Link>
      </div>

      <div className="grid gap-8 lg:grid-cols-[1.1fr_.9fr]">
        <section className="cine-glass rounded-2xl p-6 sm:p-8">
          <div className="mb-5 flex items-center gap-3">
            <span className="grid h-10 w-10 place-items-center rounded-xl bg-primary/10 text-primary">
              <MessageSquarePlus size={20} />
            </span>
            <div>
              <h2 className="text-lg font-semibold">Create a ticket</h2>
              <p className="text-xs text-white/45">
                Tell us what happened and we will get back to you.
              </p>
            </div>
          </div>

          <form onSubmit={submit} noValidate className="space-y-4">
            <div>
              <label htmlFor="support-subject" className="mb-1 block text-xs text-white/60">
                Subject
              </label>
              <input
                id="support-subject"
                value={subject}
                onChange={(event) => setSubject(event.target.value)}
                maxLength={255}
                placeholder="e.g. Payment deducted but ticket not issued"
                className="w-full rounded-xl border border-[var(--input-border)] bg-[var(--input)] px-3.5 py-2.5 text-sm outline-none transition focus:border-primary/60"
              />
              <FieldError message={errors.subject} />
            </div>

            <div className="grid gap-4 sm:grid-cols-2">
              <div>
                <label htmlFor="support-category" className="mb-1 block text-xs text-white/60">
                  Category
                </label>
                <select
                  id="support-category"
                  value={category}
                  onChange={(event) => setCategory(event.target.value)}
                  className="w-full rounded-xl border border-[var(--input-border)] bg-[var(--input)] px-3.5 py-2.5 text-sm text-[var(--text-primary)] outline-none transition focus:border-[var(--brand)] focus:ring-2 focus:ring-[var(--focus-ring)] disabled:cursor-not-allowed disabled:opacity-60"
                >
                  {SUPPORT_CATEGORIES.map((value) => (
                    <option key={value} value={value}>
                      {CATEGORY_LABELS[value]}
                    </option>
                  ))}
                </select>
              </div>
              <div>
                <label htmlFor="support-priority" className="mb-1 block text-xs text-white/60">
                  Priority
                </label>
                <select
                  id="support-priority"
                  value={priority}
                  onChange={(event) => setPriority(event.target.value)}
                  className="w-full rounded-xl border border-[var(--input-border)] bg-[var(--input)] px-3.5 py-2.5 text-sm text-[var(--text-primary)] outline-none transition focus:border-[var(--brand)] focus:ring-2 focus:ring-[var(--focus-ring)] disabled:cursor-not-allowed disabled:opacity-60"
                >
                  {SUPPORT_PRIORITIES.map((value) => (
                    <option key={value} value={value}>
                      {PRIORITY_LABELS[value]}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            <div>
              <label htmlFor="support-description" className="mb-1 block text-xs text-white/60">
                Description
              </label>
              <textarea
                id="support-description"
                value={description}
                onChange={(event) => setDescription(event.target.value)}
                rows={6}
                maxLength={4000}
                placeholder="Describe the issue, include booking or ticket references if you have them."
                className="w-full resize-y rounded-xl border border-[var(--input-border)] bg-[var(--input)] px-3.5 py-2.5 text-sm outline-none transition focus:border-primary/60"
              />
              <FieldError message={errors.description} />
            </div>

            <button
              type="submit"
              disabled={createMutation.isPending}
              className="inline-flex items-center gap-2 rounded-full bg-primary px-6 py-2.5 text-sm font-semibold text-ink transition hover:bg-primary-dull disabled:cursor-wait disabled:opacity-60"
            >
              <Send size={15} />
              {createMutation.isPending ? "Creating…" : "Create ticket"}
            </button>
          </form>
        </section>

        <section className="cine-glass rounded-2xl p-6 sm:p-8">
          <div className="mb-4 flex items-center justify-between">
            <h2 className="text-lg font-semibold">Recent tickets</h2>
            <Link to="/support/tickets" className="text-xs text-primary hover:underline">
              View all
            </Link>
          </div>

          {ticketsQuery.isLoading && (
            <p className="py-6 text-center text-sm text-white/45">Loading tickets…</p>
          )}
          {ticketsQuery.isError && (
            <div className="rounded-xl border border-rose-400/20 bg-rose-400/[.06] p-4 text-sm text-rose-200">
              <p>Could not load your tickets.</p>
              <button
                type="button"
                onClick={() => ticketsQuery.refetch()}
                className="mt-2 text-xs font-semibold text-rose-100 underline"
              >
                Retry
              </button>
            </div>
          )}
          {ticketsQuery.isSuccess && ticketsQuery.data?.length === 0 && (
            <p className="py-6 text-center text-sm text-white/45">
              No tickets yet. Create your first one above.
            </p>
          )}
          {ticketsQuery.data?.length > 0 && (
            <ul className="space-y-3">
              {ticketsQuery.data.slice(0, 6).map((ticket) => (
                <li key={ticket.ticketId}>
                  <Link
                    to={`/support/tickets/${ticket.ticketId}`}
                    className="block rounded-xl border border-white/[.07] bg-white/[.02] p-3.5 transition hover:border-primary/40"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span className="text-sm font-medium">{ticket.subject}</span>
                      <span
                        className={`rounded-full border px-2.5 py-0.5 text-[10px] font-semibold uppercase tracking-wide ${STATUS_STYLES[ticket.status] || ""}`}
                      >
                        {STATUS_LABELS[ticket.status] || ticket.status}
                      </span>
                    </div>
                    <p className="mt-1 text-[11px] text-white/40">
                      {ticket.ticketReference} · {CATEGORY_LABELS[ticket.category] || ticket.category}
                    </p>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>

      <p className="mt-8 flex items-center gap-2 text-xs text-white/35">
        <ShieldCheck size={14} className="text-primary/70" />
        Your tickets and conversations are visible only to you and our support team.
      </p>
    </PageShell>
  );
}
