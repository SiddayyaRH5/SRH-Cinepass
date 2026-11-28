package com.srh.cinepass.service;

import java.util.List;

public interface RazorpayRefundGateway {

    /**
     * Creates a refund with a documented provider-side idempotency key.
     * The same internal reference must be used on every retry of one refund.
     */
    RefundCreationResult createRefund(
            String paymentId, long amountPaise, String currency, String internalReference);

    String fetchRefundStatus(String refundId);

    /** Documented lookup used to recover a refund whose ID was never persisted. */
    List<ProviderRefund> findRefundsForPayment(String paymentId);

    /** Definite 4xx provider rejection; never mixed up with a timeout. */
    class ProviderRejectionException extends RuntimeException {
        public ProviderRejectionException(String message) {
            super(message);
        }
    }

    record RefundCreationResult(
            String refundId,
            String status,
            long amountPaise,
            String currency,
            String paymentId,
            String providerResponse) { }

    record ProviderRefund(
            String refundId,
            String status,
            long amountPaise,
            String currency,
            String paymentId,
            String receipt,
            String internalReference) { }
}
