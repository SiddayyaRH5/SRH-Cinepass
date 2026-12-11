
import React from "react";
import { useNavigate, useParams } from "react-router-dom";
import {
  Armchair,
  ArrowLeft,
  Bot,
  Check,
  Clock3,
  Info,
  LockKeyhole,
  MapPin,
  Sparkles,
  Ticket,
  X,
} from "lucide-react";
import toast from "react-hot-toast";

import {
  apiFetch,
  getRewardSummary,
  previewReward,
  getSeats,
  getShow,
  getShowAvailability,
  getSeatRecommendations,
} from "../lib/api";
import { formatDate, formatTime, money } from "../lib/formatters";
import { seatLabel } from "../lib/seatLabels";
import Loading from "../components/Loading";
import { useAuth } from "../context/AuthContext";

const seatDisplayLabel = (seat) =>
  seatLabel(seat?.seatNumber) || seat?.seatNumber || `Seat ${seat?.id}`;

// The seat endpoint currently guarantees only the booked flag. Keep the UI
// honest about that contract rather than inferring premium, accessibility, or
// transient-lock states from fields the API does not expose.
const seatPresentation = (seat) => ({ unavailable: Boolean(seat?.booked) });

const seatCategory = () => "Standard";

function seatRows(seats) {
  const grouped = new Map();

  seats.forEach((seat, index) => {
    const label = seatDisplayLabel(seat);
    const [, row = "Seats"] = /^([A-Za-z]+)\d+$/.exec(label) || [];

    if (!grouped.has(row)) grouped.set(row, []);
    grouped.get(row).push({ seat, index, label });
  });

  return [...grouped.entries()].map(([row, items]) => ({ row, items }));
}

// Load Razorpay Checkout script only once.
const loadRazorpayScript = () => {
  return new Promise((resolve) => {
    if (window.Razorpay) {
      resolve(true);
      return;
    }

    const existingScript = document.querySelector(
      'script[src="https://checkout.razorpay.com/v1/checkout.js"]'
    );

    if (existingScript) {
      existingScript.addEventListener("load", () => resolve(true), {
        once: true,
      });

      existingScript.addEventListener("error", () => resolve(false), {
        once: true,
      });

      return;
    }

    const script = document.createElement("script");

    script.src = "https://checkout.razorpay.com/v1/checkout.js";
    script.async = true;

    script.onload = () => resolve(true);
    script.onerror = () => resolve(false);

    document.body.appendChild(script);
  });
};

