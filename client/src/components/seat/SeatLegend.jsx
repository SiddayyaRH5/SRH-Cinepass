import { Accessibility, Armchair, Check, Sparkles, X } from "lucide-react";

function LegendSeat({ state, recommended }) {
  return (
    <span
      className={`premium-legend__chair premium-chair premium-chair--${state}${
        recommended ? " premium-chair--recommended" : ""
      }`}
      aria-hidden="true"
    >
      <span className="premium-chair__back" />
      <span className="premium-chair__base" />
    </span>
  );
}

export default function SeatLegend({ accessibleSupported = false }) {
  return (
    <div className="premium-legend" aria-label="Seat map legend">
      <span className="premium-legend__item">
        <LegendSeat state="available" />
        <Armchair size={13} aria-hidden="true" />
        Available
      </span>
      <span className="premium-legend__item">
        <LegendSeat state="selected" />
        <Check size={13} aria-hidden="true" />
        Selected
      </span>
      <span className="premium-legend__item">
        <LegendSeat state="booked" />
        <X size={13} aria-hidden="true" />
        Booked
      </span>
      <span className="premium-legend__item">
        <LegendSeat state="available" recommended />
        <Sparkles size={13} aria-hidden="true" />
        AI recommended
      </span>
      {accessibleSupported && (
        <span className="premium-legend__item">
          <Accessibility size={14} aria-hidden="true" />
          Wheelchair accessible
        </span>
      )}
    </div>
  );
}
