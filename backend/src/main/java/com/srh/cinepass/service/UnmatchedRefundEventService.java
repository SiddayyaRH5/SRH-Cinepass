package com.srh.cinepass.service;

import com.srh.cinepass.entity.BookingRefund;
import com.srh.cinepass.entity.RefundStatus;
import com.srh.cinepass.entity.UnmatchedRefundEvent;
import com.srh.cinepass.repository.UnmatchedRefundEventRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Durable holding queue for genuine provider refund events whose local refund
 * record has not yet been assigned a provider refund ID. Events are replayed
 * once the ID is persisted, with full amount/currency/payment validation.
 */
@Service
public class UnmatchedRefundEventService {

    private static final Logger log = LoggerFactory.getLogger(UnmatchedRefundEventService.class);

    private final UnmatchedRefundEventRepository repository;
    private final RefundStateService stateService;

    public UnmatchedRefundEventService(
            UnmatchedRefundEventRepository repository, RefundStateService stateService) {
        this.repository = repository;
        this.stateService = stateService;
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public void store(
            String eventId, String providerRefundId, String paymentId, Long amountPaise,
            String currency, String status, String payload) {

        if (repository.findByEventId(eventId).isPresent()) {
            return;
        }
        UnmatchedRefundEvent event = new UnmatchedRefundEvent();
        event.setEventId(eventId);
        event.setProviderRefundId(providerRefundId);
        event.setPaymentId(paymentId);
        event.setAmountPaise(amountPaise);
        event.setCurrency(currency);
        event.setEventStatus(status);
        event.setPayload(truncate(payload));
        repository.saveAndFlush(event);
        log.info("Queued unmatched refund event {} for provider refund {}", eventId, providerRefundId);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public int replayForRefund(BookingRefund refund) {
        if (refund.getRazorpayRefundId() == null) {
            return 0;
        }
        List<UnmatchedRefundEvent> pending =
                repository.findAllByProviderRefundIdAndResolvedFalse(refund.getRazorpayRefundId());
        int applied = 0;

        for (UnmatchedRefundEvent event : pending) {
            if (!matches(refund, event)) {
                log.warn("Queued refund event {} discarded: amount/currency/payment mismatch", event.getEventId());
                event.setResolved(true);
                repository.save(event);
                continue;
            }

            boolean changed;
            if ("processed".equalsIgnoreCase(event.getEventStatus())) {
                changed = stateService.markProcessed(refund.getId(), event.getPayload());
            } else if ("failed".equalsIgnoreCase(event.getEventStatus())) {
                changed = stateService.markFailed(refund.getId(), "Provider reported refund as failed");
            } else {
                changed = false;
            }

            event.setResolved(true);
            repository.save(event);
            if (changed) applied++;
        }
        return applied;
    }

    private boolean matches(BookingRefund refund, UnmatchedRefundEvent event) {
        if (event.getAmountPaise() != null && event.getAmountPaise() != refund.getRefundAmountPaise()) {
            return false;
        }
        if (event.getCurrency() != null && !"INR".equalsIgnoreCase(event.getCurrency())) {
            return false;
        }
        return event.getPaymentId() == null
                || event.getPaymentId().equals(refund.getRazorpayPaymentId());
    }

    private String truncate(String value) {
        if (value == null) return null;
        return value.length() > 1000 ? value.substring(0, 1000) : value;
    }
}
