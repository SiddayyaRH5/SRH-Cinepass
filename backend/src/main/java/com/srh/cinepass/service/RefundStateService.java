package com.srh.cinepass.service;

import com.srh.cinepass.entity.BookingRefund;
import com.srh.cinepass.entity.RefundStatus;
import com.srh.cinepass.repository.BookingRefundRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Set;

/** Refund state transitions, isolated from external provider calls. */
@Service
public class RefundStateService {

    private static final Logger log = LoggerFactory.getLogger(RefundStateService.class);
    private static final int STATE_TRANSITION_TIMEOUT_SECONDS = 10;

    private final BookingRefundRepository refundRepository;
    private final Clock clock;

    public RefundStateService(BookingRefundRepository refundRepository, Clock clock) {
        this.refundRepository = refundRepository;
        this.clock = clock;
    }

    @Transactional(
            propagation = Propagation.REQUIRES_NEW,
            isolation = Isolation.REPEATABLE_READ,
            timeout = STATE_TRANSITION_TIMEOUT_SECONDS,
            rollbackFor = Exception.class)
    public RefundClaim claim(Long refundId) {
        BookingRefund refund = refundRepository.findByIdForUpdate(refundId)
                .orElse(null);
        if (refund == null) {
            return null;
        }

        if (!RefundStatus.REQUESTED.name().equals(refund.getStatus())) {
            log.info("Refund claim skipped: refund {} is in state {}", refundId, refund.getStatus());
            return null;
        }

        refund.setStatus(RefundStatus.PROCESSING.name());
        refund.setAttemptCount(refund.getAttemptCount() + 1);
        refund.setLastAttemptAt(LocalDateTime.now(clock));
        refund.setFailureReason(null);
        refundRepository.saveAndFlush(refund);

        return new RefundClaim(
                refund.getRazorpayPaymentId(),
                refund.getRefundAmountPaise(),
                refund.getAllocationKey());
    }

    /** PROVIDER ACCEPTED — verified response with a refund ID. */
    @Transactional(
            propagation = Propagation.REQUIRES_NEW,
            isolation = Isolation.REPEATABLE_READ,
            timeout = STATE_TRANSITION_TIMEOUT_SECONDS,
            rollbackFor = Exception.class)
    public boolean markPending(Long refundId, String providerRefundId, String response) {
        if (providerRefundId == null || providerRefundId.isBlank()) {
            return false;
        }
        return transition(
                refundId,
                Set.of(RefundStatus.REQUESTED, RefundStatus.PROCESSING, RefundStatus.MANUAL_REVIEW),
                RefundStatus.PENDING,
                refund -> {
                    refund.setRazorpayRefundId(providerRefundId);
                    refund.setProviderResponse(truncate(response));
                    refund.setFailureReason(null);
                });
    }

    /** DEFINITE provider rejection only (not a timeout). */
    @Transactional(
            propagation = Propagation.REQUIRES_NEW,
            isolation = Isolation.REPEATABLE_READ,
            timeout = STATE_TRANSITION_TIMEOUT_SECONDS,
            rollbackFor = Exception.class)
    public boolean markFailed(Long refundId, String reason) {
        return transition(
                refundId,
                Set.of(RefundStatus.REQUESTED, RefundStatus.PROCESSING,
                        RefundStatus.PENDING, RefundStatus.MANUAL_REVIEW),
                RefundStatus.FAILED,
                refund -> refund.setFailureReason(sanitize(reason)));
    }

    /** AMBIGUOUS outcome — never auto-retried as a new provider refund. */
    @Transactional(
            propagation = Propagation.REQUIRES_NEW,
            isolation = Isolation.REPEATABLE_READ,
            timeout = STATE_TRANSITION_TIMEOUT_SECONDS,
            rollbackFor = Exception.class)
    public boolean markManualReview(Long refundId, String reason) {
        return transition(
                refundId,
                Set.of(RefundStatus.REQUESTED, RefundStatus.PROCESSING, RefundStatus.PENDING),
                RefundStatus.MANUAL_REVIEW,
                refund -> refund.setFailureReason(sanitize(reason)));
    }

    /** Verified provider confirmation via signed webhook or provider fetch. */
    @Transactional(
            propagation = Propagation.REQUIRES_NEW,
            isolation = Isolation.REPEATABLE_READ,
            timeout = STATE_TRANSITION_TIMEOUT_SECONDS,
            rollbackFor = Exception.class)
    public boolean markProcessed(Long refundId, String response) {
        return transition(
                refundId,
                Set.of(RefundStatus.REQUESTED, RefundStatus.PROCESSING,
                        RefundStatus.PENDING, RefundStatus.MANUAL_REVIEW),
                RefundStatus.PROCESSED,
                refund -> {
                    refund.setProcessedAt(LocalDateTime.now(clock));
                    refund.setProviderResponse(truncate(response));
                    refund.setFailureReason(null);
                });
    }

    /** Recovery attaches a provider ID discovered by payment-level lookup. */
    @Transactional(
            propagation = Propagation.REQUIRES_NEW,
            isolation = Isolation.REPEATABLE_READ,
            timeout = STATE_TRANSITION_TIMEOUT_SECONDS,
            rollbackFor = Exception.class)
    public boolean attachProviderRefundId(Long refundId, String providerRefundId, String response) {
        if (providerRefundId == null || providerRefundId.isBlank()) {
            return false;
        }
        return transition(
                refundId,
                Set.of(RefundStatus.REQUESTED, RefundStatus.PROCESSING, RefundStatus.MANUAL_REVIEW),
                RefundStatus.PENDING,
                refund -> {
                    refund.setRazorpayRefundId(providerRefundId);
                    refund.setProviderResponse(truncate(response));
                    refund.setFailureReason(null);
                });
    }

    private boolean transition(
            Long refundId,
            Set<RefundStatus> allowedFrom,
            RefundStatus target,
            java.util.function.Consumer<BookingRefund> mutation) {

        BookingRefund refund = refundRepository.findByIdForUpdate(refundId).orElse(null);
        if (refund == null) {
            log.warn("Refund transition rejected: refund {} not found", refundId);
            return false;
        }

        RefundStatus current;
        try {
            current = RefundStatus.valueOf(refund.getStatus());
        } catch (IllegalArgumentException unknown) {
            log.warn("Refund transition rejected: refund {} has unknown state {}", refundId, refund.getStatus());
            return false;
        }

        if (current == target) {
            // Idempotent replay: PROCESSED stays PROCESSED and has no side effects.
            return false;
        }
        if (!allowedFrom.contains(current)) {
            log.info("Refund transition rejected: refund {} {} -> {}", refundId, current, target);
            return false;
        }

        mutation.accept(refund);
        refund.setStatus(target.name());
        refund.setUpdatedAt(LocalDateTime.now(clock));
        refundRepository.saveAndFlush(refund);
        log.info("Refund transition: refund {} {} -> {}", refundId, current, target);
        return true;
    }

    /** Provider exception text is untrusted; never surface it verbatim to clients. */
    public static String sanitize(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        String value = message.replaceAll("[\\r\\n\\t]+", " ").trim();
        value = value.replaceAll("(?i)(authorization|bearer|api[_-]?key|secret)[^=:;]{0,20}[=:;]\\s*\\S+", "[redacted]");
        return value.length() > 300 ? value.substring(0, 300) : value;
    }

    private String truncate(String value) {
        if (value == null) return null;
        return value.length() > 500 ? value.substring(0, 500) : value;
    }

    public record RefundClaim(
            String paymentId,
            long amountPaise,
            String internalReference) { }
}
