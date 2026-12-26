import React from "react";
import { useNavigate, useParams } from "react-router-dom";
import {
  ArrowLeft,
  Bot,
  Check,
  Flame,
  Info,
  Popcorn,
  Sparkles,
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
import { money } from "../lib/formatters";
import {
  buildSeatGroups,
  resolveSeatCategory,
  resolveSeatPrice,
  seatDisplayLabel,
  seatPresentation,
  supportsAccessibleSeats,
} from "../lib/seatPresentation";
import Loading from "../components/Loading";
import BookingProgress from "../components/seat/BookingProgress";
import BookingSummary from "../components/seat/BookingSummary";
import CinemaScreen from "../components/seat/CinemaScreen";
import MovieShowHeader from "../components/seat/MovieShowHeader";
import Seat from "../components/seat/Seat";
import SeatCategoryDivider from "../components/seat/SeatCategoryDivider";
import SeatLegend from "../components/seat/SeatLegend";
import SeatZoomControls from "../components/seat/SeatZoomControls";
import FoodBeverageDrawer from "../components/seat/FoodBeverageDrawer";
import { computeConcessionCart, computeSeatHeatmap } from "../lib/concessions";
import { useAuth } from "../context/AuthContext";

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
  const [loadError, setLoadError] = React.useState("");
  const [booking, setBooking] = React.useState(false);
  const [confirmPhase, setConfirmPhase] = React.useState("idle");
  const [availability, setAvailability] = React.useState(null);
  const [zoom, setZoom] = React.useState(1);
  const [showHeatmap, setShowHeatmap] = React.useState(false);
  const [foodDrawerOpen, setFoodDrawerOpen] = React.useState(false);
  const [foodCart, setFoodCart] = React.useState(() => {
    try {
      const saved = sessionStorage.getItem(`cinepass_fb_${id}`);
      return saved ? JSON.parse(saved) : {};
    } catch {
      return {};
    }
  });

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
    setLoadError("");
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

  const retryLoad = React.useCallback(async () => {
    setLoading(true);
    setLoadError("");
    try {
      await loadShowAndSeats();
    } catch (error) {
      const msg = error.message || "Unable to load show or seats";
      setLoadError(msg);
      toast.error(msg);
    } finally {
      setLoading(false);
    }
  }, [loadShowAndSeats]);

  React.useEffect(() => {
    let active = true;

    async function load() {
      setLoading(true);
      setLoadError("");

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
          const msg = error.message || "Unable to load show or seats";
          setLoadError(msg);
          toast.error(msg);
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
  const seatGroups = React.useMemo(
    () => buildSeatGroups(seats, show),
    [seats, show]
  );
  const accessibleSupported = React.useMemo(
    () => supportsAccessibleSeats(seats),
    [seats]
  );
  const heatmap = React.useMemo(
    () => computeSeatHeatmap(seatGroups, (seat) => seatPresentation(seat).unavailable),
    [seatGroups]
  );
  const concession = React.useMemo(
    () => computeConcessionCart(foodCart),
    [foodCart]
  );

  React.useEffect(() => {
    try {
      if (concession.count > 0) {
        sessionStorage.setItem(`cinepass_fb_${id}`, JSON.stringify(foodCart));
      } else {
        sessionStorage.removeItem(`cinepass_fb_${id}`);
      }
    } catch {
      // Storage may be unavailable in restricted contexts.
    }
  }, [id, foodCart, concession.count]);

  const updateFoodQty = (itemId, nextQty) => {
    const safeQty = Math.min(10, Math.max(0, Math.floor(Number(nextQty || 0))));
    setFoodCart((prev) => {
      const next = { ...prev };
      if (safeQty <= 0) delete next[itemId];
      else next[itemId] = safeQty;
      return next;
    });
  };

  const clearFoodCart = () => setFoodCart({});

  const screenLabel =
    show?.screenNumber ||
    show?.screen ||
    show?.auditorium ||
    show?.theatre?.screenNumber ||
    "";
  const audioFormat =
    show?.audioFormat || show?.soundFormat || show?.format || "";

  const availableSeatCount = availability?.availableSeats ??
    seats.filter((seat) => !seatPresentation(seat).unavailable).length;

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
      return undefined;
    }
    let cancelled = false;
    const timer = setTimeout(() => {
      previewReward({
        bookingAmount: total,
        points: pointsInput ? Number(pointsInput) : 0,
        couponCode: couponInput.trim() || null,
      })
        .then((data) => {
          if (!cancelled) setPreview(data);
        })
        .catch(() => {
          if (!cancelled) setPreview(null);
        });
    }, 300);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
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
      setConfirmPhase("locking");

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

      const seatsTaken = selected.filter((seat) => {
        const latestSeat = latestById.get(seat.id);
        return !latestSeat || seatPresentation(latestSeat).unavailable;
      });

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

      // Brief tactile success micro-interaction before opening the payment modal.
      setConfirmPhase("confirmed");
      const prefersReducedMotion =
        typeof window !== "undefined" &&
        window.matchMedia?.("(prefers-reduced-motion: reduce)").matches;
      await new Promise((resolve) =>
        setTimeout(resolve, prefersReducedMotion ? 120 : 520)
      );
      setConfirmPhase("paying");

      // Open Razorpay payment window.
      const result = await openCheckout(orderData);

      if (result.success) {
        setFoodCart({});
        try {
          sessionStorage.removeItem(`cinepass_fb_${id}`);
        } catch {
          // ignore
        }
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
      setConfirmPhase("idle");
    }
  };

  const zoomIn = () =>
    setZoom((value) => Math.min(1.4, Math.round((value + 0.1) * 10) / 10));
  const zoomOut = () =>
    setZoom((value) => Math.max(0.6, Math.round((value - 0.1) * 10) / 10));
  const resetZoom = () => setZoom(1);
  const setZoomPreset = (value) =>
    setZoom(Math.min(1.4, Math.max(0.6, Math.round(value * 10) / 10)));

  if (loading) {
    return (
      <main className="pt-28">
        <Loading label="Preparing your seat map..." />
      </main>
    );
  }

  if (loadError && !show) {
    return (
      <main className="mx-auto max-w-lg px-5 pt-40 text-center">
        <div
          role="alert"
          className="flex flex-col items-center gap-4 rounded-2xl border border-rose-500/30 bg-[var(--surface)] px-6 py-10"
        >
          <p className="text-base font-semibold text-[var(--text-primary)]">
            Unable to load this show
          </p>
          <p className="text-sm text-[var(--text-muted)]">{loadError}</p>
          <div className="flex flex-wrap items-center justify-center gap-3">
            <button
              type="button"
              onClick={retryLoad}
              className="rounded-full border border-[var(--brand)] bg-[var(--brand-subtle)] px-5 py-2 text-xs font-semibold text-[var(--brand-text)] transition hover:bg-[var(--brand)] hover:text-slate-950"
            >
              Retry
            </button>
            <button
              type="button"
              onClick={() => navigate(-1)}
              className="rounded-full border border-[var(--border)] px-5 py-2 text-xs font-semibold text-[var(--text-secondary)] transition hover:text-[var(--text-primary)]"
            >
              Go back
            </button>
          </div>
        </div>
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

  const removeSeatById = (seatId) => {
    setSelected((prev) => prev.filter((item) => item.id !== seatId));
  };

  const clearSelectedSeats = () => {
    setSelected([]);
  };

  const useAllRewardPoints = () => {
    const pts = Math.max(0, Math.floor(Number(rewardSummary?.availablePoints || 0)));
    if (pts > 0) {
      setPointsInput(String(pts));
    }
  };

  const payableAmount = preview?.valid ? preview.payableAmount : total;

  const proceedDisabled =
    booking ||
    selected.length === 0 ||
    seats.length === 0 ||
    availability?.bookable === false ||
    (availability && Number(availability.availableSeats) === 0);

  return (
    <main className="premium-seat-page min-h-screen px-4 pb-28 pt-28 sm:px-6 lg:px-10 lg:pb-20">
      <div className="premium-seat-shell">
        <button
          type="button"
          onClick={() => navigate(-1)}
          className="premium-back"
        >
          <ArrowLeft size={17} aria-hidden="true" />
          Back to showtimes
        </button>

        <MovieShowHeader show={show} />
        <BookingProgress currentStep={3} />

        {availability && availability.bookable === false && (
          <div className="premium-alert premium-alert--warning">
            <Info size={17} aria-hidden="true" />
            <span>This show is no longer open for booking. The seat map is shown for reference only.</span>
          </div>
        )}

        {availability && availability.bookable !== false && Number(availability.availableSeats) === 0 && (
          <div className="premium-alert premium-alert--danger">
            <Info size={17} aria-hidden="true" />
            <span>This show is sold out.</span>
          </div>
        )}

        <section className="premium-ai" aria-labelledby="smart-seat-heading">
          <div className="premium-ai__intro">
            <span className="premium-ai__icon"><Bot size={19} aria-hidden="true" /></span>
            <div>
              <p className="premium-eyebrow">CinePass Smart Seats</p>
              <h2 id="smart-seat-heading">Find My Best Seats</h2>
              <p>Explore a live, availability-aware suggestion. It never reserves or books anything for you.</p>
            </div>
          </div>
          <button
            type="button"
            onClick={requestRecommendations}
            disabled={recommendationLoading || availability?.bookable === false}
            aria-expanded={recommendationOpen}
            className="premium-ai__action"
          >
            {recommendationLoading ? <span className="premium-spinner" aria-hidden="true" /> : <Sparkles size={16} aria-hidden="true" />}
            {recommendationLoading ? "Finding your view..." : "Find My Best Seats"}
          </button>

          {recommendationOpen && (
            <div className="premium-ai__preferences">
              <div className="premium-ai__pref-group">
                <p className="premium-ai__label">Number of seats</p>
                <div className="premium-ai__count">
                  {[1, 2, 3, 4, 5].map((n) => (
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

              <div className="premium-ai__pref-group">
                <p className="premium-ai__label">Viewing experience</p>
                <div className="premium-ai__options" role="group" aria-label="Seat viewing preference">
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

              <div className="premium-ai__pref-group">
                <p className="premium-ai__label">Maximum total budget (INR)</p>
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
                  className="premium-ai__budget"
                />
              </div>

              <div className="premium-ai__pref-group premium-ai__pref-group--toggle">
                <label className="premium-ai__toggle">
                  <input
                    type="checkbox"
                    checked={accessibilityPreference}
                    onChange={(e) => setAccessibilityPreference(e.target.checked)}
                  />
                  <span>Accessible seating</span>
                </label>
              </div>

              <div className="premium-ai__controls">
                <button
                  type="button"
                  onClick={fetchRecommendations}
                  disabled={recommendationLoading}
                  className="premium-ai__refresh"
                >
                  {recommendationLoading ? (
                    <span className="premium-spinner" aria-hidden="true" />
                  ) : (
                    <Sparkles size={14} aria-hidden="true" />
                  )}
                  {" Refresh suggestions"}
                </button>
                <button type="button" className="is-quiet" onClick={clearRecommendations}>
                  <X size={14} aria-hidden="true" /> Dismiss
                </button>
              </div>

              {recommendationData && (
                <div className="premium-ai__card">
                  <div className="premium-ai__card-header">
                    <span className="premium-ai__card-type">
                      {recommendationData.recommendationType.replace(/_/g, " ").toLowerCase()}
                    </span>
                    <span className="premium-ai__card-score">
                      Match: {Math.round(recommendationData.matchScore)}%
                    </span>
                  </div>
                  <p className="premium-ai__card-explanation">
                    {recommendationData.explanation}
                  </p>
                  <div className="premium-ai__card-seats">
                    {recommendationData.seats.map((seat) => (
                      <span key={seat.seatId} className="premium-ai__card-seat">
                        {seat.seatLabel}
                      </span>
                    ))}
                  </div>
                  <div className="premium-ai__card-price">
                    Total: {money(recommendationData.totalPrice)}
                  </div>
                  {recommendationData.limitations && recommendationData.limitations.length > 0 && (
                    <p className="premium-ai__card-limitations">
                      <small>{recommendationData.limitations.join(" ")}</small>
                    </p>
                  )}
                </div>
              )}

              {recommendationMessage && !recommendationData && (
                <p className="premium-ai__message" role="status" aria-live="polite">{recommendationMessage}</p>
              )}
              {recommendationData && recommendationData.seats.length > 0 && (
                <button
                  type="button"
                  className="premium-ai__select"
                  onClick={selectRecommendedSeats}
                >
                  <Check size={15} aria-hidden="true" /> Select highlighted seats
                </button>
              )}
            </div>
          )}
        </section>

        <div className="premium-seat-grid">
          <section className="premium-auditorium" aria-labelledby="auditorium-heading">
            <div className="premium-auditorium__header">
              <div>
                <p className="premium-eyebrow">Auditorium</p>
                <h2 id="auditorium-heading">Choose your view</h2>
              </div>
              <span className="premium-live-badge">
                <span className="premium-live-dot" aria-hidden="true" />
                {availableSeatCount} seats available
              </span>
            </div>

            <div className="premium-map-toolbar">
              <p>Select up to 5 seats. Tap a highlighted seat to add or remove it.</p>
              <div className="premium-map-toolbar__actions">
                <button
                  type="button"
                  aria-pressed={showHeatmap}
                  onClick={() => setShowHeatmap((value) => !value)}
                  className={`premium-toolbar-chip${showHeatmap ? " is-active is-heatmap" : ""}`}
                >
                  <Flame size={14} aria-hidden="true" />
                  <span>Heatmap</span>
                </button>
                <button
                  type="button"
                  onClick={() => setFoodDrawerOpen(true)}
                  className={`premium-toolbar-chip${concession.count > 0 ? " is-active" : ""}`}
                >
                  <Popcorn size={14} aria-hidden="true" />
                  <span>Snacks</span>
                  {concession.count > 0 && (
                    <em className="premium-toolbar-chip__badge">{concession.count}</em>
                  )}
                </button>
                <SeatZoomControls
                  zoom={zoom}
                  onZoomIn={zoomIn}
                  onZoomOut={zoomOut}
                  onReset={resetZoom}
                  onSetZoom={setZoomPreset}
                />
              </div>
            </div>

            {showHeatmap && (
              <div
                className="premium-heatmap-legend"
                role="status"
                aria-label="Auditorium occupancy heatmap legend"
              >
                <span className="premium-heatmap-legend__title">
                  <Flame size={13} aria-hidden="true" />
                  {heatmap.occupancyPct}% occupied ({heatmap.bookedSeats}/{heatmap.totalSeats})
                </span>
                <div className="premium-heatmap-legend__scale">
                  <span>
                    <i className="is-cool" aria-hidden="true" />
                    Open zone
                  </span>
                  <span>
                    <i className="is-warm" aria-hidden="true" />
                    Popular
                  </span>
                  <span>
                    <i className="is-hot" aria-hidden="true" />
                    High demand
                  </span>
                </div>
              </div>
            )}

            <p className="premium-map-mobile-hint" aria-hidden="true">
              Swipe left or right to view every seat. Tap a seat to select it.
            </p>

            <div
              className="premium-seat-map-scroll"
              tabIndex="0"
              aria-label="Cinema seat map. Scroll horizontally on smaller screens."
            >
              <div
                className={`premium-stage${showHeatmap ? " is-heatmap-active" : ""}`}
                style={{ "--seat-scale": zoom }}
              >
                <CinemaScreen screenLabel={screenLabel} />

                {seats.length === 0 ? (
                  <div className="premium-seat-empty">
                    No seats are configured for this show yet. Please contact the theatre administrator.
                  </div>
                ) : (
                  seatGroups.map((group) => (
                    <div className="premium-tier" key={group.key}>
                      <SeatCategoryDivider
                        label={group.label}
                        price={group.price}
                        count={group.count}
                        tone={group.tone}
                      />
                      {group.rows.map(({ row, items }) => (
                        <div className="premium-row" key={`${group.key}-${row}`}>
                          <span className="premium-row__label" aria-hidden="true">
                            {row}
                            {showHeatmap && (
                              <small className="premium-row__occ">
                                {heatmap.rowOccupancy.get(row) ?? 0}%
                              </small>
                            )}
                          </span>
                          <div className="premium-row__seats">
                            {items.map(({ seat, index, label }) => {
                              const active = selected.some((item) => item.id === seat.id);
                              const presentation = seatPresentation(seat);
                              const recommended = recommendedSeatIds.includes(seat.id);
                              const state = presentation.unavailable ? "booked" : active ? "selected" : "available";
                              const disabled = presentation.unavailable || booking || availability?.bookable === false;
                              const heatmapZone = showHeatmap ? heatmap.seatZones.get(seat.id) || "cool" : null;

                              return (
                                <Seat
                                  key={seat.id}
                                  seat={seat}
                                  label={label}
                                  state={state}
                                  recommended={recommended}
                                  heatmapZone={heatmapZone}
                                  disabled={disabled}
                                  price={resolveSeatPrice(seat, show)}
                                  category={resolveSeatCategory(seat) || "Regular"}
                                  delay={Math.min(index * 18, 280)}
                                  onSelect={() => choose(seat)}
                                />
                              );
                            })}
                          </div>
                          <span className="premium-row__label" aria-hidden="true">{row}</span>
                        </div>
                      ))}
                    </div>
                  ))
                )}
              </div>
            </div>

            <SeatLegend accessibleSupported={accessibleSupported} />
          </section>

          <BookingSummary
            show={show}
            selected={selected}
            price={price}
            total={total}
            preview={preview}
            rewardSummary={rewardSummary}
            pointsInput={pointsInput}
            couponInput={couponInput}
            onPointsChange={(event) => setPointsInput(event.target.value)}
            onCouponChange={(event) => setCouponInput(event.target.value)}
            onProceed={book}
            booking={booking}
            confirmPhase={confirmPhase}
            disabled={proceedDisabled}
            isAuthenticated={isAuthenticated}
            screenLabel={screenLabel}
            audioFormat={audioFormat}
            foodItems={concession.items}
            foodCount={concession.count}
            foodTotal={concession.total}
            onOpenFoodDrawer={() => setFoodDrawerOpen(true)}
            onRemoveSeat={removeSeatById}
            onClearSeats={clearSelectedSeats}
            onUseMaxPoints={useAllRewardPoints}
          />
        </div>
      </div>

      {selected.length > 0 && availability?.bookable !== false && (
        <div
          className="fixed inset-x-0 bottom-0 z-40 border-t border-[var(--border)] bg-[var(--surface)]/95 px-4 py-3 backdrop-blur-lg lg:hidden"
          role="region"
          aria-label="Quick checkout bar"
        >
          <div className="mx-auto flex max-w-2xl items-center justify-between gap-3">
            <div className="min-w-0">
              <p className="truncate text-xs font-semibold text-[var(--text-primary)]">
                {selected.length} {selected.length === 1 ? "seat" : "seats"} ·{" "}
                {selected.map(seatDisplayLabel).join(", ")}
              </p>
              <p className="text-sm font-bold text-[var(--brand-text)]">
                {money(payableAmount)}
              </p>
            </div>
            <button
              type="button"
              disabled={proceedDisabled}
              onClick={book}
              className="shrink-0 rounded-full bg-gradient-to-r from-[#08b9f5] to-[#2563eb] px-5 py-2.5 text-xs font-bold text-[#041018] shadow-[0_8px_20px_rgba(8,145,245,0.28)] transition disabled:opacity-50"
            >
              {booking ? "Processing..." : "Pay Now"}
            </button>
          </div>
        </div>
      )}

      <FoodBeverageDrawer
        open={foodDrawerOpen}
        onClose={() => setFoodDrawerOpen(false)}
        cart={foodCart}
        onChangeQty={updateFoodQty}
        onClear={clearFoodCart}
        foodCount={concession.count}
        foodTotal={concession.total}
      />
    </main>
  );
}
