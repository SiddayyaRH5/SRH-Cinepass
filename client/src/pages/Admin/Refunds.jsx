import React from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { RefreshCcw, Search } from "lucide-react";
import toast from "react-hot-toast";

import { useDebouncedValue } from "../../hooks/useDebouncedValue";
import { getAdminRefunds, reconcileAdminRefund } from "../../lib/supportApi";

const inr = (paise) =>
  `₹${(Number(paise || 0) / 100).toLocaleString("en-IN", {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;

export default function AdminRefunds() {
  const queryClient = useQueryClient();
  const [status, setStatus] = React.useState("");
  const [search, setSearch] = React.useState("");
  const debouncedSearch = useDebouncedValue(search, 300);

  const refundsQuery = useQuery({
    queryKey: ["admin", "refunds", status],
    queryFn: () => getAdminRefunds(status),
  });

  const reconcileMutation = useMutation({
    mutationFn: (id) => reconcileAdminRefund(id),
    onSuccess: (result) => {
      if (result?.verified) {
        toast.success("Provider status verified");
      } else {
        toast.error("Provider has not confirmed this refund yet");
      }
      queryClient.invalidateQueries({ queryKey: ["admin", "refunds"] });
    },
    onError: (error) => toast.error(error.message || "Reconciliation failed"),
  });

  const rows = React.useMemo(() => {
    const needle = debouncedSearch.trim().toLowerCase();
    return (refundsQuery.data || []).filter((refund) => {
      if (!needle) return true;
      return String(refund.bookingId).includes(needle)
        || String(refund.razorpayRefundId || "").toLowerCase().includes(needle)
        || String(refund.id).includes(needle);
    });
  }, [refundsQuery.data, debouncedSearch]);

  return (
    <main className="min-h-screen bg-[var(--page)] px-5 pb-20 pt-6 text-[var(--text-primary)] sm:px-8">
      <div className="mb-7 flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="text-[11px] font-semibold uppercase tracking-[.2em] text-[var(--brand)]">
            Support operations
          </p>
          <h1 className="mt-1 text-3xl font-semibold">Refund reconciliation</h1>
          <p className="mt-2 text-sm text-[var(--text-muted)]">
            View provider-verified refund states. Amounts cannot be edited here.
          </p>
        </div>
        <select
          aria-label="Filter refund status"
          value={status}
          onChange={(event) => setStatus(event.target.value)}
          className="rounded-xl border border-[var(--border)] bg-[var(--surface)] px-4 py-2.5 text-sm text-[var(--text-primary)]"
        >
          <option value="">All statuses</option>
          <option value="REQUESTED">Requested</option>
          <option value="PROCESSING">Processing</option>
          <option value="PENDING">Pending</option>
          <option value="PROCESSED">Processed</option>
          <option value="FAILED">Failed</option>
        </select>
      </div>

      <div className="mb-5 flex items-center gap-2 rounded-xl border border-[var(--border)] bg-[var(--surface)] px-4 py-3">
        <Search size={16} className="text-[var(--text-muted)]" />
        <input
          aria-label="Search refunds"
          value={search}
          onChange={(event) => setSearch(event.target.value)}
          placeholder="Search booking or Razorpay refund ID"
          className="w-full bg-transparent text-sm text-[var(--text-primary)] outline-none placeholder:text-[var(--text-muted)]"
        />
      </div>

      {refundsQuery.isLoading && <p className="text-sm text-[var(--text-secondary)]">Loading refunds…</p>}
      {refundsQuery.isError && (
        <div
          role="alert"
          className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-rose-500/30 bg-rose-500/10 px-4 py-3 text-sm text-rose-200"
        >
          <span>{refundsQuery.error?.message || "Could not load refunds"}</span>
          <button
            type="button"
            onClick={() => refundsQuery.refetch()}
            className="inline-flex items-center gap-1.5 rounded-lg border border-rose-300/30 px-3 py-1 text-xs font-semibold transition hover:bg-rose-400/15"
          >
            <RefreshCcw size={13} aria-hidden="true" />
            Retry
          </button>
        </div>
      )}

      {refundsQuery.isSuccess && rows.length === 0 && (
        <p className="rounded-xl border border-[var(--border)] bg-[var(--surface)] p-6 text-sm text-[var(--text-muted)]">
          No refund records found.
        </p>
      )}

      {rows.length > 0 && (
        <div className="overflow-x-auto rounded-2xl border border-[var(--border)] bg-[var(--surface)]">
          <table className="w-full min-w-[760px] text-left text-sm">
            <thead className="border-b border-[var(--border)] text-xs uppercase tracking-wider text-[var(--text-muted)]">
              <tr>
                <th className="px-4 py-3">Refund</th>
                <th className="px-4 py-3">Booking</th>
                <th className="px-4 py-3">Amount</th>
                <th className="px-4 py-3">Status</th>
                <th className="px-4 py-3">Razorpay ID</th>
                <th className="px-4 py-3">Action</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((refund) => (
                <tr key={refund.id} className="border-b border-[var(--border)] last:border-0">
                  <td className="px-4 py-3">#{refund.id}</td>
                  <td className="px-4 py-3">#{refund.bookingId}</td>
                  <td className="px-4 py-3 font-semibold">{inr(refund.refundAmountPaise)}</td>
                  <td className="px-4 py-3">{refund.status}</td>
                  <td className="px-4 py-3 font-mono text-xs">{refund.razorpayRefundId || "—"}</td>
                  <td className="px-4 py-3">
                    <button
                      type="button"
                      disabled={!refund.razorpayRefundId || reconcileMutation.isPending}
                      onClick={() => reconcileMutation.mutate(refund.id)}
                      className="inline-flex items-center gap-2 rounded-full border border-[var(--border)] px-3 py-1.5 text-xs text-[var(--brand)] disabled:opacity-40"
                    >
                      <RefreshCcw size={13} /> Reconcile
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </main>
  );
}
