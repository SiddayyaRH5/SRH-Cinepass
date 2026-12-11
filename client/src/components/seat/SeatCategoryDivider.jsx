import { money } from "../../lib/formatters";

export default function SeatCategoryDivider({ label, price, count, tone }) {
  return (
    <div
      className={`premium-tier-divider premium-tier-divider--${tone || "regular"}`}
      role="presentation"
    >
      <span className="premium-tier-divider__rule" aria-hidden="true" />
      <span className="premium-tier-divider__label">
        <strong>{label}</strong>
        <small>{count} seats</small>
      </span>
      <span className="premium-tier-divider__price">
        {money(price)}
        <small>/ seat</small>
      </span>
      <span className="premium-tier-divider__rule" aria-hidden="true" />
    </div>
  );
}
