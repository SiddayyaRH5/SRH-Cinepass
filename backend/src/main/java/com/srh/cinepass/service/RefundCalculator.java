package com.srh.cinepass.service;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Approved 90% refund policy, calculated in integer paise with exact arithmetic.
 *
 * <p>Rounding policy (Phase 30B):</p>
 * <ol>
 *   <li>The booking-level refundable ceiling is computed ONCE from the captured
 *       amount: 90% rounded HALF_UP, capped at {@code captured - 1} paise so a
 *       sub-rupee booking can never produce a 100% refund. At least one paise is
 *       always retained as the cancellation deduction.</li>
 *   <li>The ceiling is distributed across seats using the largest-remainder
 *       method with a deterministic tie-break (seat order). The distributed
 *       amounts therefore sum EXACTLY to the booking ceiling.</li>
 *   <li>Each cancellation refunds only the amount pre-allocated to its seat, so
 *       one full cancellation and any sequence of partial cancellations always
 *       produce the same total.</li>
 * </ol>
 */
@Service
public class RefundCalculator {

    private static final BigDecimal REFUND_RATE = new BigDecimal("0.90");

    /** Generic HALF_UP 90% helper. Prefer {@link #refundableCeilingPaise(long)} for bookings. */
    public long refundPaise(long eligibleAmountPaise) {
        if (eligibleAmountPaise <= 0) {
            return 0;
        }

        return BigDecimal.valueOf(eligibleAmountPaise)
                .multiply(REFUND_RATE)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    public long deductionPaise(long eligibleAmountPaise) {
        if (eligibleAmountPaise <= 0) {
            return 0;
        }
        return eligibleAmountPaise - refundPaise(eligibleAmountPaise);
    }

    /**
     * Booking-level maximum refund. The 10% deduction is never rounding away to
     * zero: for a 1 paise captured amount the ceiling is 0 paise.
     */
    public long refundableCeilingPaise(long capturedAmountPaise) {
        if (capturedAmountPaise <= 0) {
            return 0;
        }
        return Math.min(refundPaise(capturedAmountPaise), capturedAmountPaise - 1);
    }

    /**
     * Distributes the booking ceiling across seat allocations without losing or
     * creating paise. Results are returned in the same order as {@code amounts}.
     */
    public List<Long> allocateRefundPaise(List<Long> amounts, long capturedAmountPaise) {
        List<Long> result = amounts == null
                ? List.of()
                : new ArrayList<>(Collections.nCopies(amounts.size(), 0L));

        long ceiling = refundableCeilingPaise(capturedAmountPaise);
        if (amounts == null || amounts.isEmpty() || ceiling <= 0 || capturedAmountPaise <= 0) {
            return result;
        }

        int size = amounts.size();
        long[] quotients = new long[size];
        BigInteger[] remainders = new BigInteger[size];

        BigInteger cap = BigInteger.valueOf(ceiling);
        BigInteger total = BigInteger.valueOf(capturedAmountPaise);
        long allocated = 0;

        for (int i = 0; i < size; i++) {
            long amount = Math.max(0L, amounts.get(i) == null ? 0L : amounts.get(i));
            BigInteger numerator = cap.multiply(BigInteger.valueOf(amount));
            quotients[i] = numerator.divide(total).longValueExact();
            remainders[i] = numerator.mod(total);
            allocated += quotients[i];
        }

        long leftover = ceiling - allocated;
        List<Integer> order = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            order.add(i);
        }
        // Deterministic ordering: largest remainder first, then original seat order.
        order.sort((a, b) -> {
            int byRemainder = remainders[b].compareTo(remainders[a]);
            return byRemainder != 0 ? byRemainder : Integer.compare(a, b);
        });

        for (int i = 0; i < leftover && i < order.size(); i++) {
            int index = order.get(i);
            quotients[index] = quotients[index] + 1;
        }

        for (int i = 0; i < size; i++) {
            long amount = Math.max(0L, amounts.get(i) == null ? 0L : amounts.get(i));
            result.set(i, Math.min(quotients[i], amount));
        }
        return result;
    }
}
