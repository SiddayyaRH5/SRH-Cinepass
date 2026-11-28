package com.srh.cinepass.service;

import com.srh.cinepass.entity.BookingCancellation;
import com.srh.cinepass.entity.BookingCancellationUnit;
import com.srh.cinepass.entity.BookingRefund;
import com.srh.cinepass.entity.CancellationStatus;
import com.srh.cinepass.entity.RefundStatus;
import com.srh.cinepass.repository.BookingCancellationRepository;
import com.srh.cinepass.repository.BookingCancellationUnitRepository;
import com.srh.cinepass.repository.BookingRefundRepository;
import com.srh.cinepass.repository.BookingRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/** Provider dispatch, reconciliation and bounded recovery. External calls never hold a DB transaction. */
@Service
public class RefundDispatchService {

    private static final Logger log = LoggerFactory.getLogger(RefundDispatchService.class);

    private final BookingRefundRepository refundRepository;
    private final BookingCancellationRepository cancellationRepository;
    private final BookingCancellationUnitRepository unitRepository;
    private final BookingRepository bookingRepository;
    private final RefundStateService stateService;
    private final UnmatchedRefundEventService unmatchedEvents;
    private final RazorpayRefundGateway gateway;
    private final Clock clock;

    @Value("${app.refunds.recovery.stale-minutes:15}")
    private long staleMinutes;

    @Value("${app.refunds.recovery.max-per-run:50}")
    private int maxPerRun;

    public RefundDispatchService(
            BookingRefundRepository refundRepository,
            BookingCancellationRepository cancellationRepository,
            BookingCancellationUnitRepository unitRepository,
            BookingRepository bookingRepository,
            RefundStateService stateService,
            UnmatchedRefundEventService unmatchedEvents,
            RazorpayRefundGateway gateway,
            Clock clock) {

        this.refundRepository = refundRepository;
        this.cancellationRepository = cancellationRepository;
        this.unitRepository = unitRepository;
        this.bookingRepository = bookingRepository;
        this.stateService = stateService;
        this.unmatchedEvents = unmatchedEvents;
        this.gateway = gateway;
        this.clock = clock;
    }

    /** Dispatches one already-reserved refund. Retry never creates a new refund row. */
    public void dispatch(Long refundId) {
        RefundStateService.RefundClaim claim = stateService.claim(refundId);
        if (claim == null) {
            log.info("Refund dispatch skipped: refund {} is not in REQUESTED state", refundId);
            return;
        }

        try {
            RazorpayRefundGateway.RefundCreationResult result = gateway.createRefund(
                    claim.paymentId(), claim.amountPaise(), "INR", claim.internalReference());

            if (result == null || result.refundId() == null || result.refundId().isBlank()) {
                stateService.markManualReview(
                        refundId, "Provider did not return a refund reference");
                return;
            }
            if (result.amountPaise() != claim.amountPaise()
                    || !"INR".equalsIgnoreCase(result.currency())
                    || (claim.paymentId() != null
                        && !claim.paymentId().equals(result.paymentId()))) {
                stateService.markManualReview(
                        refundId, "Provider response does not match the reserved refund");
                return;
            }

            // HTTP success is not proof of completion. Webhook/reconciliation is required.
            if (stateService.markPending(refundId, result.refundId(), result.providerResponse())) {
                BookingRefund updated = refundRepository.findById(refundId).orElse(null);
                if (updated != null) {
                    unmatchedEvents.replayForRefund(updated);
                }
            }

        } catch (RazorpayRefundGateway.ProviderRejectionException rejection) {
            stateService.markFailed(refundId, RefundStateService.sanitize(rejection.getMessage()));

        } catch (RuntimeException ambiguous) {
            // Timeouts, 409 and 5xx mean the provider MAY have accepted the refund.
            // Never auto-retry: park in manual review with a stable internal reference.
            stateService.markManualReview(refundId, RefundStateService.sanitize(ambiguous.getMessage()));
        }
    }

    /** Admin-requested reconciliation against verified provider state only. */
    public boolean reconcile(Long refundId) {
        BookingRefund refund = refundRepository.findById(refundId).orElse(null);
        if (refund == null) {
            return false;
        }

        String providerRefundId = refund.getRazorpayRefundId();
        if (providerRefundId == null || providerRefundId.isBlank()) {
            providerRefundId = recoverProviderRefundId(refund);
            if (providerRefundId == null) {
                return false;
            }
        }

        String status;
        try {
            status = gateway.fetchRefundStatus(providerRefundId);
        } catch (RuntimeException fetchFailure) {
            log.warn("Refund fetch failed for refund {}: {}", refundId,
                    RefundStateService.sanitize(fetchFailure.getMessage()));
            return false;
        }
        if (status == null || status.isBlank()) {
            return false;
        }

        if ("processed".equalsIgnoreCase(status)) {
            stateService.markProcessed(refundId, "{\"status\":\"" + status + "\"}");
            updateCancellationAfterVerifiedRefund(refund.getCancellationId());
            return true;
        }
        if ("failed".equalsIgnoreCase(status)) {
            stateService.markFailed(refundId, "Provider reported refund as failed");
        }
        return false;
    }

