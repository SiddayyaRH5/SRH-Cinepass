import {
  ArrowRight,
  CalendarDays,
  Clock3,
  Info,
  MapPin,
  Monitor,
  Ticket,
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
  disabled,
  isAuthenticated,
  screenLabel,
  audioFormat,
}) {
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

      <div className="premium-summary__seats">
        <span>Selected seats</span>
        <strong aria-live="polite">
          {selected.length
            ? selected.map(seatDisplayLabel).join(", ")
            : "Choose up to 5 seats"}
        </strong>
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

      {isAuthenticated && rewardSummary && (
        <section
          className="premium-rewards"
          aria-labelledby="rewards-summary-heading"
        >
          <div>
            <p id="rewards-summary-heading">Rewards &amp; coupon</p>
            <span>Available: {rewardSummary.availablePoints} pts</span>
          </div>
          <label>
            <span className="sr-only">Reward points to use</span>
            <input
              type="number"
              min="0"
              value={pointsInput}
              onChange={onPointsChange}
              placeholder="Points to use"
            />
          </label>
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
        className="premium-pay-button"
      >
        {booking ? (
          <>
            <span className="premium-spinner" aria-hidden="true" />
            Processing secure payment...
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