export default function SeatLayout() {
  const { id } = useParams();
  const navigate = useNavigate();
  const { isAuthenticated } = useAuth();

  const [show, setShow] = React.useState(null);
  const [seats, setSeats] = React.useState([]);
  const [selected, setSelected] = React.useState([]);
  const [loading, setLoading] = React.useState(true);
  const [booking, setBooking] = React.useState(false);
  const [availability, setAvailability] = React.useState(null);

  const [rewardSummary, setRewardSummary] = React.useState(null);
  const [pointsInput, setPointsInput] = React.useState("");
  const [couponInput, setCouponInput] = React.useState("");
  const [preview, setPreview] = React.useState(null);
  const [recommendationOpen, setRecommendationOpen] = React.useState(false);
  const [recommendationLoading, setRecommendationLoading] = React.useState(false);
  const [recommendedSeatIds, setRecommendedSeatIds] = React.useState([]);
  const [recommendationMessage, setRecommendationMessage] = React.useState("");
  const [recommendationData, setRecommendationData] = React.useState(null);
  const [numSeatsPreference, setNumSeatsPreference] = React.useState(2);
  const [experienceType, setExperienceType] = React.useState("BEST_OVERVIEW");
  const [maxBudgetPreference, setMaxBudgetPreference] = React.useState("");
  const [accessibilityPreference, setAccessibilityPreference] = React.useState(false);

  const checkoutOpened = React.useRef(false);
  const activeBookingId = React.useRef(null);

  // Load the actual show and seats from the backend.
  const loadShowAndSeats = React.useCallback(async () => {
    const [showData, seatData, availabilityData] = await Promise.all([
      getShow(id),
      getSeats(id),
      // Availability is advisory here; the booking call re-validates anyway.
      getShowAvailability(id).catch(() => null),
    ]);

    if (!Array.isArray(seatData)) {
      throw new Error("Invalid seat data received from server");
    }

    setShow(showData);
    setSeats(seatData);
    setAvailability(availabilityData);
    setSelected([]);
  }, [id]);

  React.useEffect(() => {
    let active = true;

    async function load() {
      setLoading(true);

      try {
        const [showData, seatData, availabilityData] = await Promise.all([
          getShow(id),
          getSeats(id),
          getShowAvailability(id).catch(() => null),
        ]);

        if (!active) return;

        if (!Array.isArray(seatData)) {
          throw new Error("Invalid seat data received from server");
        }

        setShow(showData);
        setSeats(seatData);
        setAvailability(availabilityData);
      } catch (error) {
        if (active) {
          toast.error(error.message || "Unable to load show or seats");
        }
      } finally {
        if (active) setLoading(false);
      }
    }

    load();

    return () => {
      active = false;
    };
  }, [id]);

  // Seat selection.
  const choose = (seat) => {
    if (
      seatPresentation(seat).unavailable ||
      booking ||
      availability?.bookable === false
    ) {
      return;
    }

    setSelected((previous) => {
      const alreadySelected = previous.some(
        (item) => item.id === seat.id
      );

      if (alreadySelected) {
        return previous.filter((item) => item.id !== seat.id);
      }

      if (previous.length >= 5) {
        toast.error("Maximum 5 seats per booking");
        return previous;
      }

      return [...previous, seat];
    });
  };

  const price = Number(show?.ticketPrice || 0);
  const total = price * selected.length;
  const rows = React.useMemo(() => seatRows(seats), [seats]);
  const selectedCategoryBreakdown = React.useMemo(() => {
    const categories = new Map();
    selected.forEach((seat) => {
      const category = seatCategory(seat);
      categories.set(category, (categories.get(category) || 0) + 1);
    });
    return [...categories.entries()];
  }, [selected]);

  const fetchRecommendations = async () => {
    setRecommendationLoading(true);
    setRecommendationMessage("");

    try {
      const params = {
        numberOfSeats: numSeatsPreference,
        experienceType,
        maxBudget: maxBudgetPreference ? Number(maxBudgetPreference) : undefined,
        accessibilityNeeded: accessibilityPreference,
        allowAdjacent: true,
        allowSameRow: true,
        allowNearby: true,
      };

      const data = await getSeatRecommendations(id, params);

      if (data && data.seats && data.seats.length > 0) {
        const seatIds = data.seats.map((seat) => seat.seatId);
        setRecommendedSeatIds(seatIds);
        setRecommendationData(data);
        setRecommendationMessage(data.explanation || "Seats matching your preferences are highlighted.");
      } else {
        setRecommendedSeatIds([]);
        setRecommendationData(null);
        setRecommendationMessage("No available seats match your preferences right now.");
      }
    } catch (error) {
      setRecommendedSeatIds([]);
      setRecommendationData(null);
      setRecommendationMessage(
        error.status === 404
          ? "No available seats can be recommended right now."
          : "Unable to fetch seat recommendations. Please try again."
      );
      console.error("Recommendation error:", error);
    } finally {
      setRecommendationLoading(false);
    }
  };

  const requestRecommendations = () => {
    setRecommendationOpen(true);
    fetchRecommendations();
  };

  const clearRecommendations = () => {
    setRecommendationLoading(false);
    setRecommendedSeatIds([]);
    setRecommendationData(null);
    setRecommendationMessage("Suggestions dismissed. Your current selection is unchanged.");
  };

  const selectRecommendedSeats = () => {
    setSelected((current) => {
      const availableSuggestions = seats.filter(
        (seat) =>
          recommendedSeatIds.includes(seat.id) &&
          !seatPresentation(seat).unavailable &&
          !current.some((selectedSeat) => selectedSeat.id === seat.id)
      );
      const next = [...current, ...availableSuggestions.slice(0, Math.max(0, 5 - current.length))];
      return next;
    });
  };

  React.useEffect(() => {
    if (!recommendedSeatIds.length) return;

    const availableIds = new Set(
      seats
        .filter((seat) => !seatPresentation(seat).unavailable)
        .map((seat) => seat.id)
    );
    const currentIds = recommendedSeatIds.filter((seatId) => availableIds.has(seatId));

    if (currentIds.length !== recommendedSeatIds.length) {
      setRecommendedSeatIds(currentIds);
      setRecommendationData(null);
      setRecommendationMessage(
        "One or more suggested seats are no longer available. Refresh for a new suggestion."
      );
    }
  }, [recommendedSeatIds, seats]);

  React.useEffect(() => {
    if (!isAuthenticated || selected.length === 0) {
      setPreview(null);
      return;
    }
    const timer = setTimeout(() => {
      previewReward({
        bookingAmount: total,
        points: pointsInput ? Number(pointsInput) : 0,
        couponCode: couponInput.trim() || null,
      })
        .then((data) => setPreview(data))
        .catch(() => setPreview(null));
    }, 300);
    return () => clearTimeout(timer);
  }, [isAuthenticated, selected.length, total, pointsInput, couponInput]);

  React.useEffect(() => {
    if (!isAuthenticated) return;
    let active = true;
    getRewardSummary()
      .then((data) => {
        if (active) setRewardSummary(data);
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [isAuthenticated]);

  // Cancel a pending reservation through the backend.
  const cancelPendingBooking = async (bookingId) => {
    if (!bookingId) return;

    try {
      await apiFetch(`/api/bookings/cancel/${bookingId}`, {
        method: "POST",
      });
    } catch (error) {
      console.error("Unable to cancel pending booking:", error);
      toast.error(
        "Reservation cancellation could not be confirmed. It will expire automatically."
      );
    }

    try {
      await loadShowAndSeats();
    } catch {
      toast.error("Unable to refresh seat availability");
    }
  };

  // Open Razorpay Checkout.
  const openCheckout = (orderData) => {
    return new Promise((resolve, reject) => {
      if (!window.Razorpay) {
        reject(new Error("Razorpay Checkout is not available"));
        return;
      }

      checkoutOpened.current = true;

      const options = {
        key: orderData.keyId,
        amount: orderData.amount,
        currency: orderData.currency || "INR",

        name: orderData.name || "SRH CinePass",
        description: orderData.description || "Movie Ticket Booking",

        order_id: orderData.orderId,

        handler: async function (paymentResponse) {
          try {
            toast.loading("Verifying your payment...", {
              id: "payment-verification",
            });

            const verification = await apiFetch(
              "/api/bookings/verify-payment",
              {
                method: "POST",
                body: JSON.stringify({
                  razorpay_order_id:
                    paymentResponse.razorpay_order_id,

                  razorpay_payment_id:
                    paymentResponse.razorpay_payment_id,

                  razorpay_signature:
                    paymentResponse.razorpay_signature,
                }),
              }
            );

            toast.dismiss("payment-verification");

            if (
              !verification ||
              verification.status !== "CONFIRMED"
            ) {
              throw new Error(
                verification?.message ||
                  "Payment could not be confirmed by the server"
              );
            }

            activeBookingId.current = null;

            toast.success("Payment successful! Booking confirmed.");

            resolve({
              success: true,
              bookingId: verification.bookingId,
            });
          } catch (error) {
            toast.dismiss("payment-verification");

            console.error("Payment verification failed:", error);

            // Do not release seats automatically here:
            // Razorpay may have captured payment even if verification
            // temporarily failed. The reservation expires after 10 minutes.
            toast.error(
              (error.message ||
                "Payment verification failed. Please contact support.") +
                " Need help? Visit /support"
            );

            resolve({
              success: false,
              verificationFailed: true,
            });
          }
        },

        prefill: {},

        notes: {
          project: "SRH CinePass",
        },

        theme: {
          color: "#67e8f9",
        },

        modal: {
          ondismiss: async function () {
            if (!checkoutOpened.current) return;

            checkoutOpened.current = false;

            const bookingId = activeBookingId.current;
            activeBookingId.current = null;

            if (bookingId) {
              await cancelPendingBooking(bookingId);
            }

            setBooking(false);
            toast("Payment window closed. No booking was confirmed.");
            resolve({
              success: false,
              dismissed: true,
            });
          },
        },
      };

      try {
        const razorpay = new window.Razorpay(options);

        razorpay.on("payment.failed", function (response) {
          console.error("Razorpay payment failed:", response.error);

          toast.error(
            response.error?.description ||
              "Payment failed. You can retry or close checkout."
          );
        });

        razorpay.open();
      } catch (error) {
        checkoutOpened.current = false;
        reject(error);
      }
    });
  };

  // Complete payment-first booking flow.
  const book = async () => {
    if (booking) return;

    if (!isAuthenticated) {
      toast.error("Please login to book tickets");
      navigate("/login");
      return;
    }

    if (selected.length === 0) {
      toast.error("Select at least one seat");
      return;
    }

    if (selected.length > 5) {
      toast.error("Maximum 5 seats per booking");
      return;
    }

    let pendingBookingId = null;

    try {
      setBooking(true);

      /*
       * Re-validate the show and the selected seats immediately before
       * reserving. This closes the gap between opening the page and paying:
       * the show may have expired, or another customer may have taken a seat.
       */
      const [latestAvailability, latestSeats] = await Promise.all([
        getShowAvailability(id),
        getSeats(id),
      ]);

      if (!latestAvailability || latestAvailability.bookable !== true) {
        toast.error("This show is no longer available for booking.");
        await loadShowAndSeats();
        return;
      }

      const latestById = new Map(
        (Array.isArray(latestSeats) ? latestSeats : []).map((seat) => [
          seat.id,
          seat,
        ])
      );

      const seatsTaken = selected.filter(
        (seat) => latestById.get(seat.id)?.booked
      );

      if (seatsTaken.length > 0) {
        toast.error(
          "Some selected seats were just taken. Please choose again."
        );
        await loadShowAndSeats();
        return;
      }

      if (Number(latestAvailability.availableSeats) < selected.length) {
        toast.error(
          "Not enough seats are available right now. Please choose again."
        );
        await loadShowAndSeats();
        return;
      }

      // Load Razorpay Checkout.
      const scriptLoaded = await loadRazorpayScript();

      if (!scriptLoaded) {
        throw new Error(
          "Unable to load Razorpay Checkout. Check your internet connection."
        );
      }

      // Ask the backend to reserve seats and create a Razorpay order.
      const orderData = await apiFetch(
        "/api/bookings/create-order",
        {
          method: "POST",
          body: JSON.stringify({
            showId: Number(id),
            seatIds: selected.map((seat) => seat.id),
             rewardPointsToUse: pointsInput ? Number(pointsInput) : undefined,
             couponCode: couponInput.trim() || undefined,
          }),
        }
      );

      if (
        !orderData ||
        !orderData.bookingId ||
        !orderData.orderId ||
        !orderData.keyId ||
        !orderData.amount
      ) {
        throw new Error(
          orderData?.message ||
            "Invalid payment order received from server"
        );
      }

      pendingBookingId = orderData.bookingId;
      activeBookingId.current = pendingBookingId;

      // Open Razorpay payment window.
      const result = await openCheckout(orderData);

      if (result.success) {
        navigate("/My-Bookings", {
          state: { refresh: true },
        });
      } else if (result.verificationFailed) {
        // Payment may have succeeded at Razorpay.
        // Keep the reservation until expiry; do not pretend it failed.
        await loadShowAndSeats();
      } else if (result.dismissed) {
        // Cancellation and seat refresh are handled in ondismiss.
      }
    } catch (error) {
      console.error("Booking error:", error);

      toast.error(
        error.message || "Unable to start payment. Please try again."
      );

      // If the order was created but checkout failed to open,
      // release the pending reservation.
      if (pendingBookingId && activeBookingId.current) {
        activeBookingId.current = null;
        await cancelPendingBooking(pendingBookingId);
      } else {
        try {
          await loadShowAndSeats();
        } catch {
          toast.error("Unable to refresh seat availability");
        }
      }
    } finally {
      setBooking(false);
    }
  };

  if (loading) {
    return (
      <main className="pt-28">
        <Loading label="Preparing your seat map..." />
      </main>
    );
  }

  if (!show) {
    return (
      <main className="px-5 pt-40 text-center">
        Show not found.
      </main>
    );
  }

  return (
    <main className="cine-seat-page min-h-screen px-4 pb-20 pt-28 sm:px-6 lg:px-10">
      <div className="mx-auto max-w-[1360px]">
        <button
          onClick={() => navigate(-1)}
          className="mb-6 flex items-center gap-2 text-sm text-[var(--text-secondary)] transition hover:text-[var(--brand)] focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[var(--focus-ring)]"
        >
          <ArrowLeft size={17} />
          Back to showtimes
        </button>

        <header className="cine-seat-hero mb-6">
          <div>
            <p className="cine-seat-eyebrow">Select your seats</p>
            <h1>{show.movie?.title || "Movie"}</h1>
            <p className="cine-seat-meta">
              <span><MapPin size={14} />{show.theatre?.name || "Theatre"}</span>
              <span>{formatDate(show.showDate)}</span>
              <span><Clock3 size={14} />{formatTime(show.showTime)}</span>
            </p>
          </div>
          <div className="cine-seat-price">
            <span>Ticket price</span>
            <strong>{money(price)}</strong>
            <small>per seat</small>
          </div>
        </header>

        {availability && availability.bookable === false && (
          <div className="cine-seat-alert cine-seat-alert--warning">
            <Info size={17} />
            <span>This show is no longer open for booking. The seat map is shown for reference only.</span>
          </div>
        )}

        {availability && availability.bookable !== false && Number(availability.availableSeats) === 0 && (
          <div className="cine-seat-alert cine-seat-alert--danger">
            <Info size={17} />
            <span>This show is sold out.</span>
          </div>
        )}

        <section className="cine-ai-panel" aria-labelledby="smart-seat-heading">
          <div className="cine-ai-panel__intro">
            <span className="cine-ai-panel__icon"><Bot size={19} /></span>
            <div>
              <p className="cine-seat-eyebrow">CinePass Smart Seats</p>
              <h2 id="smart-seat-heading">Find My Best Seats</h2>
              <p>Explore a live, availability-aware suggestion. It never reserves or books anything for you.</p>
            </div>
          </div>
          <button
            type="button"
            onClick={requestRecommendations}
            disabled={recommendationLoading || availability?.bookable === false}
            aria-expanded={recommendationOpen}
            className="cine-ai-panel__action"
          >
            {recommendationLoading ? <span className="cine-spinner" aria-hidden="true" /> : <Sparkles size={16} />}
            {recommendationLoading ? "Finding your view..." : "Find My Best Seats"}
          </button>

          {recommendationOpen && (
            <div className="cine-ai-panel__preferences">
              <div className="cine-ai-panel__pref-group">
                <p className="cine-ai-panel__label">Number of seats</p>
                <div className="cine-seat-count-select">
                  {[2, 3, 4].map((n) => (
                    <button
                      type="button"
                      key={n}
                      className={numSeatsPreference === n ? "is-active" : ""}
                      aria-pressed={numSeatsPreference === n}
                      onClick={() => setNumSeatsPreference(n)}
                    >
                      {n}
                    </button>
                  ))}
                </div>
              </div>

              <div className="cine-ai-panel__pref-group">
                <p className="cine-ai-panel__label">Viewing experience</p>
                <div className="cine-experience-options" role="group" aria-label="Seat viewing preference">
                  {[
                    ["BEST_OVERVIEW", "Best overall view"],
                    ["BEST_VIEWING_ANGLE", "Best viewing angle"],
                    ["BEST_BUDGET", "Budget-friendly"],
                    ["BEST_COMFORT", "Extra comfort"],
                    ["BEST_FOR_GROUPS", "Group seating"],
                    ["BEST_AVAILABLE", "Best available"],
                  ].map(([value, label]) => (
                    <button
                      type="button"
                      key={value}
                      className={experienceType === value ? "is-active" : ""}
                      aria-pressed={experienceType === value}
                      onClick={() => setExperienceType(value)}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              </div>

              <div className="cine-ai-panel__pref-group">
                <p className="cine-ai-panel__label">Maximum total budget (INR)</p>
                <label htmlFor="seat-recommendation-budget" className="sr-only">
                  Maximum total budget in INR
                </label>
                <input
                  id="seat-recommendation-budget"
                  type="number"
                  min="0"
                  value={maxBudgetPreference}
                  onChange={(e) => setMaxBudgetPreference(e.target.value)}
                  placeholder="e.g. 800"
                  className="cine-budget-input"
                />
              </div>

              <div className="cine-ai-panel__pref-group cine-ai-panel__pref-group--toggle">
                <label className="cine-toggle-label">
                  <input
                    type="checkbox"
                    checked={accessibilityPreference}
                    onChange={(e) => setAccessibilityPreference(e.target.checked)}
                  />
                  <span>Accessible seating</span>
                </label>
              </div>

              <div className="cine-ai-panel__controls">
                <button
                  type="button"
                  onClick={fetchRecommendations}
                  disabled={recommendationLoading}
                  className="cine-ai-panel__refresh"
                >
                  {recommendationLoading ? (
                    <span className="cine-spinner" aria-hidden="true" />
                  ) : (
                    <Sparkles size={14} />
                  )}
                  {" Refresh suggestions"}
                </button>
                <button type="button" className="is-quiet" onClick={clearRecommendations}>
                  <X size={14} /> Dismiss
                </button>
              </div>

              {recommendationData && (
                <div className="cine-recommendation-card">
                  <div className="cine-recommendation-card__header">
                    <span className="cine-recommendation-card__type">
                      {recommendationData.recommendationType.replace(/_/g, " ").toLowerCase()}
                    </span>
                    <span className="cine-recommendation-card__score">
                      Match: {Math.round(recommendationData.matchScore)}%
                    </span>
                  </div>
                  <p className="cine-recommendation-card__explanation">
                    {recommendationData.explanation}
                  </p>
                  <div className="cine-recommendation-card__seats">
                    {recommendationData.seats.map((seat) => (
                      <span key={seat.seatId} className="cine-recommendation-card__seat">
                        {seat.seatLabel}
                      </span>
                    ))}
                  </div>
                  <div className="cine-recommendation-card__price">
                    Total: {money(recommendationData.totalPrice)}
                  </div>
                  {recommendationData.limitations && recommendationData.limitations.length > 0 && (
                    <p className="cine-recommendation-card__limitations">
                      <small>{recommendationData.limitations.join(" ")}</small>
                    </p>
                  )}
                </div>
              )}

              {recommendationMessage && !recommendationData && (
                <p className="cine-ai-panel__message" role="status" aria-live="polite">{recommendationMessage}</p>
              )}
              {recommendationData && recommendationData.seats.length > 0 && (
                <button
                  type="button"
                  className="cine-ai-panel__select"
                  onClick={selectRecommendedSeats}
                >
                  <Check size={15} /> Select highlighted seats
                </button>
              )}
            </div>
          )}
        </section>

        <div className="cine-seat-layout">
          <section className="cine-auditorium" aria-labelledby="auditorium-heading">
            <div className="cine-auditorium__header">
              <div>
                <p className="cine-seat-eyebrow">Auditorium</p>
                <h2 id="auditorium-heading">Choose your view</h2>
              </div>
              <p>{availability?.availableSeats ?? seats.filter((seat) => !seatPresentation(seat).unavailable).length} seats currently available</p>
            </div>

            <div className="cine-seat-map-scroll" tabIndex="0" aria-label="Cinema seat map. Scroll horizontally on smaller screens.">
              <div className="cine-seat-map">
                <div className="cine-screen" aria-label="Screen is at the front of the auditorium">
                  <div className="cine-screen__arc" />
                  <span>SCREEN</span>
                </div>

                {seats.length === 0 ? (
                  <div className="cine-seat-empty">
                    No seats are configured for this show yet. Please contact the theatre administrator.
                  </div>
                ) : (
                  <div className="cine-seat-rows">
                    {rows.map(({ row, items }) => (
                      <div className="cine-seat-row" key={row}>
                        <span className="cine-seat-row__label" aria-hidden="true">{row}</span>
                        <div className="cine-seat-row__seats">
                          {items.map(({ seat, index, label }) => {
                            const active = selected.some((item) => item.id === seat.id);
                            const presentation = seatPresentation(seat);
                            const recommended = recommendedSeatIds.includes(seat.id);
                            const state = presentation.unavailable ? "booked" : active ? "selected" : "available";
                            const disabled = presentation.unavailable || booking || availability?.bookable === false;

                            return (
                              <button
                                key={seat.id}
                                type="button"
                                disabled={disabled}
                                onClick={() => choose(seat)}
                                aria-pressed={active}
                                aria-label={`Seat ${label}, ${state}${recommended ? ", AI recommended" : ""}`}
                                title={presentation.unavailable ? "Booked or temporarily reserved" : `Seat ${label}`}
                                style={{ "--seat-delay": `${Math.min(index * 18, 280)}ms` }}
                                className={`cine-chair cine-chair--${state.replace(" ", "-")}${recommended ? " cine-chair--recommended" : ""}`}
                              >
                                <span className="cine-chair__back" aria-hidden="true" />
                                <span className="cine-chair__label">{label}</span>
                                <span className="cine-chair__base" aria-hidden="true" />
                                {active && <Check className="cine-chair__state" size={12} aria-hidden="true" />}
                                {recommended && !active && <Sparkles className="cine-chair__state" size={11} aria-hidden="true" />}
                              </button>
                            );
                          })}
                        </div>
                        <span className="cine-seat-row__label" aria-hidden="true">{row}</span>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>

            <div className="cine-seat-legend" aria-label="Seat map legend">
              <span><i className="cine-chair cine-chair--available" /><Armchair size={13} /> Available</span>
              <span><i className="cine-chair cine-chair--selected" /><Check size={13} /> Selected</span>
              <span><i className="cine-chair cine-chair--booked" /><X size={13} /> Booked</span>
              <span><i className="cine-chair cine-chair--recommended" /><Sparkles size={13} /> AI recommended</span>
            </div>
          </section>

          <aside className="cine-booking-summary" aria-label="Booking summary">
            <div className="cine-booking-summary__heading">
              <span><Ticket size={20} /></span>
              <div>
                <p className="cine-seat-eyebrow">Your booking</p>
                <h2>Booking summary</h2>
              </div>
              <em>{selected.length}/5</em>
            </div>

            <div className="cine-summary-seats">
              <span>Selected seats</span>
              <strong>{selected.length ? selected.map(seatDisplayLabel).join(", ") : "Choose up to 5 seats"}</strong>
              {selectedCategoryBreakdown.length > 0 && (
                <small>{selectedCategoryBreakdown.map(([category, count]) => `${category} · ${count}`).join("  /  ")}</small>
              )}
            </div>

            <dl className="cine-summary-totals">
              <div><dt>Price per seat</dt><dd>{money(price)}</dd></div>
              <div><dt>Subtotal</dt><dd>{money(total)}</dd></div>
              {preview?.valid && preview.pointsDiscount > 0 && <div className="is-discount"><dt>Rewards discount</dt><dd>−{money(preview.pointsDiscount)}</dd></div>}
              {preview?.valid && preview.couponDiscount > 0 && <div className="is-discount"><dt>Coupon discount</dt><dd>−{money(preview.couponDiscount)}</dd></div>}
              <div className="cine-summary-totals__payable"><dt>Final payable:</dt><dd>{preview?.valid ? money(preview.payableAmount) : money(total)}</dd></div>
            </dl>

            {isAuthenticated && rewardSummary && (
              <section className="cine-rewards-summary" aria-labelledby="rewards-summary-heading">
                <div>
                  <p id="rewards-summary-heading">Rewards & coupon</p>
                  <span>Available: {rewardSummary.availablePoints} pts</span>
                </div>
                <label>
                  <span className="sr-only">Reward points to use</span>
                  <input type="number" min="0" value={pointsInput} onChange={(e) => setPointsInput(e.target.value)} placeholder="Points to use" />
                </label>
                <label>
                  <span className="sr-only">Coupon code</span>
                  <input type="text" value={couponInput} onChange={(e) => setCouponInput(e.target.value)} placeholder="Coupon code" />
                </label>
                {preview && !preview.valid && <p className="cine-rewards-summary__error" role="status">{preview.message}</p>}
                {preview?.valid && (preview.pointsDiscount > 0 || preview.couponDiscount > 0) && <p className="cine-rewards-summary__applied" role="status">Savings applied by the server.</p>}
                <small>Discounts are calculated by the server at checkout.</small>
              </section>
            )}

            <button
              disabled={booking || selected.length === 0 || seats.length === 0 || availability?.bookable === false || (availability && Number(availability.availableSeats) === 0)}
              onClick={book}
              className="cine-payment-button"
            >
              {booking ? <><span className="cine-spinner" aria-hidden="true" /> Processing secure payment...</> : <><LockKeyhole size={16} /> Proceed to Payment</>}
            </button>

            <p className="cine-booking-summary__notice"><Info size={14} /> Seats are reserved for 10 minutes during payment. Confirmation only happens after server-side payment verification.</p>
          </aside>
        </div>
      </div>
    </main>
  );
}
