import { Check, Sparkles } from "lucide-react";

import { seatTooltip } from "../../lib/seatPresentation";

export default function Seat({
  seat,
  label,
  state,
  recommended = false,
  disabled = false,
  price,
  category,
  delay = 0,
  onSelect,
}) {
  const title = [
    seatTooltip(seat, { price, category, state }),
    recommended ? "AI recommended" : "",
  ]
    .filter(Boolean)
    .join(" · ");

  return (
    <button
      type="button"
      disabled={disabled}
      onClick={onSelect}
      aria-pressed={state === "selected"}
      aria-label={`Seat ${label}, ${state}${recommended ? ", AI recommended" : ""}`}
      title={title}
      style={{ "--seat-delay": `${delay}ms` }}
      className={`premium-chair premium-chair--${state}${
        recommended ? " premium-chair--recommended" : ""
      }`}
    >
      <span className="premium-chair__back" aria-hidden="true" />
      <span className="premium-chair__base" aria-hidden="true" />
      <span className="premium-chair__label">{label}</span>
      {state === "selected" && (
        <Check className="premium-chair__state" size={11} aria-hidden="true" />
      )}
      {recommended && state !== "selected" && (
        <Sparkles
          className="premium-chair__state"
          size={10}
          aria-hidden="true"
        />
      )}
    </button>
  );
}
