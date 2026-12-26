import { Check, Sparkles } from "lucide-react";

import { seatTooltip } from "../../lib/seatPresentation";

export default function Seat({
  seat,
  label,
  state,
  recommended = false,
  heatmapZone = null,
  disabled = false,
  price,
  category,
  delay = 0,
  onSelect,
}) {
  const title = [
    seatTooltip(seat, { price, category, state }),
    recommended ? "AI recommended" : "",
    heatmapZone && state === "available"
      ? heatmapZone === "hot"
        ? "High demand zone"
        : heatmapZone === "warm"
          ? "Popular zone"
          : "Open zone"
      : "",
  ]
    .filter(Boolean)
    .join(" · ");

  const heatClass =
    heatmapZone && state === "available" ? ` premium-chair--heat-${heatmapZone}` : "";

  return (
    <button
      type="button"
      disabled={disabled}
      onClick={onSelect}
      aria-pressed={state === "selected"}
      aria-label={`Seat ${label}, ${state}${recommended ? ", AI recommended" : ""}`}
      data-heatmap={heatmapZone && state === "available" ? heatmapZone : undefined}
      title={title}
      style={{ "--seat-delay": `${delay}ms` }}
      className={`premium-chair premium-chair--${state}${
        recommended ? " premium-chair--recommended" : ""
      }${heatClass}`}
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
