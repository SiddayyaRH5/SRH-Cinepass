import {
  ArrowRight,
  CalendarDays,
  Check,
  Clock3,
  Info,
  MapPin,
  Monitor,
  Popcorn,
  Ticket,
  X,
} from "lucide-react";

import { formatDate, formatTime, money } from "../../lib/formatters";
import {
  resolveSeatCategory,
  seatDisplayLabel,
} from "../../lib/seatPresentation";

function detectFee(preview) {
  const candidates = [
    ["Convenience fee", preview?.convenienceFee],
    ["Booking fee", preview?.bookingFee],
    ["Platform fee", preview?.platformFee],
  ];

  return (
    candidates.find(([, value]) => {
      if (value === null || value === undefined || value === "") return false;
      const numeric = Number(value);
      return Number.isFinite(numeric) && numeric >= 0;
    }) || null
  );
}

export default function BookingSummary({
  show,
  selected,
  price,
  total,
  preview,
  rewardSummary,
  pointsInput,
  couponInput,
  onPointsChange,
  onCouponChange,
  onProceed,
  booking,
  confirmPhase = "idle",
  disabled,
  isAuthenticated,
  screenLabel,
  audioFormat,
  foodItems = [],
  foodCount = 0,
  foodTotal = 0,
  onOpenFoodDrawer,
  onRemoveSeat,
  onClearSeats,
  onUseMaxPoints,
}) {
  const isConfirmed = confirmPhase === "confirmed";
  const isLocking = confirmPhase === "locking";
  const theatre = show?.theatre || {};
  const city = theatre?.location?.city || theatre?.location?.name || "";
  const payable = preview?.valid ? preview.payableAmount : total;
  const feeRow = detectFee(preview);

  const categoryBreakdown = (() => {
    const categories = new Map();
    selected.forEach((seat) => {
      const category = resolveSeatCategory(seat) || "Regular";
      categories.set(category, (categories.get(category) || 0) + 1);
    });
    return [...categories.entries()];
  })();

  return (
    <aside className="premium-summary" aria-label="Booking summary">
      <div className="premium-summary__heading">
        <span className="premium-summary__icon" aria-hidden="true">
          <Ticket size={19} />
        </span>
        <div>
          <p className="premium-eyebrow">Your booking</p>
          <h2>Booking summary</h2>
        </div>
        <em>{selected.length}/5</em>
      </div>

      <div className="premium-summary__show">
        <h3>{show?.movie?.title || "Movie"}</h3>
        <p>
          <MapPin size={13} aria-hidden="true" />
          {theatre.name || "Theatre"}
          {city && <span>{city}</span>}
        </p>
        <p>
          <CalendarDays size={13} aria-hidden="true" />
          {formatDate(show?.showDate)}
          <span className="premium-summary__sep">·</span>
          <Clock3 size={13} aria-hidden="true" />
          {formatTime(show?.showTime)}
        </p>
        {(screenLabel || audioFormat) && (
          <p>
            <Monitor size={13} aria-hidden="true" />
            {[screenLabel, audioFormat].filter(Boolean).join(" · ")}
          </p>
        )}
      </div>

      <div className={`premium-summary__seats${isConfirmed ? " is-confirmed" : ""}`}>
        <div className="flex items-center justify-between gap-2">
          <span>
            Selected seats
            {isConfirmed && (
              <span className="premium-summary__locked-chip" role="status">
                <Check size={11} strokeWidth={3} aria-hidden="true" />
                Locked
              </span>
            )}
          </span>
          {selected.length > 0 && onClearSeats && !booking && (
            <button
              type="button"
              onClick={onClearSeats}
              className="text-[11px] font-semibold text-[var(--text-muted)] transition hover:text-rose-400"
            >
              Clear
            </button>
          )}
        </div>
        <strong aria-live="polite">
          {selected.length
            ? selected.map(seatDisplayLabel).join(", ")
            : "Choose up to 5 seats"}
        </strong>
        {selected.length > 0 && onRemoveSeat && !booking && (
          <div className="mt-2 flex flex-wrap gap-1.5" aria-label="Remove selected seats">
            {selected.map((seat) => {
              const label = seatDisplayLabel(seat);
              return (
                <button
                  key={seat.id}
                  type="button"
                  onClick={() => onRemoveSeat(seat.id)}
                  aria-label={`Remove seat ${label}`}
                  className="inline-flex items-center gap-1 rounded-md border border-[var(--border)] bg-[var(--surface-soft)] px-2 py-0.5 text-[11px] font-semibold text-[var(--text-primary)] transition hover:border-rose-400/60 hover:text-rose-300"
                >
                  {label}
                  <X size={11} aria-hidden="true" />
                </button>
              );
            })}
          </div>
        )}
        {categoryBreakdown.length > 0 && (
          <small>
            {categoryBreakdown
              .map(([category, count]) => `${category} · ${count}`)
              .join("  /  ")}
          </small>
        )}
      </div>

      <dl className="premium-totals">
        <div>
          <dt>Price per seat</dt>
          <dd>{money(price)}</dd>
        </div>
        <div>
          <dt>Subtotal</dt>
          <dd>{money(total)}</dd>
        </div>
        {feeRow && (
          <div>
            <dt>{feeRow[0]}</dt>
            <dd>{money(feeRow[1])}</dd>
          </div>
        )}
        {preview?.valid && preview.pointsDiscount > 0 && (
          <div className="is-discount">
            <dt>Rewards discount</dt>
            <dd>−{money(preview.pointsDiscount)}</dd>
          </div>
        )}
        {preview?.valid && preview.couponDiscount > 0 && (
          <div className="is-discount">
            <dt>Coupon discount</dt>
            <dd>−{money(preview.couponDiscount)}</dd>
          </div>
        )}
        <div className="premium-totals__payable">
          <dt>Total payable:</dt>
          <dd>{money(payable)}</dd>
        </div>
      </dl>

      {onOpenFoodDrawer && (
        <section className="premium-fb-summary" aria-label="Food and beverage pre-order">
          <div className="premium-fb-summary__row">
            <div className="premium-fb-summary__label">
              <Popcorn size={15} aria-hidden="true" />
              <div>
                <strong>Snacks &amp; Drinks</strong>
                <span>
                  {foodCount > 0
                    ? `${foodCount} ${foodCount === 1 ? "item" : "items"} · ${money(foodTotal)} at counter`
                    : "Pre-order for counter pickup"}
                </span>
              </div>
            </div>
            <button
              type="button"
              className="premium-fb-summary__btn"
              onClick={onOpenFoodDrawer}
            >
              {foodCount > 0 ? "Edit" : "Add snacks"}
            </button>
          </div>
          {foodItems.length > 0 && (
            <ul className="premium-fb-summary__items">
              {foodItems.map((item) => (
                <li key={item.id}>
                  <span>
                    {item.qty}× {item.name}
                  </span>
                  <span>{money(item.lineTotal)}</span>
                </li>
              ))}
            </ul>
          )}
        </section>
      )}

      {isAuthenticated && rewardSummary && (
        <section
          className="premium-rewards"
          aria-labelledby="rewards-summary-heading"
        >
          <div>
            <p id="rewards-summary-heading">Rewards &amp; coupon</p>
            <span>Available: {rewardSummary.availablePoints} pts</span>
          </div>
          <div className="flex items-center gap-2">
            <label className="min-w-0 flex-1">
              <span className="sr-only">Reward points to use</span>
              <input
                type="number"
                min="0"
                value={pointsInput}
                onChange={onPointsChange}
                placeholder="Points to use"
              />
            </label>
            {Number(rewardSummary.availablePoints) > 0 && onUseMaxPoints && (
              <button
                type="button"
                onClick={onUseMaxPoints}
                className="shrink-0 rounded-lg border border-[var(--border)] bg-[var(--surface-soft)] px-2.5 py-2 text-[11px] font-semibold text-[var(--brand-text)] transition hover:border-[var(--brand)] hover:bg-[var(--brand-subtle)]"
              >
                Use all
              </button>
            )}
          </div>
          <label>
            <span className="sr-only">Coupon code</span>
            <input
              type="text"
              value={couponInput}
              onChange={onCouponChange}
              placeholder="Coupon code"
            />
          </label>
          {preview && !preview.valid && (
            <p className="premium-rewards__error" role="status">
              {preview.message}
            </p>
          )}
          {preview?.valid &&
            (preview.pointsDiscount > 0 || preview.couponDiscount > 0) && (
              <p className="premium-rewards__applied" role="status">
                Savings applied by the server.
              </p>
            )}
          <small>Discounts are calculated by the server at checkout.</small>
        </section>
      )}

      <button
        type="button"
        disabled={disabled}
        onClick={onProceed}
        aria-busy={booking}
        data-confirm-phase={confirmPhase}
        className={`premium-pay-button${isConfirmed ? " is-confirmed" : ""}`}
      >
        {isConfirmed ? (
          <span className="premium-pay-success" role="status" aria-live="polite">
            <span className="premium-pay-success__badge" aria-hidden="true">
              <svg viewBox="0 0 24 24" className="premium-pay-success__check">
                <path d="M5 13l4.5 4.5L19 7" />
              </svg>
            </span>
            Seats confirmed! Opening payment...
          </span>
        ) : booking ? (
          <>
            <span className="premium-spinner" aria-hidden="true" />
            {isLocking ? "Confirming your seats..." : "Processing secure payment..."}
          </>
        ) : (
          <>
            Proceed to Payment
            <ArrowRight size={17} aria-hidden="true" />
          </>
        )}
      </button>

      <p className="premium-summary__notice">
        <Info size={14} aria-hidden="true" />
        Seats are reserved for 10 minutes during payment. Confirmation only
        happens after server-side payment verification.
      </p>
    </aside>
  );
}
