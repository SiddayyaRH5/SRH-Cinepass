package com.srh.cinepass;

import com.srh.cinepass.entity.RazorpayWebhookEvent;
import com.srh.cinepass.entity.RewardTransaction;
import com.srh.cinepass.entity.TicketAdmission;
import com.srh.cinepass.repository.RazorpayWebhookEventRepository;
import com.srh.cinepass.repository.RewardTransactionRepository;
import com.srh.cinepass.repository.TicketAdmissionRepository;
import com.srh.cinepass.service.RewardService;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * H2-only schema constraint checks. These verify the JPA-mapped unique keys,
 * NOT MySQL migration execution — see the Phase 30E report for the BLOCKED
 * MySQL 8.4 runtime validation status.
 */
class Phase30ESchemaTests extends TicketTestSupport {

    @Autowired private TicketAdmissionRepository admissionRepository;
    @Autowired private RazorpayWebhookEventRepository webhookEventRepository;
    @Autowired private RewardTransactionRepository rewardTransactionRepository;
    @Autowired private RewardService rewardService;

    @Test
    void ticketAdmissionKeysAreUnique() {
        TicketAdmission first = admission("ADM-1", "req-1");
        admissionRepository.saveAndFlush(first);

        assertThatThrownBy(() -> admissionRepository.saveAndFlush(admission("ADM-1", "req-2")))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> admissionRepository.saveAndFlush(admission("ADM-2", "req-1")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void webhookEventIdsAreUnique() {
        webhookEventRepository.saveAndFlush(event("evt-schema-1"));
        assertThatThrownBy(() -> webhookEventRepository.saveAndFlush(event("evt-schema-1")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void applicationGuardPreventsTwoRedemptionsForOneBooking() {
        var customer = createUser("Schema Redemption Customer", "USER");
        var account = rewardService.getOrCreateAccount(customer.getId());
        account.setAvailablePoints(200);
        rewardAccountRepository.saveAndFlush(account);
        var show = createShow(createMovie("Schema Movie"), LocalDateTime.now(testClock).plusDays(1));
        var booking = createBooking(customer, show, "PENDING", "PENDING");

        rewardService.reservePoints(customer.getId(), 100, booking.getId(), "schema-reserve-1");

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                rewardService.reservePoints(customer.getId(), 100, booking.getId(), "schema-reserve-2"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already reserved");
    }

    @Test
    void rewardLedgerIdempotencyKeysAreUnique() {
        rewardTransactionRepository.saveAndFlush(ledger("LEDGER-SCHEMA-1"));
        assertThatThrownBy(() -> rewardTransactionRepository.saveAndFlush(ledger("LEDGER-SCHEMA-1")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private TicketAdmission admission(String key, String requestId) {
        TicketAdmission admission = new TicketAdmission();
        admission.setBookingId(1L);
        admission.setTicketId(1L);
        admission.setSeatNumber("C1");
        admission.setShowId(1L);
        admission.setAdmissionKey(key);
        admission.setRequestId(requestId);
        admission.setAdmittedAt(LocalDateTime.now(testClock));
        admission.setAdmittedByUserId(1L);
        return admission;
    }

    private RazorpayWebhookEvent event(String eventId) {
        RazorpayWebhookEvent event = new RazorpayWebhookEvent();
        event.setEventId(eventId);
        event.setEventType("payment.captured");
        event.setStatus("PROCESSING");
        event.setReceivedAt(LocalDateTime.now(testClock));
        return event;
    }

    private RewardTransaction ledger(String key) {
        RewardTransaction tx = new RewardTransaction();
        tx.setUserId(1L);
        tx.setType("EARN");
        tx.setPoints(1);
        tx.setBalanceAfter(1);
        tx.setIdempotencyKey(key);
        tx.setCreatedAt(LocalDateTime.now(testClock));
        return tx;
    }
}
