import React from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { AlertTriangle, CheckCircle2, Loader2, X } from "lucide-react";
import toast from "react-hot-toast";

import {
  cancelBookingTickets,
  getCancellationPreview,
  getBookingRefund,
} from "../lib/supportApi";

const inr = (paise) =>
  `₹${(Number(paise || 0) / 100).toLocaleString("en-IN", {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;

/**
 * Customer-facing cancellation flow. All amounts come from the backend
 * preview; the UI never calculates or submits a refund amount.
 */
export default function CancellationDialog({ booking, onClose }) {
  const queryClient = useQueryClient();
  const [selected, setSelected] = React.useState([]);
  const [confirmed, setConfirmed] = React.useState(false);
  const [result, setResult] = React.useState(null);

  const previewQuery = useQuery({
    queryKey: ["cancellation-preview", booking.id],
    queryFn: () => getCancellationPreview(booking.id),
  });

  const cancelMutation = useMutation({
    mutationFn: () => {
      const key =
        typeof crypto !== "undefined" && crypto.randomUUID
          ? crypto.randomUUID()
          : `${Date.now()}-${Math.random()}`;
      return cancelBookingTickets(
        booking.id,
        { ticketIds: selected, reason: "Customer requested cancellation" },
        key
      );
    },
    onSuccess: (refund) => {
      setResult(refund);
      queryClient.invalidateQueries({ queryKey: ["bookings"] });
      queryClient.invalidateQueries({ queryKey: ["tickets"] });
      queryClient.invalidateQueries({ queryKey: ["cancellation-preview", booking.id] });
      // Accounting changed: refresh reward balances, ledgers and coupon availability.
      queryClient.invalidateQueries({ queryKey: ["rewards"] });
      queryClient.invalidateQueries({ queryKey: ["coupons"] });
      toast.success("Cancellation request submitted");
    },
    onError: (error) => toast.error(error.message || "Could not cancel tickets"),
  });

  const refundQuery = useQuery({
    queryKey: ["booking-refund", booking.id],
    queryFn: () => getBookingRefund(booking.id),
    enabled: Boolean(result),
    refetchInterval: 5000,
  });

  const rows = previewQuery.data?.tickets || [];
  const eligibleRows = rows.filter((row) => row.eligible);
  const previewSelected = eligibleRows.filter((row) => selected.includes(row.ticketId));

  const eligibleIds = eligibleRows.map((row) => row.ticketId).join(",");

  React.useEffect(() => {
    if (eligibleIds && !selected.length) {
      setSelected(eligibleIds.split(",").map(Number));
    }
  }, [eligibleIds, selected.length]);

  const toggle = (id) => {
    setSelected((current) =>
      current.includes(id) ? current.filter((value) => value !== id) : [...current, id]
    );
  };

  const displayRefund = refundQuery.data || result;

  return (
    <div
      className="fixed inset-0 z-[120] flex items-center justify-center bg-[var(--overlay)] p-4"
      role="dialog"
      aria-modal="true"
      aria-label="Cancel tickets"
    >
      <div className="max-h-[90vh] w-full max-w-lg overflow-y-auto rounded-3xl border border-[var(--border)] bg-[var(--elevated)] p-6 shadow-2xl">
        <div className="flex items-start justify-between gap-4">
          <div>
            <h2 className="text-xl font-semibold text-[var(--text-primary)]">
              Cancel tickets
            </h2>
            <p className="mt-1 text-xs text-[var(--text-muted)]">
              Booking reference CINEPASS-{booking.id}
            </p>
          </div>
          <button
            type="button"
            aria-label="Close cancellation dialog"
            onClick={onClose}
            className="grid h-9 w-9 place-items-center rounded-full border border-[var(--border)] text-[var(--text-secondary)] hover:text-[var(--brand)]"
          >
            <X size={17} />
          </button>
        </div>

        {previewQuery.isLoading && (
          <p className="mt-6 text-sm text-[var(--text-secondary)]">Checking eligibility…</p>
        )}

        {previewQuery.isError && (
          <p className="mt-6 text-sm text-[var(--state-error)]">
            {previewQuery.error?.message || "Could not load cancellation details"}
          </p>
        )}

        {!previewQuery.data?.eligible && !previewQuery.isLoading && (
          <p className="mt-6 flex items-start gap-2 rounded-xl border border-[var(--warning)]/30 bg-[var(--warning)]/5 p-4 text-sm text-[var(--text-secondary)]">
            <AlertTriangle size={16} className="mt-0.5 shrink-0 text-[var(--warning)]" />
            {previewQuery.data?.reason || "This booking is not eligible for cancellation."}
          </p>
        )}

        {previewQuery.data?.eligible && (
          <>
            <p className="mt-5 text-xs leading-5 text-[var(--text-secondary)]">
              {previewQuery.data.cancellationPolicy}
            </p>

            <div className="mt-4 space-y-2">
              {rows.map((row) => (
                <label
                  key={row.ticketId}
                  className={`flex items-center justify-between gap-3 rounded-xl border px-4 py-3 ${
                    row.eligible
                      ? "cursor-pointer border-[var(--border)] bg-[var(--surface-soft)]"
                      : "cursor-not-allowed border-[var(--border)] opacity-50"
                  }`}
                >
                  <span className="flex items-center gap-3">
                    <input
                      type="checkbox"
                      checked={selected.includes(row.ticketId)}
                      disabled={!row.eligible}
                      onChange={() => toggle(row.ticketId)}
                      aria-label={`Cancel seat ${row.seatNumber}`}
                    />
                    <span>
                      <span className="block text-sm font-medium text-[var(--text-primary)]">
                        Seat {row.seatNumber}
                      </span>
                      <span className="block text-[11px] text-[var(--text-muted)]">
                        {row.eligible ? inr(row.allocatedAmountPaise) : row.ineligibleReason}
                      </span>
                    </span>
                  </span>
                  {row.eligible && (
                    <span className="text-sm font-semibold text-[var(--brand)]">
                      −{inr(row.refundAmountPaise)}
                    </span>
                  )}
                </label>
              ))}
            </div>

            <div className="mt-5 space-y-2 rounded-xl border border-[var(--border)] bg-[var(--surface-soft)] p-4 text-sm">
              <div className="flex justify-between text-[var(--text-secondary)]">
                <span>Eligible ticket amount</span>
                <span>{inr(previewSelected.reduce((sum, row) => sum + row.allocatedAmountPaise, 0))}</span>
              </div>
              <div className="flex justify-between text-[var(--text-secondary)]">
                <span>Cancellation deduction (10%)</span>
                <span>{inr(previewSelected.reduce((sum, row) => sum + row.deductionAmountPaise, 0))}</span>
              </div>
              <div className="flex justify-between font-semibold text-[var(--text-primary)]">
                <span>Expected refund</span>
                <span className="text-[var(--brand)]">
                  {inr(previewSelected.reduce((sum, row) => sum + row.refundAmountPaise, 0))}
                </span>
              </div>
              <p className="pt-1 text-[11px] text-[var(--text-muted)]">
                Refund destination: {previewQuery.data.refundDestination}
              </p>
            </div>

            {!confirmed ? (
              <button
                type="button"
                onClick={() => setConfirmed(true)}
                disabled={!selected.length}
                className="mt-5 w-full rounded-xl bg-[var(--brand)] py-3 text-sm font-semibold text-[#031015] disabled:opacity-50"
              >
                Review cancellation
              </button>
            ) : (
              <div className="mt-5 space-y-3">
                <p className="text-xs text-[var(--warning)]">
                  This will cancel the selected tickets and request a refund. Continue?
                </p>
                <div className="flex gap-3">
                  <button
                    type="button"
                    onClick={() => setConfirmed(false)}
                    className="flex-1 rounded-xl border border-[var(--border)] py-3 text-sm text-[var(--text-secondary)]"
                  >
                    Back
                  </button>
                  <button
                    type="button"
                    onClick={() => cancelMutation.mutate()}
                    disabled={cancelMutation.isPending || !selected.length}
                    className="flex flex-1 items-center justify-center gap-2 rounded-xl bg-[var(--brand)] py-3 text-sm font-semibold text-[#031015] disabled:opacity-50"
                  >
                    {cancelMutation.isPending && <Loader2 size={15} className="animate-spin" />}
                    Confirm cancellation
                  </button>
                </div>
              </div>
            )}
          </>
        )}

        {displayRefund && (
          <div className="mt-6 rounded-xl border border-[var(--success)]/30 bg-[var(--success)]/5 p-4">
            <p className="flex items-center gap-2 text-sm font-semibold text-[var(--text-primary)]">
              <CheckCircle2 size={16} className="text-[var(--success)]" />
              Cancellation request submitted
            </p>
            <p className="mt-2 text-xs text-[var(--text-secondary)]">
              Refund status: {displayRefund.refundStatus}. Expected refund: {inr(displayRefund.refundAmountPaise)}.
            </p>
            {displayRefund.razorpayRefundId && (
              <p className="mt-1 text-[11px] text-[var(--text-muted)]">
                Reference: {displayRefund.razorpayRefundId}
              </p>
            )}
            {displayRefund.refundStatus !== "PROCESSED" && (
              <p className="mt-2 text-[11px] text-[var(--text-muted)]">
                Refunds remain pending until the payment provider confirms them.
              </p>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
