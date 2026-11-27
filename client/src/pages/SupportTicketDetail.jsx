import React, { useEffect, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, CheckCircle2, LockKeyhole, RotateCcw, Send } from "lucide-react";
import toast from "react-hot-toast";

import { useAuth } from "../context/AuthContext";
import PageShell from "../components/PageShell";
import {
  getSupportMessages,
  getSupportTicket,
  postSupportMessage,
  reopenSupportTicket,
} from "../lib/supportApi";
import {
  CATEGORY_LABELS,
  PRIORITY_LABELS,
  STATUS_LABELS,
  STATUS_STYLES,
} from "../lib/supportConstants";

export default function SupportTicketDetail() {
  const { ticketId } = useParams();
  const { isAuthenticated } = useAuth();
  const queryClient = useQueryClient();
  const endRef = useRef(null);
  const [body, setBody] = useState("");

  const ticketQuery = useQuery({
    queryKey: ["support", "ticket", ticketId],
    queryFn: () => getSupportTicket(ticketId),
    enabled: isAuthenticated && !!ticketId,
  });

  const messagesQuery = useQuery({
    queryKey: ["support", "ticket", ticketId, "messages"],
    queryFn: () => getSupportMessages(ticketId),
    enabled: isAuthenticated && !!ticketId,
  });

  useEffect(() => {
    if (typeof endRef.current?.scrollIntoView === "function") {
      endRef.current.scrollIntoView({ behavior: "smooth" });
    }
  }, [messagesQuery.data]);

  const sendMutation = useMutation({
    mutationFn: (text) => postSupportMessage(ticketId, text),
    onSuccess: () => {
      setBody("");
      queryClient.invalidateQueries({ queryKey: ["support", "ticket", ticketId, "messages"] });
      queryClient.invalidateQueries({ queryKey: ["support", "ticket", ticketId] });
      queryClient.invalidateQueries({ queryKey: ["support", "tickets"] });
    },
    onError: (error) => toast.error(error.message || "Could not send reply"),
  });

  const reopenMutation = useMutation({
    mutationFn: () => reopenSupportTicket(ticketId),
    onSuccess: () => {
      toast.success("Ticket reopened");
      queryClient.invalidateQueries({ queryKey: ["support", "ticket", ticketId] });
      queryClient.invalidateQueries({ queryKey: ["support", "tickets"] });
    },
    onError: (error) => toast.error(error.message || "Could not reopen ticket"),
  });

  const ticket = ticketQuery.data;
  const messages = messagesQuery.data || [];
  const locked = ticket?.status === "CLOSED";

  return (
    <PageShell className="max-w-4xl px-5 pb-16 sm:px-8">
      <Link to="/support/tickets" className="mb-5 inline-flex items-center gap-2 text-xs text-white/50 hover:text-primary">
        <ArrowLeft size={14} /> Back to tickets
      </Link>

      {ticketQuery.isLoading && <p className="py-10 text-center text-sm text-white/45">Loading ticket…</p>}

      {ticketQuery.isError && (
        <div className="rounded-xl border border-rose-400/20 bg-rose-400/[.06] p-5 text-sm text-rose-200">
          <p>Could not load this ticket. It may not belong to your account.</p>
          <button type="button" onClick={() => ticketQuery.refetch()} className="mt-2 text-xs font-semibold underline">
            Retry
          </button>
        </div>
      )}

      {ticket && (
        <>
          <div className="cine-glass mb-6 rounded-2xl p-6">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <p className="text-[11px] font-semibold uppercase tracking-[.15em] text-primary">
                  {ticket.ticketReference}
                </p>
                <h1 className="mt-1 text-2xl font-semibold">{ticket.subject}</h1>
                <p className="mt-1 text-xs text-white/40">
                  {CATEGORY_LABELS[ticket.category] || ticket.category} · {PRIORITY_LABELS[ticket.priority] || ticket.priority} · {ticket.createdAt}
                </p>
              </div>
              <span className={`rounded-full border px-3 py-1 text-[10px] font-semibold uppercase tracking-wide ${STATUS_STYLES[ticket.status] || ""}`}>
                {STATUS_LABELS[ticket.status] || ticket.status}
              </span>
            </div>
            <p className="mt-4 whitespace-pre-wrap text-sm leading-6 text-white/65">{ticket.description}</p>
            {ticket.status === "RESOLVED" && (
              <button
                type="button"
                onClick={() => reopenMutation.mutate()}
                disabled={reopenMutation.isPending}
                className="mt-4 inline-flex items-center gap-2 rounded-full border border-white/15 px-4 py-2 text-xs text-white/70 transition hover:border-primary/50 hover:text-primary disabled:opacity-60"
              >
                <RotateCcw size={14} /> Reopen ticket
              </button>
            )}
          </div>

          <section className="cine-glass rounded-2xl p-6">
            <h2 className="mb-4 text-lg font-semibold">Conversation</h2>

            {messagesQuery.isLoading && <p className="py-6 text-center text-sm text-white/45">Loading conversation…</p>}
            {messagesQuery.isError && (
              <div className="rounded-xl border border-rose-400/20 p-4 text-sm text-rose-200">
                Could not load messages.{" "}
                <button type="button" onClick={() => messagesQuery.refetch()} className="font-semibold underline">Retry</button>
              </div>
            )}
            {messagesQuery.isSuccess && messages.length === 0 && (
              <p className="py-4 text-center text-sm text-white/40">No messages yet.</p>
            )}

            <ul className="space-y-4">
              {messages.map((message) => {
                const isAgent = message.authorRole === "AGENT";
                return (
                  <li key={message.messageId} className={`flex ${isAgent ? "justify-start" : "justify-end"}`}>
                    <div className={`max-w-[85%] rounded-2xl px-4 py-3 text-sm ${isAgent ? "border border-white/10 bg-white/[.04]" : "bg-primary/15 text-cyan-50"}`}>
                      <div className="mb-1 flex items-center gap-2 text-[10px] uppercase tracking-wide text-white/40">
                        {isAgent ? "SRH CinePass Support" : "You"}
                        <span>· {message.createdAt}</span>
                      </div>
                      <p className="whitespace-pre-wrap leading-6">{message.body}</p>
                    </div>
                  </li>
                );
              })}
            </ul>
            <div ref={endRef} />

            {locked ? (
              <p className="mt-5 flex items-center gap-2 rounded-xl border border-white/10 bg-white/[.02] p-4 text-xs text-white/45">
                <LockKeyhole size={14} /> This ticket is closed. Open a new ticket if you need more help.
              </p>
            ) : (
              <form
                className="mt-5 flex items-end gap-3"
                onSubmit={(event) => {
                  event.preventDefault();
                  const text = body.trim();
                  if (!text) return;
                  sendMutation.mutate(text);
                }}
              >
                <textarea
                  aria-label="Reply"
                  value={body}
                  onChange={(event) => setBody(event.target.value)}
                  rows={2}
                  maxLength={4000}
                  placeholder="Write a reply…"
                  className="flex-1 resize-none rounded-xl border border-white/10 bg-white/[.04] px-3.5 py-2.5 text-sm outline-none focus:border-primary/60"
                />
                <button
                  type="submit"
                  disabled={sendMutation.isPending || !body.trim()}
                  className="inline-flex h-11 items-center gap-2 rounded-xl bg-primary px-5 text-sm font-semibold text-ink transition hover:bg-primary-dull disabled:cursor-wait disabled:opacity-50"
                >
                  <Send size={15} /> Send
                </button>
              </form>
            )}
            {ticket.status === "RESOLVED" && (
              <p className="mt-3 flex items-center gap-2 text-xs text-emerald-300">
                <CheckCircle2 size={14} /> This ticket is resolved. Replying will reopen it.
              </p>
            )}
          </section>
        </>
      )}
    </PageShell>
  );
}
