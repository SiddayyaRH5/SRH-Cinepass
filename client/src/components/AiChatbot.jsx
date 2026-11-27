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
    <div data-testid="ai-chatbot" className="fixed bottom-5 right-4 z-[70] flex flex-col items-end gap-3 sm:bottom-7 sm:right-7">
      {open && (
        <section
          role="dialog"
          aria-label="SRH CinePass AI assistant"
          className="animate-cine-scale flex h-[min(34rem,calc(100vh-7rem))] w-[min(24rem,calc(100vw-2rem))] flex-col overflow-hidden rounded-3xl border border-primary/25 bg-[#080b10]/95 shadow-2xl shadow-primary/10 backdrop-blur-xl"
        >
          <header className="flex items-center justify-between border-b border-white/10 bg-gradient-to-r from-primary/15 to-transparent px-4 py-3">
            <div className="flex items-center gap-3">
              <span className="grid h-9 w-9 place-items-center rounded-full bg-primary/15 text-primary">
                <Bot size={18} />
              </span>
              <div>
                <p className="text-sm font-semibold">CinePass Assistant</p>
                <p className="flex items-center gap-1 text-[10px] text-white/45">
                  <Sparkles size={10} className="text-primary" /> AI powered · here to help
                </p>
              </div>
            </div>
            <div className="flex items-center gap-1">
              <button
                type="button"
                aria-label="Clear conversation"
                onClick={clearConversation}
                className="grid h-8 w-8 place-items-center rounded-full text-white/50 transition hover:bg-white/[.06] hover:text-white"
              >
                <Trash2 size={15} />
              </button>
              <button
                type="button"
                aria-label="Close assistant"
                onClick={() => setOpen(false)}
                className="grid h-8 w-8 place-items-center rounded-full text-white/50 transition hover:bg-white/[.06] hover:text-white"
              >
                <X size={17} />
              </button>
            </div>
          </header>

          <div ref={scrollRef} className="flex-1 space-y-3 overflow-y-auto px-4 py-4">
            <div className="max-w-[88%] rounded-2xl rounded-tl-sm bg-white/[.05] px-4 py-3 text-sm leading-6 text-white/80">
              {GREETING}
            </div>

            {messages.length === 0 && (
              <div className="pt-1">
                <p className="mb-2 text-[10px] font-semibold uppercase tracking-[.16em] text-white/35">
                  Suggested questions
                </p>
                <div className="flex flex-wrap gap-2">
                  {SUGGESTED_QUESTIONS.map((question) => (
                    <button
                      key={question}
                      type="button"
                      onClick={() => sendMessage(question)}
                      className="rounded-full border border-white/10 bg-white/[.02] px-3 py-1.5 text-left text-[11px] text-white/65 transition hover:border-primary/40 hover:text-primary"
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
                        ? "rounded-tr-sm bg-primary/15 text-cyan-50"
                        : isError
                          ? "rounded-tl-sm border border-rose-400/25 bg-rose-400/[.07] text-rose-100"
                          : "rounded-tl-sm bg-white/[.05] text-white/80"
                    }`}
                  >
                    {message.content}
                    <span className="mt-1 flex items-center justify-end gap-1 text-[9px] text-white/30">
                      <Clock3 size={9} /> {formatTime(message.createdAt)}
                    </span>
                  </div>
                </div>
              );
            })}

            {chatMutation.isPending && (
              <div className="flex items-center gap-2 text-xs text-white/45" aria-live="polite">
                <Loader2 size={14} className="animate-spin text-primary" /> CinePass is typing…
              </div>
            )}

            {handoff && (
              <form
                className="space-y-2 rounded-2xl border border-primary/25 bg-primary/[.05] p-3"
                onSubmit={(event) => {
                  event.preventDefault();
                  const description = handoffForm.description.trim();
                  if (description) handoffMutation.mutate(description);
                }}
              >
                <p className="text-xs font-semibold text-primary">Talk to Customer Support</p>
                <label className="block text-[10px] text-white/50" htmlFor="chatbot-handoff-category">
                  Category
                </label>
                <select
                  id="chatbot-handoff-category"
                  value={handoffForm.category}
                  onChange={(event) =>
                    setHandoffForm((previous) => ({ ...previous, category: event.target.value }))
                  }
                  className="w-full rounded-lg border border-white/10 bg-[#0d1017] px-2 py-1.5 text-xs"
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
                <label className="block text-[10px] text-white/50" htmlFor="chatbot-handoff-description">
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
                  className="w-full resize-none rounded-lg border border-white/10 bg-white/[.04] px-2 py-1.5 text-xs"
                />
                <div className="flex gap-2">
                  <button
                    type="submit"
                    disabled={handoffMutation.isPending || !handoffForm.description.trim()}
                    className="rounded-full bg-primary px-4 py-1.5 text-[11px] font-semibold text-ink disabled:opacity-50"
                  >
                    {handoffMutation.isPending ? "Creating…" : "Create ticket"}
                  </button>
                  <button
                    type="button"
                    onClick={() => setHandoff(false)}
                    className="rounded-full border border-white/15 px-3 py-1.5 text-[11px] text-white/60"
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
                className="rounded-full border border-primary/30 px-3 py-1.5 text-[11px] text-primary transition hover:bg-primary/10"
              >
                Talk to Customer Support
              </button>
              <Link
                to="/support/tickets"
                onClick={() => setOpen(false)}
                className="rounded-full border border-white/10 px-3 py-1.5 text-[11px] text-white/55 hover:text-white"
              >
                Track my tickets
              </Link>
            </div>
          </div>

          <form
            className="flex items-center gap-2 border-t border-white/10 bg-white/[.015] p-3"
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
              className="min-w-0 flex-1 rounded-full border border-white/10 bg-white/[.04] px-3.5 py-2 text-sm outline-none focus:border-primary/50"
            />
            <button
              type="submit"
              aria-label="Send message"
              disabled={chatMutation.isPending || !input.trim()}
              className="grid h-9 w-9 shrink-0 place-items-center rounded-full bg-primary text-ink transition hover:bg-primary-dull disabled:opacity-50"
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
        className="group flex h-14 items-center gap-2 rounded-full border border-primary/30 bg-primary px-4 text-ink shadow-lg shadow-primary/25 transition hover:scale-[1.03] hover:bg-primary-dull sm:h-14 sm:px-5"
      >
        {open ? <ChevronDown size={20} /> : <MessageCircle size={20} />}
        <span className="hidden text-sm font-semibold sm:inline">
          {open ? "Close" : "Ask CinePass"}
        </span>
      </button>
    </div>
  );
}