    /**
     * Bounded recovery for records stuck in PROCESSING/MANUAL_REVIEW after a
     * crash or ambiguous timeout. Uses the documented payment-level refund
     * lookup and only adopts a provider refund with a matching internal reference,
     * amount, currency and payment ID.
     */
    public int recoverStale() {
        List<String> states = List.of(
                RefundStatus.REQUESTED.name(), RefundStatus.PROCESSING.name(),
                RefundStatus.MANUAL_REVIEW.name());
        LocalDateTime cutoff = LocalDateTime.now(clock).minusMinutes(Math.max(1, staleMinutes));
        List<BookingRefund> candidates = refundRepository.findAllByStatuses(states).stream()
                .filter(refund -> refund.getRazorpayRefundId() == null)
                .filter(refund -> refund.getLastAttemptAt() == null
                        || refund.getLastAttemptAt().isBefore(cutoff))
                .limit(Math.max(1, maxPerRun))
                .toList();

        int recovered = 0;
        for (BookingRefund refund : candidates) {
            if (reconcile(refund.getId())) recovered++;
        }
        return recovered;
    }

    private String recoverProviderRefundId(BookingRefund refund) {
        if (refund.getRazorpayPaymentId() == null) {
            return null;
        }
        List<RazorpayRefundGateway.ProviderRefund> found;
        try {
            found = gateway.findRefundsForPayment(refund.getRazorpayPaymentId());
        } catch (RuntimeException lookupFailure) {
            log.warn("Refund lookup failed for booking {}: {}", refund.getBookingId(),
                    RefundStateService.sanitize(lookupFailure.getMessage()));
            return null;
        }

        String expectedReference = refund.getAllocationKey();
        for (RazorpayRefundGateway.ProviderRefund candidate : found) {
            if (candidate.refundId() == null || candidate.refundId().isBlank()) continue;
            if (candidate.amountPaise() != refund.getRefundAmountPaise()) continue;
            if (!"INR".equalsIgnoreCase(candidate.currency())) continue;
            if (refund.getRazorpayPaymentId() != null
                    && !refund.getRazorpayPaymentId().equals(candidate.paymentId())) continue;

            boolean referenceMatches = expectedReference != null
                    && (expectedReference.equals(candidate.receipt())
                    || expectedReference.equals(candidate.internalReference()));
            if (!referenceMatches) continue;

            if (stateService.attachProviderRefundId(
                    refund.getId(), candidate.refundId(), "{\"recovered\":true}")) {
                BookingRefund updated = refundRepository.findById(refund.getId()).orElse(null);
                if (updated != null) unmatchedEvents.replayForRefund(updated);
                return candidate.refundId();
            }
        }
        return null;
    }

    private void updateCancellationAfterVerifiedRefund(Long cancellationId) {
        BookingCancellation cancellation = cancellationRepository.findById(cancellationId).orElse(null);
        if (cancellation == null) return;

        List<BookingRefund> refunds = refundRepository
                .findAllByCancellationIdOrderByIdDesc(cancellationId);
        boolean allProcessed = !refunds.isEmpty() && refunds.stream()
                .allMatch(refund -> RefundStatus.PROCESSED.name().equals(refund.getStatus()));
        if (!allProcessed) return;

        List<BookingCancellationUnit> units = unitRepository.findAllByBookingId(cancellation.getBookingId());
        boolean full = !units.isEmpty() && units.stream()
                .allMatch(unit -> "CANCELLED".equalsIgnoreCase(unit.getStatus()));
        cancellation.setStatus(full
                ? CancellationStatus.FULL.name() : CancellationStatus.PARTIAL.name());
        cancellation.setUpdatedAt(LocalDateTime.now(clock));
        cancellationRepository.save(cancellation);

        bookingRepository.findById(cancellation.getBookingId()).ifPresent(booking -> {
            if (full) booking.setCancellationStatus(CancellationStatus.FULL.name());
            else booking.setCancellationStatus(CancellationStatus.PARTIAL.name());
            bookingRepository.save(booking);
        });
    }
}
