import { apiFetch } from "./api";

// CANCELLATION / REFUNDS
export const getCancellationPreview = (bookingId, ticketIds = []) => {
  const query = ticketIds.length
    ? `?${ticketIds.map((id) => `ticketIds=${id}`).join("&")}`
    : "";
  return apiFetch(`/api/bookings/${bookingId}/cancellation-preview${query}`);
};

export const cancelBookingTickets = (bookingId, payload, idempotencyKey) =>
  apiFetch(`/api/bookings/${bookingId}/cancel`, {
    method: "POST",
    headers: { "Idempotency-Key": idempotencyKey },
    body: JSON.stringify(payload),
  });

export const getBookingRefund = (bookingId) =>
  apiFetch(`/api/bookings/${bookingId}/refund`);

// ADMIN REFUNDS
export const getAdminRefunds = (status = "") =>
  apiFetch(`/api/admin/refunds${status ? `?status=${encodeURIComponent(status)}` : ""}`);

export const reconcileAdminRefund = (id) =>
  apiFetch(`/api/admin/refunds/${id}/reconcile`, { method: "POST" });

// CUSTOMER SUPPORT
export const createSupportTicket = (payload) =>
  apiFetch("/api/support/tickets", {
    method: "POST",
    body: JSON.stringify(payload),
  });

export const createChatbotHandoffTicket = (payload) =>
  apiFetch("/api/support/tickets/handoff", {
    method: "POST",
    body: JSON.stringify(payload),
  });

export const getSupportTickets = () => apiFetch("/api/support/tickets");

export const getSupportTicket = (ticketId) =>
  apiFetch(`/api/support/tickets/${ticketId}`);

export const getSupportMessages = (ticketId) =>
  apiFetch(`/api/support/tickets/${ticketId}/messages`);

export const postSupportMessage = (ticketId, body) =>
  apiFetch(`/api/support/tickets/${ticketId}/messages`, {
    method: "POST",
    body: JSON.stringify({ body }),
  });

export const reopenSupportTicket = (ticketId) =>
  apiFetch(`/api/support/tickets/${ticketId}/reopen`, {
    method: "POST",
  });

export const getSupportNotifications = () =>
  apiFetch("/api/support/notifications");

export const getSupportUnreadCount = () =>
  apiFetch("/api/support/notifications/unread-count");

export const markSupportNotificationsRead = () =>
  apiFetch("/api/support/notifications/read-all", { method: "POST" });

// AI ASSISTANT
export const postAiChat = (payload) =>
  apiFetch("/api/ai/chat", {
    method: "POST",
    body: JSON.stringify(payload),
  });

export const getAiConversations = () => apiFetch("/api/ai/conversations");
export const getAiConversation = (id) =>
  apiFetch(`/api/ai/conversations/${id}`);
export const clearAiConversation = (id) =>
  apiFetch(`/api/ai/conversations/${id}/clear`, { method: "POST" });
export const deleteAiConversation = (id) =>
  apiFetch(`/api/ai/conversations/${id}`, { method: "DELETE" });

// ADMIN SUPPORT
export const getAdminSupportTickets = (params = {}, options = {}) => {
  const query = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== "") {
      query.set(key, String(value));
    }
  });
  const suffix = query.toString() ? `?${query.toString()}` : "";
  return apiFetch(`/api/admin/support/tickets${suffix}`, {
    signal: options.signal,
  });
};

export const getAdminSupportTicket = (ticketId) =>
  apiFetch(`/api/admin/support/tickets/${ticketId}`);

export const getAdminSupportMessages = (ticketId) =>
  apiFetch(`/api/admin/support/tickets/${ticketId}/messages`);

export const updateAdminTicketStatus = (ticketId, status) =>
  apiFetch(`/api/admin/support/tickets/${ticketId}/status`, {
    method: "PATCH",
    body: JSON.stringify({ status }),
  });

export const updateAdminTicketPriority = (ticketId, priority) =>
  apiFetch(`/api/admin/support/tickets/${ticketId}/priority`, {
    method: "PATCH",
    body: JSON.stringify({ priority }),
  });

export const assignAdminTicket = (ticketId, userId) =>
  apiFetch(`/api/admin/support/tickets/${ticketId}/assign`, {
    method: "POST",
    body: JSON.stringify({ userId }),
  });

export const postAdminSupportReply = (ticketId, body) =>
  apiFetch(`/api/admin/support/tickets/${ticketId}/messages`, {
    method: "POST",
    body: JSON.stringify({ body }),
  });

export const postAdminSupportNote = (ticketId, body) =>
  apiFetch(`/api/admin/support/tickets/${ticketId}/notes`, {
    method: "POST",
    body: JSON.stringify({ body }),
  });

