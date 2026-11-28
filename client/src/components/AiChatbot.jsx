import React, { useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { useMutation } from "@tanstack/react-query";
import {
  Bot,
  ChevronDown,
  Clock3,
  Loader2,
  MessageCircle,
  Send,
  Sparkles,
  Trash2,
  X,
} from "lucide-react";

import { useAuth } from "../context/AuthContext";
import {
  clearAiConversation,
  createChatbotHandoffTicket,
  postAiChat,
} from "../lib/supportApi";
import { GREETING, SUGGESTED_QUESTIONS } from "../lib/supportConstants";

const HANDOFF_TRIGGERS = [
  "talk to customer support",
  "speak to an agent",
  "human agent",
  "create a support ticket",
];

function formatTime(value) {
  if (!value) return "";
  try {
    return new Date(value).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
  } catch {
    return "";
  }
}

export default function AiChatbot() {
  const { isAuthenticated } = useAuth();
  const [open, setOpen] = useState(false);
  const [messages, setMessages] = useState([]);
  const [conversationId, setConversationId] = useState(null);
  const [input, setInput] = useState("");
  const [handoff, setHandoff] = useState(false);
  const [handoffForm, setHandoffForm] = useState({
    category: "OTHER",
    description: "",
  });
  const scrollRef = useRef(null);
  const launcherRef = useRef(null);

  useEffect(() => {
    if (typeof scrollRef.current?.scrollTo === "function") {
      scrollRef.current.scrollTo({
        top: scrollRef.current.scrollHeight,
        behavior: "smooth",
      });
    }
  }, [messages, open]);

  useEffect(() => {
    function onKeyDown(event) {
      if (event.key === "Escape" && open) {
        setOpen(false);
        launcherRef.current?.focus();
      }
    }
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [open]);

  const chatMutation = useMutation({
    mutationFn: (payload) => postAiChat(payload),
    onSuccess: (data) => {
      setConversationId(data.conversationId);
      setMessages((previous) => [
        ...previous,
        { role: "ASSISTANT", content: data.reply, createdAt: data.createdAt },
      ]);
    },
    onError: (error) => {
      setMessages((previous) => [
        ...previous,
        {
          role: "ERROR",
          content:
            error.message ||
            "The assistant is unavailable right now. Please try again or talk to customer support.",
          createdAt: new Date().toISOString(),
        },
      ]);
    },
  });

  const handoffMutation = useMutation({
    mutationFn: (description) =>
      createChatbotHandoffTicket({
        conversationId,
        subject: "Support request from AI assistant",
        description,
        category: handoffForm.category,
        priority: "MEDIUM",
      }),
    onSuccess: (ticket) => {
      setMessages((previous) => [
        ...previous,
        {
          role: "ASSISTANT",
          content: `I have created support ticket ${ticket.ticketReference} for you. You can track it in the Support Centre.`,
          createdAt: new Date().toISOString(),
        },
      ]);
      setHandoff(false);
      setHandoffForm({ category: "OTHER", description: "" });
    },
    onError: (error) => {
      setMessages((previous) => [
        ...previous,
        {
          role: "ERROR",
          content: error.message || "Could not create the ticket. Please use the Support Centre.",
          createdAt: new Date().toISOString(),
        },
      ]);
    },
  });

  function sendMessage(text, conversation = conversationId) {
    const cleaned = (text || "").trim();
    if (!cleaned || chatMutation.isPending) return;

    if (!isAuthenticated) {
      setMessages((previous) => [
        ...previous,
        { role: "USER", content: cleaned, createdAt: new Date().toISOString() },
        {
          role: "ASSISTANT",
          content: "Please sign in to use the AI assistant.",
          createdAt: new Date().toISOString(),
        },
      ]);
      return;
    }

    setMessages((previous) => [
      ...previous,
      { role: "USER", content: cleaned, createdAt: new Date().toISOString() },
    ]);
    setInput("");

    if (HANDOFF_TRIGGERS.some((trigger) => cleaned.toLowerCase().includes(trigger))) {
      setHandoff(true);
      return;
    }

    chatMutation.mutate({ message: cleaned, conversationId: conversation });
  }

  async function clearConversation() {
    if (conversationId) {
      try {
        await clearAiConversation(conversationId);
      } catch {
        // Local clear must still work if the stored conversation is gone.
      }
    }
    setConversationId(null);
    setMessages([]);
    setHandoff(false);
  }

  const launcherLabel = open ? "Close AI assistant" : "Open AI assistant";

  return (
    <div data-testid="ai-chatbot" className="cine-chat-dock">
      {open && (
        <section
          role="dialog"
          aria-label="SRH CinePass AI assistant"
          className="animate-cine-scale flex h-[min(34rem,calc(100vh-7rem))] w-[min(24rem,calc(100vw-2rem))] flex-col overflow-hidden rounded-xl border border-[var(--border)] bg-[var(--elevated)] shadow-2xl shadow-[color-mix(in_srgb,var(--brand)_12%,transparent)] backdrop-blur-xl"
        >
          <header className="flex items-center justify-between border-b border-[var(--border)] bg-gradient-to-r from-[var(--brand-subtle)] to-transparent px-4 py-3">
            <div className="flex items-center gap-3">
              <span className="grid h-9 w-9 place-items-center rounded-full bg-[var(--brand-subtle)] text-[var(--brand)]">
                <Bot size={18} />
              </span>
              <div>
                <p className="text-sm font-semibold">CinePass Assistant</p>
                <p className="flex items-center gap-1 text-[10px] text-[var(--text-muted)]">
                  <Sparkles size={10} className="text-[var(--brand)]" /> AI powered · here to help
                </p>
              </div>
            </div>
            <div className="flex items-center gap-1">
              <button
                type="button"
                aria-label="Clear conversation"
                onClick={clearConversation}
                className="grid h-8 w-8 place-items-center rounded-full text-[var(--text-muted)] transition hover:bg-[var(--hover)] hover:text-[var(--text-primary)]"
              >
                <Trash2 size={15} />
              </button>
              <button
                type="button"
                aria-label="Close assistant"
                onClick={() => setOpen(false)}
                className="grid h-8 w-8 place-items-center rounded-full text-[var(--text-muted)] transition hover:bg-[var(--hover)] hover:text-[var(--text-primary)]"
              >
                <X size={17} />
              </button>
            </div>
          </header>

          <div ref={scrollRef} className="flex-1 space-y-3 overflow-y-auto px-4 py-4">
            <div className="max-w-[88%] rounded-2xl rounded-tl-sm bg-[var(--surface-soft)] px-4 py-3 text-sm leading-6 text-[var(--text-secondary)]">
              {GREETING}
            </div>

            {messages.length === 0 && (
              <div className="pt-1">
                <p className="mb-2 text-[10px] font-semibold uppercase tracking-[.16em] text-[var(--text-muted)]">
                  Suggested questions
                </p>
                <div className="flex flex-wrap gap-2">
                  {SUGGESTED_QUESTIONS.map((question) => (
                    <button
                      key={question}
                      type="button"
                      onClick={() => sendMessage(question)}
                      className="rounded-full border border-[var(--border)] bg-[var(--surface-soft)] px-3 py-1.5 text-left text-[11px] text-[var(--text-secondary)] transition hover:border-[var(--brand)] hover:text-[var(--brand)]"
                    >
                      {question}
                    </button>
                  ))}
                </div>
              </div>
            )}

            {messages.map((message, index) => {
              const isUser = message.role === "USER";
              const isError = message.role === "ERROR";
              return (
                <div key={`${message.createdAt}-${index}`} className={`flex ${isUser ? "justify-end" : "justify-start"}`}>
                  <div
                    className={`max-w-[88%] rounded-2xl px-4 py-3 text-sm leading-6 ${
                      isUser
                        ? "rounded-tr-sm bg-[var(--brand-subtle)] text-cyan-50"
                        : isError
                          ? "rounded-tl-sm border border-rose-400/25 bg-rose-400/[.07] text-rose-100"
                          : "rounded-tl-sm bg-[var(--surface-soft)] text-[var(--text-secondary)]"
                    }`}
                  >
                    {message.content}
                    <span className="mt-1 flex items-center justify-end gap-1 text-[9px] text-[var(--text-muted)]">
                      <Clock3 size={9} /> {formatTime(message.createdAt)}
                    </span>
                  </div>
                </div>
              );
            })}

            {chatMutation.isPending && (
              <div className="flex items-center gap-2 text-xs text-[var(--text-muted)]" aria-live="polite">
                <Loader2 size={14} className="animate-spin text-[var(--brand)]" /> CinePass is typing…
              </div>
            )}

            {handoff && (
              <form
                className="space-y-2 rounded-2xl border border-[var(--border)] bg-[var(--brand-subtle)] p-3"
                onSubmit={(event) => {
                  event.preventDefault();
                  const description = handoffForm.description.trim();
                  if (description) handoffMutation.mutate(description);
                }}
              >
                <p className="text-xs font-semibold text-[var(--brand)]">Talk to Customer Support</p>
                <label className="block text-[10px] text-[var(--text-muted)]" htmlFor="chatbot-handoff-category">
                  Category
                </label>
                <select
                  id="chatbot-handoff-category"
                  value={handoffForm.category}
                  onChange={(event) =>
                    setHandoffForm((previous) => ({ ...previous, category: event.target.value }))
                  }
                  className="w-full rounded-lg border border-[var(--border)] bg-[var(--input)] px-2 py-1.5 text-xs"
                >
                  <option value="BOOKING">Booking Issue</option>
                  <option value="PAYMENT">Payment Issue</option>
                  <option value="REFUND">Refund Request</option>
                  <option value="QR">QR Ticket Issue</option>
                  <option value="REWARDS">Rewards and Points</option>
                  <option value="ACCOUNT">Account Issue</option>
                  <option value="TECHNICAL">Technical Issue</option>
                  <option value="OTHER">Other</option>
                </select>
                <label className="block text-[10px] text-[var(--text-muted)]" htmlFor="chatbot-handoff-description">
                  Briefly describe your issue
                </label>
                <textarea
                  id="chatbot-handoff-description"
                  aria-label="Briefly describe your issue"
                  value={handoffForm.description}
                  onChange={(event) =>
                    setHandoffForm((previous) => ({ ...previous, description: event.target.value }))
                  }
                  rows={3}
                  maxLength={4000}
                  required
                  className="w-full resize-none rounded-lg border border-[var(--border)] bg-[var(--surface-soft)] px-2 py-1.5 text-xs"
                />
                <div className="flex gap-2">
                  <button
                    type="submit"
                    disabled={handoffMutation.isPending || !handoffForm.description.trim()}
                    className="rounded-full bg-[var(--brand)] px-4 py-1.5 text-[11px] font-semibold text-[#031015] disabled:opacity-50"
                  >
                    {handoffMutation.isPending ? "Creating…" : "Create ticket"}
                  </button>
                  <button
                    type="button"
                    onClick={() => setHandoff(false)}
                    className="rounded-full border border-[var(--border-strong)] px-3 py-1.5 text-[11px] text-[var(--text-secondary)]"
                  >
                    Cancel
                  </button>
                </div>
              </form>
            )}

            <div className="flex flex-wrap gap-2 pt-1">
              <button
                type="button"
                onClick={() => {
                  setHandoff(true);
                  setMessages((previous) => [
                    ...previous,
                    {
                      role: "ASSISTANT",
                      content: "Sure — tell me a little about the issue and I will open a support ticket for you.",
                      createdAt: new Date().toISOString(),
                    },
                  ]);
                }}
                className="rounded-full border border-[var(--border)] px-3 py-1.5 text-[11px] text-[var(--brand)] transition hover:bg-[var(--brand-subtle)]"
              >
                Talk to Customer Support
              </button>
              <Link
                to="/support/tickets"
                onClick={() => setOpen(false)}
                className="rounded-full border border-[var(--border)] px-3 py-1.5 text-[11px] text-[var(--text-secondary)] hover:text-[var(--text-primary)]"
              >
                Track my tickets
              </Link>
            </div>
          </div>

          <form
            className="flex items-center gap-2 border-t border-[var(--border)] bg-[var(--surface-soft)] p-3"
            onSubmit={(event) => {
              event.preventDefault();
              sendMessage(input);
            }}
          >
            <input
              aria-label="Message"
              value={input}
              onChange={(event) => setInput(event.target.value)}
              maxLength={2000}
              placeholder={isAuthenticated ? "Ask me anything…" : "Sign in to chat…"}
              className="min-w-0 flex-1 rounded-full border border-[var(--border)] bg-[var(--surface-soft)] px-3.5 py-2 text-sm outline-none focus:border-[var(--brand)]"
            />
            <button
              type="submit"
              aria-label="Send message"
              disabled={chatMutation.isPending || !input.trim()}
              className="grid h-9 w-9 shrink-0 place-items-center rounded-full bg-[var(--brand)] text-[#031015] transition hover:bg-[var(--brand-hover)] disabled:opacity-50"
            >
              <Send size={15} />
            </button>
          </form>
        </section>
      )}

      <button
        ref={launcherRef}
        type="button"
        aria-label={launcherLabel}
        aria-expanded={open}
        onClick={() => setOpen((previous) => !previous)}
        className="group flex h-12 items-center gap-2 rounded-xl border border-[var(--brand)] bg-[var(--brand)] px-3.5 text-[#031015] shadow-lg shadow-[color-mix(in_srgb,var(--brand)_22%,transparent)] transition hover:-translate-y-0.5 hover:bg-[var(--brand-hover)] sm:h-12 sm:px-4"
      >
        {open ? <ChevronDown size={20} /> : <MessageCircle size={20} />}
        <span className="hidden text-sm font-semibold sm:inline">
          {open ? "Close" : "Ask CinePass"}
        </span>
      </button>
    </div>
  );
}
