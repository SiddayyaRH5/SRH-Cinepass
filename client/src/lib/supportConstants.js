export const SUPPORT_CATEGORIES = [
  "BOOKING",
  "PAYMENT",
  "REFUND",
  "QR",
  "REWARDS",
  "ACCOUNT",
  "TECHNICAL",
  "OTHER",
];

export const CATEGORY_LABELS = {
  BOOKING: "Booking Issue",
  PAYMENT: "Payment Issue",
  REFUND: "Refund Request",
  QR: "QR Ticket Issue",
  REWARDS: "Rewards and Points",
  ACCOUNT: "Account Issue",
  TECHNICAL: "Technical Issue",
  OTHER: "Other",
};

export const SUPPORT_PRIORITIES = ["LOW", "MEDIUM", "HIGH", "URGENT"];

export const PRIORITY_LABELS = {
  LOW: "Low",
  MEDIUM: "Medium",
  HIGH: "High",
  URGENT: "Urgent",
};

export const SUPPORT_STATUSES = [
  "OPEN",
  "IN_PROGRESS",
  "WAITING_FOR_CUSTOMER",
  "RESOLVED",
  "CLOSED",
];

export const STATUS_LABELS = {
  OPEN: "Open",
  IN_PROGRESS: "In Progress",
  WAITING_FOR_CUSTOMER: "Waiting for Customer",
  RESOLVED: "Resolved",
  CLOSED: "Closed",
};

export const STATUS_STYLES = {
  OPEN: "bg-sky-400/10 text-sky-300 border-sky-400/30",
  IN_PROGRESS: "bg-violet-400/10 text-violet-300 border-violet-400/30",
  WAITING_FOR_CUSTOMER: "bg-amber-400/10 text-amber-300 border-amber-400/30",
  RESOLVED: "bg-emerald-400/10 text-emerald-300 border-emerald-400/30",
  CLOSED: "bg-white/[.06] text-white/50 border-white/15",
};

export const SUGGESTED_QUESTIONS = [
  "How do I book movie tickets?",
  "Where can I find my ticket?",
  "How do I verify my QR ticket?",
  "How can I check my booking status?",
  "How do refunds work?",
  "How do I earn reward points?",
  "How do I redeem a coupon?",
  "How can I contact customer support?",
];

export const GREETING =
  "Hi! Welcome to SRH CinePass. I'm your AI assistant. How can I help you today?";
