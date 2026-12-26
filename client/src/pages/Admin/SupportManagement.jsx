import React, { useEffect, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import toast from "react-hot-toast";

import { useDebouncedValue } from "../../hooks/useDebouncedValue";
import {
  assignAdminTicket,
  getAdminSupportMessages,
  getAdminSupportTicket,
  getAdminSupportTickets,
  postAdminSupportNote,
  postAdminSupportReply,
  updateAdminTicketPriority,
  updateAdminTicketStatus,
} from "../../lib/supportApi";
import {
  CATEGORY_LABELS,
  PRIORITY_LABELS,
  STATUS_LABELS,
  STATUS_STYLES,
  SUPPORT_CATEGORIES,
  SUPPORT_PRIORITIES,
  SUPPORT_STATUSES,
} from "../../lib/supportConstants";

function Stat({ label, value, accent }) {
  return (
    <div className="rounded-xl border border-white/[.08] bg-white/[.02] p-4">
      <p className={`text-2xl font-semibold ${accent || "text-white"}`}>{value}</p>
      <p className="mt-1 text-[11px] uppercase tracking-wider text-white/40">{label}</p>
    </div>
  );
}

export default function AdminSupport() {
  const queryClient = useQueryClient();
  const [filters, setFilters] = useState({
    status: "",
    priority: "",
    category: "",
    search: "",
    sort: "newest",
  });
  const [selectedId, setSelectedId] = useState(null);
  const [reply, setReply] = useState("");
  const [note, setNote] = useState("");

  const debouncedSearch = useDebouncedValue(filters.search, 350);
  const queryFilters = useMemo(
    () => ({
      ...filters,
      search: debouncedSearch.trim(),
    }),
    [filters, debouncedSearch]
  );

  const listQuery = useQuery({
    queryKey: ["admin", "support", queryFilters],
    queryFn: ({ signal }) => getAdminSupportTickets(queryFilters, { signal }),
  });

  const ticketQuery = useQuery({
    queryKey: ["admin", "support", selectedId],
    queryFn: () => getAdminSupportTicket(selectedId),
    enabled: !!selectedId,
  });

  const messagesQuery = useQuery({
    queryKey: ["admin", "support", selectedId, "messages"],
    queryFn: () => getAdminSupportMessages(selectedId),
    enabled: !!selectedId,
  });

  useEffect(() => {
    if (listQuery.data?.length && !selectedId) {
      setSelectedId(listQuery.data[0].ticketId);
    }
  }, [listQuery.data, selectedId]);

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ["admin", "support"] });
  };

  const statusMutation = useMutation({
    mutationFn: (status) => updateAdminTicketStatus(selectedId, status),
    onSuccess: () => {
      toast.success("Status updated");
      refresh();
    },
    onError: (error) => toast.error(error.message || "Could not update status"),
  });

  const priorityMutation = useMutation({
    mutationFn: (priority) => updateAdminTicketPriority(selectedId, priority),
    onSuccess: () => {
      toast.success("Priority updated");
      refresh();
    },
    onError: (error) => toast.error(error.message || "Could not update priority"),
  });

  const replyMutation = useMutation({
    mutationFn: (body) => postAdminSupportReply(selectedId, body),
    onSuccess: () => {
      setReply("");
      queryClient.invalidateQueries({ queryKey: ["admin", "support", selectedId, "messages"] });
      refresh();
    },
    onError: (error) => toast.error(error.message || "Could not send reply"),
  });

  const noteMutation = useMutation({
    mutationFn: (body) => postAdminSupportNote(selectedId, body),
    onSuccess: () => {
      setNote("");
      queryClient.invalidateQueries({ queryKey: ["admin", "support", selectedId, "messages"] });
    },
    onError: (error) => toast.error(error.message || "Could not save note"),
  });

  const assignMutation = useMutation({
    mutationFn: (userId) => assignAdminTicket(selectedId, userId),
    onSuccess: () => {
      toast.success("Ticket assigned");
      refresh();
    },
    onError: (error) => toast.error(error.message || "Could not assign ticket"),
  });

  const tickets = listQuery.data || [];
  const counts = {
    total: tickets.length,
    open: tickets.filter((ticket) => ticket.status === "OPEN").length,
    inProgress: tickets.filter((ticket) => ticket.status === "IN_PROGRESS").length,
    waiting: tickets.filter((ticket) => ticket.status === "WAITING_FOR_CUSTOMER").length,
    resolved: tickets.filter((ticket) => ticket.status === "RESOLVED").length,
    urgent: tickets.filter((ticket) => ticket.priority === "URGENT").length,
  };

  const ticket = ticketQuery.data;
  const messages = messagesQuery.data || [];

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold">Support Management</h1>
        <p className="mt-1 text-sm text-white/45">
          Review, assign and respond to customer support tickets.
        </p>
      </div>

      <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-6">
        <Stat label="Total" value={counts.total} />
        <Stat label="Open" value={counts.open} accent="text-sky-300" />
        <Stat label="In Progress" value={counts.inProgress} accent="text-violet-300" />
        <Stat label="Waiting" value={counts.waiting} accent="text-amber-300" />
        <Stat label="Resolved" value={counts.resolved} accent="text-emerald-300" />
        <Stat label="Urgent" value={counts.urgent} accent="text-rose-300" />
      </div>

      <div className="flex flex-wrap gap-2">
        <input
          aria-label="Search tickets"
          value={filters.search}
          onChange={(event) => setFilters((prev) => ({ ...prev, search: event.target.value }))}
          placeholder="Search by reference or subject"
          className="min-w-[200px] flex-1 rounded-lg border border-white/10 bg-white/[.04] px-3 py-2 text-sm outline-none focus:border-primary/50"
        />
        <select
          aria-label="Filter by status"
          value={filters.status}
          onChange={(event) => setFilters((prev) => ({ ...prev, status: event.target.value }))}
          className="rounded-lg border border-white/10 bg-[#0d1017] px-3 py-2 text-sm"
        >
          <option value="">All statuses</option>
          {SUPPORT_STATUSES.map((status) => (
            <option key={status} value={status}>{STATUS_LABELS[status]}</option>
          ))}
        </select>
        <select
          aria-label="Filter by priority"
          value={filters.priority}
          onChange={(event) => setFilters((prev) => ({ ...prev, priority: event.target.value }))}
          className="rounded-lg border border-white/10 bg-[#0d1017] px-3 py-2 text-sm"
        >
          <option value="">All priorities</option>
          {SUPPORT_PRIORITIES.map((priority) => (
            <option key={priority} value={priority}>{PRIORITY_LABELS[priority]}</option>
          ))}
        </select>
        <select
          aria-label="Filter by category"
          value={filters.category}
          onChange={(event) => setFilters((prev) => ({ ...prev, category: event.target.value }))}
          className="rounded-lg border border-white/10 bg-[#0d1017] px-3 py-2 text-sm"
        >
          <option value="">All categories</option>
          {SUPPORT_CATEGORIES.map((category) => (
            <option key={category} value={category}>{CATEGORY_LABELS[category]}</option>
          ))}
        </select>
        <select
          aria-label="Sort tickets"
          value={filters.sort}
          onChange={(event) => setFilters((prev) => ({ ...prev, sort: event.target.value }))}
          className="rounded-lg border border-white/10 bg-[#0d1017] px-3 py-2 text-sm"
        >
          <option value="newest">Newest</option>
          <option value="oldest">Oldest</option>
          <option value="priority">Priority</option>
        </select>
      </div>

      <div className="grid gap-5 lg:grid-cols-[minmax(280px,380px)_1fr]">
        <div className="cine-glass max-h-[70vh] overflow-y-auto rounded-2xl">
          {listQuery.isLoading && (
            <div role="status" aria-label="Loading tickets" className="divide-y divide-white/[.05]">
              {Array.from({ length: 5 }).map((_, idx) => (
                <div key={idx} className="space-y-2 px-4 py-3">
                  <div className="flex items-center justify-between gap-2">
                    <div className="cine-skeleton h-4 w-2/3 rounded" />
                    <div className="cine-skeleton h-4 w-16 rounded-full" />
                  </div>
                  <div className="cine-skeleton h-3 w-1/2 rounded" />
                </div>
              ))}
            </div>
          )}
          {listQuery.isError && (
            <div className="p-5 text-sm text-rose-200">
              Could not load tickets.{" "}
              <button type="button" onClick={() => listQuery.refetch()} className="font-semibold underline">Retry</button>
            </div>
          )}
          {listQuery.isSuccess && tickets.length === 0 && (
            <p className="p-5 text-sm text-white/45">No tickets match these filters.</p>
          )}
          <ul>
            {tickets.map((item) => (
              <li key={item.ticketId}>
                <button
                  type="button"
                  onClick={() => setSelectedId(item.ticketId)}
                  className={`w-full border-b border-white/[.05] px-4 py-3 text-left transition hover:bg-white/[.03] ${selectedId === item.ticketId ? "bg-primary/[.07]" : ""}`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="truncate text-sm font-medium">{item.subject}</span>
                    <span className={`shrink-0 rounded-full border px-2 py-0.5 text-[9px] uppercase ${STATUS_STYLES[item.status] || ""}`}>
                      {STATUS_LABELS[item.status] || item.status}
                    </span>
                  </div>
                  <p className="mt-1 text-[11px] text-white/35">
                    {item.ticketReference} · {item.customerName || "Customer"} · {item.createdAt}
                  </p>
                </button>
              </li>
            ))}
          </ul>
        </div>

        <div className="cine-glass rounded-2xl p-5">
          {ticketQuery.isLoading && <p className="text-sm text-white/45">Loading ticket…</p>}
          {!ticket && !ticketQuery.isLoading && (
            <p className="text-sm text-white/45">Select a ticket to view details.</p>
          )}
          {ticket && (
            <>
              <div className="flex flex-wrap items-start justify-between gap-3">
                <div>
                  <p className="text-[11px] font-semibold uppercase tracking-wider text-primary">
                    {ticket.ticketReference}
                  </p>
                  <h2 className="mt-1 text-xl font-semibold">{ticket.subject}</h2>
                  <p className="mt-1 text-xs text-white/40">
                    {ticket.customerName} · {CATEGORY_LABELS[ticket.category] || ticket.category}
                    {ticket.source === "CHATBOT" && (
                      <span className="ml-2 rounded-full border border-violet-400/30 px-2 py-0.5 text-[10px] text-violet-300">
                        AI handoff
                      </span>
                    )}
                  </p>
                </div>
                <span className={`rounded-full border px-3 py-1 text-[10px] uppercase ${STATUS_STYLES[ticket.status] || ""}`}>
                  {STATUS_LABELS[ticket.status] || ticket.status}
                </span>
              </div>

              <p className="mt-4 whitespace-pre-wrap text-sm leading-6 text-white/60">{ticket.description}</p>

              <div className="mt-4 grid gap-3 sm:grid-cols-2">
                <label className="text-xs text-white/50">
                  Status
                  <select
                    aria-label="Update status"
                    value={ticket.status}
                    onChange={(event) => statusMutation.mutate(event.target.value)}
                    className="mt-1 w-full rounded-lg border border-white/10 bg-[#0d1017] px-2 py-2 text-sm"
                  >
                    {SUPPORT_STATUSES.map((status) => (
                      <option key={status} value={status}>{STATUS_LABELS[status]}</option>
                    ))}
                  </select>
                </label>
                <label className="text-xs text-white/50">
                  Priority
                  <select
                    aria-label="Update priority"
                    value={ticket.priority}
                    onChange={(event) => priorityMutation.mutate(event.target.value)}
                    className="mt-1 w-full rounded-lg border border-white/10 bg-[#0d1017] px-2 py-2 text-sm"
                  >
                    {SUPPORT_PRIORITIES.map((priority) => (
                      <option key={priority} value={priority}>{PRIORITY_LABELS[priority]}</option>
                    ))}
                  </select>
                </label>
              </div>

              <form
                className="mt-4 flex flex-wrap items-end gap-3 border-t border-white/[.07] pt-4"
                onSubmit={(event) => {
                  event.preventDefault();
                  const form = event.currentTarget;
                  const value = form.elements.namedItem("agentId").value.trim();
                  if (value) assignMutation.mutate(Number(value));
                  form.reset();
                }}
              >
                <label className="text-xs text-white/50" htmlFor="assign-agent">
                  Assign to staff user ID
                  <input
                    id="assign-agent"
                    name="agentId"
                    type="number"
                    min="1"
                    required
                    placeholder="e.g. 12"
                    className="mt-1 block w-40 rounded-lg border border-white/10 bg-white/[.04] px-2 py-2 text-sm"
                  />
                </label>
                <button
                  type="submit"
                  disabled={assignMutation.isPending}
                  className="rounded-full border border-white/15 px-5 py-2 text-sm text-white/70 disabled:opacity-50"
                >
                  Assign
                </button>
                {ticket.assignedToUserId && (
                  <p className="w-full text-[11px] text-white/40">
                    Currently assigned to user #{ticket.assignedToUserId}
                  </p>
                )}
              </form>

              <div className="mt-5 border-t border-white/[.07] pt-4">
                <h3 className="mb-3 text-sm font-semibold">Conversation</h3>
                <div className="max-h-64 space-y-3 overflow-y-auto">
                  {messages.map((message) => (
                    <div
                      key={message.messageId}
                      className={`rounded-xl border p-3 text-sm ${message.internalNote ? "border-amber-300/25 bg-amber-300/[.05]" : "border-white/[.07] bg-white/[.02]"}`}
                    >
                      <p className="mb-1 text-[10px] uppercase tracking-wide text-white/40">
                        {message.internalNote ? "Internal note · staff only" : message.authorRole}
                        {" · "}{message.createdAt}
                      </p>
                      <p className="whitespace-pre-wrap leading-6 text-white/70">{message.body}</p>
                    </div>
                  ))}
                </div>
              </div>

              <form
                className="mt-4 space-y-3"
                onSubmit={(event) => {
                  event.preventDefault();
                  if (reply.trim()) replyMutation.mutate(reply.trim());
                }}
              >
                <textarea
                  aria-label="Reply to customer"
                  value={reply}
                  onChange={(event) => setReply(event.target.value)}
                  rows={3}
                  placeholder="Reply to the customer…"
                  className="w-full resize-none rounded-xl border border-white/10 bg-white/[.04] px-3 py-2 text-sm outline-none focus:border-primary/50"
                />
                <button
                  type="submit"
                  disabled={replyMutation.isPending || !reply.trim()}
                  className="rounded-full bg-primary px-5 py-2 text-sm font-semibold text-ink disabled:opacity-50"
                >
                  Send reply
                </button>
              </form>

              <form
                className="mt-4 space-y-3 border-t border-white/[.07] pt-4"
                onSubmit={(event) => {
                  event.preventDefault();
                  if (note.trim()) noteMutation.mutate(note.trim());
                }}
              >
                <label className="block text-xs text-amber-200/70" htmlFor="admin-support-note">
                  Internal note (not visible to customers)
                </label>
                <textarea
                  id="admin-support-note"
                  value={note}
                  onChange={(event) => setNote(event.target.value)}
                  rows={2}
                  placeholder="Add an internal note…"
                  className="w-full resize-none rounded-xl border border-amber-300/20 bg-amber-300/[.03] px-3 py-2 text-sm outline-none focus:border-amber-300/50"
                />
                <button
                  type="submit"
                  disabled={noteMutation.isPending || !note.trim()}
                  className="rounded-full border border-amber-300/30 px-5 py-2 text-sm font-medium text-amber-200 disabled:opacity-50"
                >
                  Save note
                </button>
              </form>
            </>
          )}
        </div>
      </div>
    </div>
  );
}
