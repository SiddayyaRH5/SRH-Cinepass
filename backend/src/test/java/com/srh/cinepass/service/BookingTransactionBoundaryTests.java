package com.srh.cinepass.service;

import com.srh.cinepass.dto.BookingRequest;
import com.srh.cinepass.dto.CancelBookingRequest;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.BookingRefund;
import com.srh.cinepass.entity.Seat;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.repository.BookingRepository;
import com.srh.cinepass.repository.RazorpayWebhookEventRepository;
import com.srh.cinepass.repository.SeatRepository;
import com.srh.cinepass.repository.ShowRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingTransactionBoundaryTests {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-26T12:00:00Z");

    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private ShowRepository showRepository;
    @Mock
    private SeatRepository seatRepository;
    @Mock
    private TicketService ticketService;
    @Mock
    private ShowAvailabilityPolicy showAvailabilityPolicy;
    @Mock
    private RewardService rewardService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private RazorpayWebhookEventRepository webhookEventRepository;

    private Clock clock;
    private BookingService bookingService;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
        bookingService = new BookingService(
                bookingRepository,
                showRepository,
                seatRepository,
                ticketService,
                showAvailabilityPolicy,
                clock,
                rewardService,
                eventPublisher);
    }

    @Test
    void checkoutMethodsDeclareRepeatableReadIsolationAndBoundedTimeouts() throws Exception {
        Method create = BookingService.class.getMethod("createPendingBooking", BookingRequest.class);
        Method attach = BookingService.class.getMethod("attachRazorpayOrder", Long.class, String.class);
        Method cancel = BookingService.class.getMethod("cancelPendingBooking", Long.class);
        Method byOrder = BookingService.class.getMethod("getBookingByOrderId", String.class);

        for (Method mutating : List.of(create, attach, cancel)) {
            Transactional tx = mutating.getAnnotation(Transactional.class);
            assertThat(tx).isNotNull();
            assertThat(tx.isolation()).isEqualTo(Isolation.REPEATABLE_READ);
            assertThat(tx.timeout()).isGreaterThan(0).isLessThanOrEqualTo(30);
            assertThat(tx.rollbackFor()).containsExactly(Exception.class);
        }

        Transactional readTx = byOrder.getAnnotation(Transactional.class);
        assertThat(readTx).isNotNull();
        assertThat(readTx.readOnly()).isTrue();
        assertThat(readTx.isolation()).isEqualTo(Isolation.REPEATABLE_READ);
    }

    @Test
    void financialServicesDeclareRepeatableReadIsolation() throws Exception {
        Method cancelBooking = CancellationService.class.getMethod(
                "cancel", Long.class, String.class, CancelBookingRequest.class, String.class);
        Transactional cancelTx = cancelBooking.getAnnotation(Transactional.class);
        assertThat(cancelTx).isNotNull();
        assertThat(cancelTx.isolation()).isEqualTo(Isolation.REPEATABLE_READ);
        assertThat(cancelTx.timeout()).isEqualTo(15);
        assertThat(cancelTx.rollbackFor()).containsExactly(Exception.class);

        for (Method readMethod : List.of(
                CancellationService.class.getMethod("preview", Long.class, String.class, List.class),
                CancellationService.class.getMethod("refundView", Long.class, String.class))) {
            Transactional tx = readMethod.getAnnotation(Transactional.class);
            assertThat(tx).isNotNull();
            assertThat(tx.readOnly()).isTrue();
            assertThat(tx.isolation()).isEqualTo(Isolation.REPEATABLE_READ);
        }

        for (Method refundTxMethod : List.of(
                RefundStateService.class.getMethod("claim", Long.class),
                RefundStateService.class.getMethod("markPending", Long.class, String.class, String.class),
                RefundStateService.class.getMethod("markFailed", Long.class, String.class),
                RefundStateService.class.getMethod("markManualReview", Long.class, String.class),
                RefundStateService.class.getMethod("markProcessed", Long.class, String.class),
                RefundStateService.class.getMethod("attachProviderRefundId", Long.class, String.class, String.class))) {
            Transactional tx = refundTxMethod.getAnnotation(Transactional.class);
            assertThat(tx).isNotNull();
            assertThat(tx.propagation()).isEqualTo(Propagation.REQUIRES_NEW);
            assertThat(tx.isolation()).isEqualTo(Isolation.REPEATABLE_READ);
            assertThat(tx.timeout()).isEqualTo(10);
            assertThat(tx.rollbackFor()).containsExactly(Exception.class);
        }

        for (Method ticketTxMethod : List.of(
                TicketService.class.getMethod("issueForConfirmedBooking", Booking.class),
                TicketService.class.getMethod("allocatePaymentAndSeats", Long.class, long.class, List.class),
                TicketService.class.getMethod("cancelTicketsForBooking", Long.class),
                UnmatchedRefundEventService.class.getMethod(
                        "store", String.class, String.class, String.class, Long.class,
                        String.class, String.class, String.class),
                UnmatchedRefundEventService.class.getMethod("replayForRefund", BookingRefund.class))) {
            Transactional tx = ticketTxMethod.getAnnotation(Transactional.class);
            assertThat(tx).isNotNull();
            assertThat(tx.isolation()).isEqualTo(Isolation.REPEATABLE_READ);
            assertThat(tx.rollbackFor()).containsExactly(Exception.class);
        }

        Method admitSeat = TicketVerificationService.class.getMethod(
                "admitSeat", String.class, String.class, String.class, User.class);
        Transactional admitTx = admitSeat.getAnnotation(Transactional.class);
        assertThat(admitTx).isNotNull();
        assertThat(admitTx.isolation()).isEqualTo(Isolation.REPEATABLE_READ);
        assertThat(admitTx.timeout()).isEqualTo(10);
        assertThat(admitTx.rollbackFor()).containsExactly(Exception.class);

        for (Method rewardTxMethod : List.of(
                RewardService.class.getMethod("getOrCreateAccountForUpdate", Long.class),
                RewardService.class.getMethod("creditPointsForBooking", Booking.class),
                RewardService.class.getMethod("reversePointsForBooking", Long.class),
                RewardService.class.getMethod("reservePoints", Long.class, int.class, Long.class, String.class),
                RewardService.class.getMethod("consumeReservedPoints", Long.class),
                RewardService.class.getMethod("releaseReservedPoints", Long.class),
                RewardService.class.getMethod("redeemCoupon", Long.class, String.class, String.class),
                RewardService.class.getMethod("reserveCoupon", Long.class, String.class, double.class),
                RewardService.class.getMethod("releaseCoupon", String.class),
                RewardService.class.getMethod("releaseExpiredBookingRewards"),
                RewardService.class.getMethod("releaseExpiredReservations"),
                RewardService.class.getMethod("applyPointsToBooking", Long.class, int.class, Long.class, String.class),
                RewardService.class.getMethod(
                        "reverseEarnedPointsForTickets", Long.class, int.class, int.class, String.class),
                RewardService.class.getMethod(
                        "restoreRedeemedPointsForTickets", Long.class, int.class, int.class, String.class),
                RewardService.class.getMethod("restoreCouponForFullCancellation", Long.class, String.class))) {
            Transactional tx = rewardTxMethod.getAnnotation(Transactional.class);
            assertThat(tx).isNotNull();
            assertThat(tx.isolation()).isEqualTo(Isolation.REPEATABLE_READ);
            assertThat(tx.rollbackFor()).containsExactly(Exception.class);
        }

        RazorpayWebhookEventStore webhookStore = new RazorpayWebhookEventStore(
                webhookEventRepository, new RecordingTransactionManager(), clock);
        TransactionTemplate template =
                (TransactionTemplate) ReflectionTestUtils.getField(webhookStore, "requiresNew");
        assertThat(template).isNotNull();
        assertThat(template.getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        assertThat(template.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        assertThat(template.getTimeout()).isEqualTo(10);
    }

    @Test
    void attachRazorpayOrderRejectsBlankInputAndIsIdempotentOrFailClosedOnConflicts() {
        assertThatThrownBy(() -> bookingService.attachRazorpayOrder(1L, "   "))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(bookingRepository);

        Booking existing = new Booking();
        existing.setId(55L);
        existing.setStatus("PENDING");
        existing.setRazorpayOrderId("order_same");
        existing.setReservationExpiresAt(LocalDateTime.now(clock).plusMinutes(5));
        when(bookingRepository.findByIdForUpdate(55L)).thenReturn(Optional.of(existing));

        assertThat(bookingService.attachRazorpayOrder(55L, "order_same")).isSameAs(existing);
        assertThatThrownBy(() -> bookingService.attachRazorpayOrder(55L, "order_other"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("different payment order");
    }

    @Test
    void confirmPaidBookingRejectsConflictingPaymentIdAndAllowsSamePaymentIdRetry() {
        Booking confirmed = new Booking();
        confirmed.setId(77L);
        confirmed.setStatus("CONFIRMED");
        confirmed.setPaymentStatus("PAID");
        confirmed.setRazorpayOrderId("order_conf_1");
        confirmed.setRazorpayPaymentId("pay_original");

        when(bookingRepository.findByRazorpayOrderIdForUpdate("order_conf_1"))
                .thenReturn(Optional.of(confirmed));

        assertThatThrownBy(() -> bookingService.confirmPaidBooking("order_conf_1", "pay_different"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("different payment");

        Booking retried = bookingService.confirmPaidBooking("order_conf_1", "pay_original");
        assertThat(retried).isSameAs(confirmed);
        verify(ticketService).issueForConfirmedBooking(confirmed);
    }

    @Test
    void partialSeatConfirmationConflictRollsBackTx1BeforeRecordingManualReviewInTx2() {
        RecordingTransactionManager txManager = new RecordingTransactionManager();
        bookingService.setTransactionManager(txManager);

        Show show = new Show();
        show.setId(9L);

        Booking pending = new Booking();
        pending.setId(88L);
        pending.setShow(show);
        pending.setSeatNumbers(List.of("A1", "A2"));
        pending.setStatus("PENDING");
        pending.setPaymentStatus("PENDING");
        pending.setRazorpayOrderId("order_partial_1");
        pending.setReservationExpiresAt(LocalDateTime.now(clock).plusMinutes(5));

        Seat seat1 = new Seat();
        ReflectionTestUtils.setField(seat1, "id", 101L);
        seat1.setSeatNumber("A1");
        seat1.setShow(show);
        seat1.setReservedByBookingId(88L);
        seat1.setReservedUntil(LocalDateTime.now(clock).plusMinutes(5));

        Seat seat2 = new Seat();
        ReflectionTestUtils.setField(seat2, "id", 102L);
        seat2.setSeatNumber("A2");
        seat2.setShow(show);
        seat2.setReservedByBookingId(88L);
        seat2.setReservedUntil(LocalDateTime.now(clock).plusMinutes(5));

        when(bookingRepository.findByRazorpayOrderIdForUpdate("order_partial_1"))
                .thenReturn(Optional.of(pending));
        when(seatRepository.findSeatIdsByShowIdAndSeatNumbersOrderByIdAsc(9L, List.of("A1", "A2")))
                .thenReturn(List.of(101L, 102L));
        when(seatRepository.findAllByIdInOrderByIdAscForUpdate(List.of(101L, 102L)))
                .thenReturn(List.of(seat1, seat2));
        // Simulate partial update conflict: only 1 of 2 seats updated.
        when(seatRepository.confirmSeatsAtomically(eq(List.of(101L, 102L)), eq(88L), any()))
                .thenReturn(1);
        when(bookingRepository.saveAndFlush(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(seatRepository.saveAllAndFlush(anyList()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Booking result = bookingService.confirmPaidBooking("order_partial_1", "pay_partial_1");

        assertThat(result.getStatus()).isEqualTo(BookingService.STATUS_PAYMENT_REVIEW);
        assertThat(result.getPaymentStatus()).isEqualTo("PAID");
        assertThat(result.getPaymentRecoveryStatus()).isEqualTo(BookingService.RECOVERY_MANUAL_REVIEW);
        assertThat(result.getRazorpayPaymentId()).isEqualTo("pay_partial_1");

        assertThat(txManager.begun.get()).isEqualTo(2);
        assertThat(txManager.rollbacks.get()).isEqualTo(1);
        assertThat(txManager.commits.get()).isEqualTo(1);
        assertThat(txManager.lastIsolation).isEqualTo(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        assertThat(txManager.lastTimeout).isEqualTo(15);
    }

    private static final class RecordingTransactionManager implements PlatformTransactionManager {
        final AtomicInteger begun = new AtomicInteger();
        final AtomicInteger commits = new AtomicInteger();
        final AtomicInteger rollbacks = new AtomicInteger();
        volatile int lastIsolation = -1;
        volatile int lastTimeout = -1;

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            begun.incrementAndGet();
            if (definition != null) {
                lastIsolation = definition.getIsolationLevel();
                lastTimeout = definition.getTimeout();
            }
            return new SimpleTransactionStatus(true);
        }

        @Override
        public void commit(TransactionStatus status) {
            commits.incrementAndGet();
        }

        @Override
        public void rollback(TransactionStatus status) {
            rollbacks.incrementAndGet();
        }
    }
}
