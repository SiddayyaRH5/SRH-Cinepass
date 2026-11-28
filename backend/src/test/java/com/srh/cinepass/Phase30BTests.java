package com.srh.cinepass;

import com.srh.cinepass.dto.CancelBookingRequest;
import com.srh.cinepass.dto.CancellationPreviewView;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.BookingCancellationUnit;
import com.srh.cinepass.entity.BookingRefund;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.RefundStatus;
import com.srh.cinepass.entity.RewardCoupon;
import com.srh.cinepass.entity.RewardRedemption;
import com.srh.cinepass.entity.RewardTransaction;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.UnmatchedRefundEvent;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.exception.CancellationException;
import com.srh.cinepass.repository.BookingCancellationUnitRepository;
import com.srh.cinepass.repository.BookingRefundRepository;
import com.srh.cinepass.repository.BookingRepository;
import com.srh.cinepass.repository.SeatRepository;
import com.srh.cinepass.repository.UnmatchedRefundEventRepository;
import com.srh.cinepass.service.BookingService;
import com.srh.cinepass.service.CancellationService;
import com.srh.cinepass.service.RazorpayRefundGateway;
import com.srh.cinepass.service.RazorpayWebhookProcessor;
import com.srh.cinepass.service.RefundCalculator;
import com.srh.cinepass.service.RefundDispatchService;
import com.srh.cinepass.service.RefundStateService;
import com.srh.cinepass.service.RewardService;
import com.srh.cinepass.service.UnmatchedRefundEventService;
import com.srh.cinepass.support.TicketTestSupport;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class Phase30BTests extends TicketTestSupport {

    private static final LocalDateTime SHOW_TIME = LocalDateTime.of(2026, 11, 25, 18, 0);

    @MockitoBean
    private RazorpayRefundGateway refundGateway;

    @Autowired private CancellationService cancellationService;
    @Autowired private RefundDispatchService refundDispatchService;
    @Autowired private RefundStateService refundStateService;
    @Autowired private RazorpayWebhookProcessor webhookProcessor;
    @Autowired private RefundCalculator calculator;
    @Autowired private BookingService bookingService;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingCancellationUnitRepository unitRepository;
    @Autowired private BookingRefundRepository refundRepository;
    @Autowired private SeatRepository seatRepository;
    @Autowired private UnmatchedRefundEventRepository unmatchedRefundEventRepository;
    @Autowired private UnmatchedRefundEventService unmatchedRefundEventService;
    @Autowired private RewardService rewardService;

    // ---------------------------------------------------------------
    // Fixtures and helpers
    // ---------------------------------------------------------------

    private Booking confirmedBooking(User customer, int seatCount, double totalAmount) {
        testClock.set(LocalDateTime.of(2026, 11, 20, 12, 0));
        Movie movie = createMovie("30B Movie");
        Show show = createShow(movie, SHOW_TIME);

        Booking booking = createBooking(customer, show, "PENDING", "PENDING");
        List<String> seats = new ArrayList<>();
        for (int i = 1; i <= seatCount; i++) seats.add("C" + i);
        booking.setSeatNumbers(seats);
        booking.setNumberOfSeats(seatCount);
        booking.setTotalAmount(totalAmount);
        booking = bookingRepository.saveAndFlush(booking);
        booking.setRazorpayOrderId("order_30b_" + booking.getId());
        booking = bookingRepository.saveAndFlush(booking);
        reserveSeatsForPayment(booking);

        return bookingRepository.findById(bookingService.confirmPaidBooking(
                booking.getRazorpayOrderId(), "pay_30b_" + booking.getId()).getId()).orElseThrow();
    }

    private void stubProvider() {
        AtomicInteger sequence = new AtomicInteger();
        when(refundGateway.createRefund(anyString(), anyLong(), anyString(), anyString()))
                .thenAnswer(invocation -> new RazorpayRefundGateway.RefundCreationResult(
                        "rfnd_30b_" + sequence.incrementAndGet(), "pending",
                        invocation.getArgument(1), "INR", invocation.getArgument(0), "{}"));
    }

    private CancelBookingRequest request(List<Long> ids) {
        CancelBookingRequest request = new CancelBookingRequest();
        request.setTicketIds(ids);
        return request;
    }

    private List<Long> unitIds(Booking booking) {
        return unitRepository.findAllByBookingId(booking.getId()).stream()
                .map(BookingCancellationUnit::getId).toList();
    }

    private long totalRefundPaise(Booking booking) {
        return refundRepository.findAllByBookingIdOrderByIdDesc(booking.getId()).stream()
                .mapToLong(BookingRefund::getRefundAmountPaise).sum();
    }

    private JSONObject refundEvent(String refundId, String status, long amount,
                                   String currency, String paymentId) {
        try {
            JSONObject entity = new JSONObject();
            entity.put("id", refundId);
            entity.put("status", status);
            entity.put("amount", amount);
            entity.put("currency", currency);
            entity.put("payment_id", paymentId);
            JSONObject payload = new JSONObject();
            payload.put("refund", new JSONObject().put("entity", entity));
            JSONObject event = new JSONObject();
            event.put("payload", payload);
            return event;
        } catch (org.json.JSONException ex) {
            throw new RuntimeException(ex);
        }
    }

    // ---------------------------------------------------------------
    // FIX B — rounding and allocation
    // ---------------------------------------------------------------

    @Test
    void roundingPolicyIsDocumentedAndExact() {
        assertThat(calculator.refundableCeilingPaise(50_000)).isEqualTo(45_000);
        assertThat(calculator.refundableCeilingPaise(10_000)).isEqualTo(9_000);
        assertThat(calculator.refundableCeilingPaise(15)).isEqualTo(14);
        // 1 paise never becomes a 100% refund.
        assertThat(calculator.refundableCeilingPaise(1)).isZero();
        assertThat(calculator.allocateRefundPaise(List.of(1L), 1)).containsExactly(0L);
    }

    @Test
    void fiveHundredRupeesAcrossTwoSeatsAllocatesExactly() {
        Booking booking = confirmedBooking(createUser("500 Customer", "USER"), 2, 500.0);
        List<Long> amounts = unitRepository.findAllByBookingId(booking.getId()).stream()
                .map(BookingCancellationUnit::getAllocatedAmountPaise).toList();
        List<Long> refunds = calculator.allocateRefundPaise(amounts, 50_000);

        assertThat(amounts).containsExactly(25_000L, 25_000L);
        assertThat(refunds).containsExactly(22_500L, 22_500L);
        assertThat(refunds.stream().mapToLong(Long::longValue).sum()).isEqualTo(45_000);
    }

    @Test
    void hundredRupeesAcrossThreeSeatsConservesCeiling() {
        Booking booking = confirmedBooking(createUser("100 Customer", "USER"), 3, 100.0);
        List<Long> amounts = unitRepository.findAllByBookingId(booking.getId()).stream()
                .map(BookingCancellationUnit::getAllocatedAmountPaise).toList();
        List<Long> refunds = calculator.allocateRefundPaise(amounts, 10_000);

        assertThat(amounts).containsExactly(3_334L, 3_333L, 3_333L);
        assertThat(refunds).containsExactly(3_000L, 3_000L, 3_000L);
        assertThat(refunds.stream().mapToLong(Long::longValue).sum()).isEqualTo(9_000);
    }

    @Test
    void fifteenPaiseAcrossThreeSeatsConservesCeiling() {
        Booking booking = confirmedBooking(createUser("15p Customer", "USER"), 3, 0.15);
        List<Long> amounts = unitRepository.findAllByBookingId(booking.getId()).stream()
                .map(BookingCancellationUnit::getAllocatedAmountPaise).toList();
        List<Long> refunds = calculator.allocateRefundPaise(amounts, 15);

        assertThat(amounts).containsExactly(5L, 5L, 5L);
        assertThat(refunds).containsExactly(5L, 5L, 4L);
        assertThat(refunds.stream().mapToLong(Long::longValue).sum()).isEqualTo(14);
    }

    @Test
    void onePaiseBookingGoesToManualReviewNotAFullRefund() {
        Booking booking = confirmedBooking(createUser("1p Customer", "USER"), 1, 0.01);
        CancellationPreviewView preview = cancellationService.preview(
                booking.getId(), String.valueOf(booking.getUserId()), null);
        assertThat(preview.eligible()).isFalse();
        assertThat(preview.tickets().get(0).ineligibleReason()).contains("manual review");
    }

    @Test
    void sequentialPartialsEqualFullCancellationInAnyOrder() {
        stubProvider();
        User customer = createUser("Order Customer", "USER");
        Booking first = confirmedBooking(customer, 3, 100.0);
        Booking second = confirmedBooking(customer, 3, 100.0);

        // Full cancellation on one booking.
        cancellationService.cancel(first.getId(), String.valueOf(customer.getId()),
                request(null), "full-order");
        long fullTotal = totalRefundPaise(first);

        // Same seats, different cancellation orders on the other booking.
        List<Long> ids = unitIds(second);
        cancellationService.cancel(second.getId(), String.valueOf(customer.getId()),
                request(List.of(ids.get(2))), "partial-c");
        cancellationService.cancel(second.getId(), String.valueOf(customer.getId()),
                request(List.of(ids.get(0))), "partial-a");
        cancellationService.cancel(second.getId(), String.valueOf(customer.getId()),
                request(List.of(ids.get(1))), "partial-b");

        assertThat(totalRefundPaise(second)).isEqualTo(fullTotal).isEqualTo(9_000);
        assertThat(refundRepository.findAllByBookingIdOrderByIdDesc(second.getId())).hasSize(3);
    }

    // ---------------------------------------------------------------
    // FIX A — strict selection and concurrency
    // ---------------------------------------------------------------

    @Test
    void duplicateUnknownAndForeignUnitIdsAreRejected() {
        stubProvider();
        User customer = createUser("Strict Customer", "USER");
        User other = createUser("Other Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, 500.0);
        Booking foreign = confirmedBooking(other, 2, 500.0);
        Long unit = unitIds(booking).get(0);
        Long foreignUnit = unitIds(foreign).get(0);

        assertThatThrownBy(() -> cancellationService.cancel(booking.getId(),
                String.valueOf(customer.getId()), request(List.of(unit, unit)), "dup"))
                .isInstanceOf(CancellationException.class).hasMessageContaining("Duplicate");
        assertThatThrownBy(() -> cancellationService.cancel(booking.getId(),
                String.valueOf(customer.getId()), request(List.of(999999L)), "unknown"))
                .isInstanceOf(CancellationException.class).hasMessageContaining("unknown");
        assertThatThrownBy(() -> cancellationService.cancel(booking.getId(),
                String.valueOf(customer.getId()), request(List.of(unit, foreignUnit)), "foreign"))
                .isInstanceOf(CancellationException.class).hasMessageContaining("unknown");
        assertThat(refundRepository.findAllByBookingIdOrderByIdDesc(booking.getId())).isEmpty();
    }

    @Test
    void repeatedCancellationOfSameSeatIsRejected() {
        stubProvider();
        User customer = createUser("Repeat Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, 500.0);
        Long unit = unitIds(booking).get(0);

        cancellationService.cancel(booking.getId(), String.valueOf(customer.getId()),
                request(List.of(unit)), "first-seat");
        assertThatThrownBy(() -> cancellationService.cancel(booking.getId(),
                String.valueOf(customer.getId()), request(List.of(unit)), "second-key"))
                .isInstanceOf(CancellationException.class);

        assertThat(refundRepository.findAllByBookingIdOrderByIdDesc(booking.getId())).hasSize(1);
    }

    @Test
    void concurrentSameSeatWithDifferentKeysCreatesOneRefund() throws Exception {
        stubProvider();
        User customer = createUser("Race Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, 500.0);
        Long unit = unitIds(booking).get(0);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                final String key = "race-" + i;
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        return cancellationService.cancel(booking.getId(),
                                String.valueOf(customer.getId()), request(List.of(unit)), key);
                    } catch (RuntimeException ex) {
                        return ex;
                    }
                }));
            }
            start.countDown();
            for (Future<Object> future : futures) future.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(refundRepository.findAllByBookingIdOrderByIdDesc(booking.getId())).hasSize(1);
    }

    @Test
    void concurrentOverlappingPartialsNeverRefundSameSeatTwice() throws Exception {
        stubProvider();
        User customer = createUser("Overlap Customer", "USER");
        Booking booking = confirmedBooking(customer, 3, 100.0);
        List<Long> ids = unitIds(booking);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    return cancellationService.cancel(booking.getId(),
                            String.valueOf(customer.getId()),
                            request(List.of(ids.get(0), ids.get(1))), "overlap-a");
                } catch (RuntimeException ex) { return ex; }
            }));
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    return cancellationService.cancel(booking.getId(),
                            String.valueOf(customer.getId()),
                            request(List.of(ids.get(1), ids.get(2))), "overlap-b");
                } catch (RuntimeException ex) { return ex; }
            }));
            start.countDown();
            for (Future<Object> future : futures) future.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        List<BookingRefund> refunds = refundRepository.findAllByBookingIdOrderByIdDesc(booking.getId());
        // One request wins; the overlapping request is rejected in full rather
        // than partially refunding the overlapping seat.
        assertThat(refunds).hasSize(2);
        assertThat(refunds.stream().map(BookingRefund::getCancellationUnitId).distinct().count())
                .isEqualTo(2);
        assertThat(refunds.stream().mapToLong(BookingRefund::getRefundAmountPaise).sum())
                .isLessThanOrEqualTo(9_000);
    }

    // ---------------------------------------------------------------
    // FIX C/D/E — provider, recovery and state protection
    // ---------------------------------------------------------------

    private BookingRefund dispatchOne(Booking booking) {
        stubProvider();
        CancellationService.CancellationResult result = cancellationService.cancel(
                booking.getId(), String.valueOf(booking.getUserId()), request(null), "dispatch-key");
        result.refundIds().forEach(refundDispatchService::dispatch);
        return refundRepository.findAllByBookingIdOrderByIdDesc(booking.getId()).get(0);
    }

    @Test
    void providerTimeoutMovesToManualReviewAndIsNotAutoRetried() {
        User customer = createUser("Timeout Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, 500.0);
        cancellationService.cancel(booking.getId(), String.valueOf(customer.getId()),
                request(null), "timeout-key");
        Long refundId = refundRepository.findAllByBookingIdOrderByIdDesc(booking.getId())
                .get(0).getId();

        when(refundGateway.createRefund(anyString(), anyLong(), anyString(), anyString()))
                .thenThrow(new IllegalStateException("Read timed out"));

        refundDispatchService.dispatch(refundId);
        refundDispatchService.dispatch(refundId);

        BookingRefund refund = refundRepository.findById(refundId).orElseThrow();
        assertThat(refund.getStatus()).isEqualTo(RefundStatus.MANUAL_REVIEW.name());
        assertThat(refund.getAttemptCount()).isEqualTo(1);
    }

    @Test
    void definiteProviderRejectionMarksFailed() {
        User customer = createUser("Reject Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, 500.0);
        cancellationService.cancel(booking.getId(), String.valueOf(customer.getId()),
                request(null), "reject-key");
        Long refundId = refundRepository.findAllByBookingIdOrderByIdDesc(booking.getId())
                .get(0).getId();

        when(refundGateway.createRefund(anyString(), anyLong(), anyString(), anyString()))
                .thenThrow(new RazorpayRefundGateway.ProviderRejectionException(
                        "BAD_REQUEST_ERROR: amount must be at least INR 1.00"));

        refundDispatchService.dispatch(refundId);
        assertThat(refundRepository.findById(refundId).orElseThrow().getStatus())
                .isEqualTo(RefundStatus.FAILED.name());
    }

    @Test
    void providerResponseMismatchMovesToManualReview() {
        User customer = createUser("Mismatch Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, 500.0);
        cancellationService.cancel(booking.getId(), String.valueOf(customer.getId()),
                request(null), "mismatch-key");
        Long refundId = refundRepository.findAllByBookingIdOrderByIdDesc(booking.getId())
                .get(0).getId();

        when(refundGateway.createRefund(anyString(), anyLong(), anyString(), anyString()))
                .thenReturn(new RazorpayRefundGateway.RefundCreationResult(
                        "rfnd_mismatch", "pending", 1L, "USD", "pay_wrong", "{}"));

        refundDispatchService.dispatch(refundId);
        assertThat(refundRepository.findById(refundId).orElseThrow().getStatus())
                .isEqualTo(RefundStatus.MANUAL_REVIEW.name());
    }

    @Test
    void missingProviderRefundIdMovesToManualReview() {
        User customer = createUser("NoId Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, 500.0);
        cancellationService.cancel(booking.getId(), String.valueOf(customer.getId()),
                request(null), "noid-key");
        Long refundId = refundRepository.findAllByBookingIdOrderByIdDesc(booking.getId())
                .get(0).getId();

        when(refundGateway.createRefund(anyString(), anyLong(), anyString(), anyString()))
                .thenReturn(null);

        refundDispatchService.dispatch(refundId);
        assertThat(refundRepository.findById(refundId).orElseThrow().getStatus())
                .isEqualTo(RefundStatus.MANUAL_REVIEW.name());
    }

    @Test
    void processedIsTerminalAgainstPendingFailedAndSlowDispatch() {
        User customer = createUser("Terminal Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, 500.0);
        Long refundId = cancellationService.cancel(booking.getId(),
                String.valueOf(customer.getId()), request(null), "terminal-key")
                .refundIds().get(0);

        assertThat(refundStateService.markProcessed(refundId, "{}")).isTrue();
        assertThat(refundStateService.markPending(refundId, "rfnd_late", "{}")).isFalse();
        assertThat(refundStateService.markFailed(refundId, "late failure")).isFalse();
        assertThat(refundStateService.markProcessed(refundId, "{}")).isFalse();

        BookingRefund refund = refundRepository.findById(refundId).orElseThrow();
        assertThat(refund.getStatus()).isEqualTo(RefundStatus.PROCESSED.name());
        assertThat(refund.getRazorpayRefundId()).isNull();
    }

    @Test
    void recoveryOfStaleProcessingUsesPaymentLookupAndReconciles() {
        User customer = createUser("Recovery Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, 500.0);
        Long refundId = cancellationService.cancel(booking.getId(),
                String.valueOf(customer.getId()), request(null), "recovery-key")
                .refundIds().get(0);
        BookingRefund refund = refundRepository.findById(refundId).orElseThrow();

        String reference = refund.getAllocationKey();
        when(refundGateway.findRefundsForPayment(refund.getRazorpayPaymentId()))
                .thenReturn(List.of(new RazorpayRefundGateway.ProviderRefund(
                        "rfnd_recovered", "processed", refund.getRefundAmountPaise(), "INR",
                        refund.getRazorpayPaymentId(), reference, reference)));
        when(refundGateway.fetchRefundStatus("rfnd_recovered")).thenReturn("processed");

        assertThat(refundDispatchService.recoverStale()).isEqualTo(1);
        BookingRefund recovered = refundRepository.findById(refundId).orElseThrow();
        assertThat(recovered.getStatus()).isEqualTo(RefundStatus.PROCESSED.name());
        assertThat(recovered.getRazorpayRefundId()).isEqualTo("rfnd_recovered");
    }

    // ---------------------------------------------------------------
    // FIX F — webhook ordering and validation
    // ---------------------------------------------------------------

    @Test
    void webhookBeforeProviderIdIsQueuedAndReplayed() {
        User customer = createUser("Early Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, 500.0);
        Long refundId = cancellationService.cancel(booking.getId(),
                String.valueOf(customer.getId()), request(null), "early-key")
                .refundIds().get(0);
        BookingRefund refund = refundRepository.findById(refundId).orElseThrow();

        assertThatThrownBy(() -> webhookProcessor.process(
                "evt_early_1", "refund.processed",
                refundEvent("rfnd_early", "processed", refund.getRefundAmountPaise(),
                        "INR", refund.getRazorpayPaymentId())))
                .isInstanceOf(com.srh.cinepass.exception.RefundEventNotReadyException.class);
        assertThat(unmatchedRefundEventRepository.findAll()).hasSize(1);

        refundStateService.markPending(refundId, "rfnd_early", "{}");
        BookingRefund updated = refundRepository.findById(refundId).orElseThrow();
        assertThat(unmatchedRefundEventService.replayForRefund(updated)).isEqualTo(1);

        assertThat(refundRepository.findById(refundId).orElseThrow().getStatus())
                .isEqualTo(RefundStatus.PROCESSED.name());
        assertThat(unmatchedRefundEventRepository.findAll())
                .allMatch(UnmatchedRefundEvent::isResolved);
    }

    @Test
    void duplicateAndOutOfOrderWebhooksDoNotRepeatOrRegress() {
        User customer = createUser("Webhook Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, 500.0);
        Long refundId = cancellationService.cancel(booking.getId(),
                String.valueOf(customer.getId()), request(null), "webhook-order-key")
                .refundIds().get(0);
        BookingRefund refund = refundRepository.findById(refundId).orElseThrow();
        refundStateService.markPending(refundId, "rfnd_order", "{}");

        JSONObject processedEvent = refundEvent("rfnd_order", "processed",
                refund.getRefundAmountPaise(), "INR", refund.getRazorpayPaymentId());
        webhookProcessor.process("evt_order_1", "refund.processed", processedEvent);
        webhookProcessor.process("evt_order_2", "refund.processed", processedEvent);
        webhookProcessor.process("evt_order_3", "refund.failed", processedEvent);

        assertThat(refundRepository.findById(refundId).orElseThrow().getStatus())
                .isEqualTo(RefundStatus.PROCESSED.name());
    }

    @Test
    void webhookRejectsAmountAndCurrencyMismatch() {
        User customer = createUser("Webhook Validation Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, 500.0);
        Long refundId = cancellationService.cancel(booking.getId(),
                String.valueOf(customer.getId()), request(null), "webhook-validation-key")
                .refundIds().get(0);
        BookingRefund refund = refundRepository.findById(refundId).orElseThrow();
        refundStateService.markPending(refundId, "rfnd_validate", "{}");

        var wrongAmount = webhookProcessor.process("evt_bad_amount", "refund.processed",
                refundEvent("rfnd_validate", "processed", 1L, "INR", refund.getRazorpayPaymentId()));
        var wrongCurrency = webhookProcessor.process("evt_bad_currency", "refund.processed",
                refundEvent("rfnd_validate", "processed",
                        refund.getRefundAmountPaise(), "USD", refund.getRazorpayPaymentId()));

        assertThat(wrongAmount.status().name()).isEqualTo("REJECTED");
        assertThat(wrongCurrency.status().name()).isEqualTo("REJECTED");
        assertThat(refundRepository.findById(refundId).orElseThrow().getStatus())
                .isEqualTo(RefundStatus.PENDING.name());
    }

    @Test
    void repeatedPartialReversalsNeverExceedEarnedPoints() {
        stubProvider();
        User customer = createUser("Reward Customer", "USER");
        Booking booking = confirmedBooking(customer, 4, 100.0);
        Long userId = customer.getId();

        var account = rewardService.getOrCreateAccount(userId);
        account.setAvailablePoints(100);
        account.setLifetimePoints(100);
        rewardAccountRepository.saveAndFlush(account);

        // Booking confirmation already created the idempotent EARN ledger row.
        RewardTransaction earn = rewardTransactionRepository
                .findByIdempotencyKey("EARN:BOOKING:" + booking.getId()).orElseThrow();
        assertThat(earn.getPoints()).isEqualTo(10);

        List<Long> ids = unitIds(booking);
        for (Long unit : ids) {
            cancellationService.cancel(booking.getId(), String.valueOf(customer.getId()),
                    request(List.of(unit)), "reward-" + unit);
        }

        int reversed = rewardTransactionRepository
                .findByReferenceTypeAndReferenceId("BOOKING", String.valueOf(booking.getId()))
                .stream().filter(tx -> "REVERSAL".equals(tx.getType()))
                .mapToInt(tx -> Math.abs(tx.getPoints())).sum();
        assertThat(reversed).isLessThanOrEqualTo(10);
    }

    @Test
    void couponIsRestoredOnFullCancellationWithDefaultUserLimit() {
        stubProvider();
        User customer = createUser("Coupon Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, 500.0);

        RewardCoupon coupon = new RewardCoupon();
        coupon.setCode("RESTORE30B");
        coupon.setDiscountType("FLAT");
        coupon.setDiscountValue(50.0);
        coupon.setPointsCost(100);
        coupon.setActive(true);
        coupon.setMaxRedemptions(100);
        coupon.setCurrentRedemptions(1);
        coupon.setCreatedAt(LocalDateTime.now(testClock));
        rewardCouponRepository.saveAndFlush(coupon);

        RewardRedemption redemption = new RewardRedemption();
        redemption.setUserId(customer.getId());
        redemption.setPointsSpent(100);
        redemption.setDiscountAmount(50.0);
        redemption.setStatus("CONSUMED");
        redemption.setBookingId(booking.getId());
        redemption.setCouponCode(coupon.getCode());
        redemption.setIdempotencyKey("REDEEM:BOOKING:" + booking.getId());
        redemption.setCreatedAt(LocalDateTime.now(testClock));
        redemption.setUpdatedAt(LocalDateTime.now(testClock));
        rewardRedemptionRepository.saveAndFlush(redemption);

        cancellationService.cancel(booking.getId(), String.valueOf(customer.getId()),
                request(null), "coupon-full");

        assertThat(rewardCouponRepository.findByCode("RESTORE30B").orElseThrow()
                .getCurrentRedemptions()).isZero();
        assertThat(rewardRedemptionRepository.findById(redemption.getId()).orElseThrow().getStatus())
                .isEqualTo("RELEASED");
        assertThat(rewardTransactionRepository.findByReferenceTypeAndReferenceId(
                "BOOKING", String.valueOf(booking.getId())))
                .anyMatch(tx -> "COUPON_RESTORE".equals(tx.getType()));
    }

    // ---------------------------------------------------------------
    // FIX G — CORS
    // ---------------------------------------------------------------

    @Test
    void corsPreflightAllowsIdempotencyKeyFromDeployedOrigin() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.options("/api/bookings/1/cancel")
                        .header(HttpHeaders.ORIGIN, "https://srh-cinepass.vercel.app")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers",
                                "authorization,content-type,idempotency-key"))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andExpect(MockMvcResultMatchers.header().string(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS,
                        org.hamcrest.Matchers.containsStringIgnoringCase("Idempotency-Key")));
    }
}
