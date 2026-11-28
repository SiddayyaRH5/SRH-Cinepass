package com.srh.cinepass;

import com.srh.cinepass.dto.CancelBookingRequest;
import com.srh.cinepass.dto.CancellationPreviewView;
import com.srh.cinepass.dto.RefundView;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.BookingCancellationUnit;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.RefundStatus;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.repository.BookingCancellationUnitRepository;
import com.srh.cinepass.repository.BookingRepository;
import com.srh.cinepass.repository.SeatRepository;
import com.srh.cinepass.repository.TicketRepository;
import com.srh.cinepass.service.BookingService;
import com.srh.cinepass.service.CancellationService;
import com.srh.cinepass.service.RazorpayRefundGateway;
import com.srh.cinepass.service.RefundCalculator;
import com.srh.cinepass.service.RefundDispatchService;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class RefundApiTests extends TicketTestSupport {

    @MockitoBean
    private RazorpayRefundGateway refundGateway;

    @Autowired
    private CancellationService cancellationService;

    @Autowired
    private com.srh.cinepass.repository.BookingRefundRepository refundRepository;

    @Autowired
    private RefundDispatchService refundDispatchService;

    @Autowired
    private com.srh.cinepass.service.RazorpayWebhookProcessor webhookProcessor;

    @Autowired
    private RefundCalculator calculator;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingCancellationUnitRepository unitRepository;

    @Autowired
    private TicketRepository ticketRepository;

    @Autowired
    private SeatRepository seatRepository;

    private Booking confirmedBooking(User customer, int seatCount, LocalDateTime showTime) {
        Movie movie = createMovie("Cancellation Movie");
        Show show = createShow(movie, showTime);

        Booking booking = createBooking(customer, show, "PENDING", "PENDING");
        List<String> seats = new ArrayList<>();
        for (int i = 1; i <= seatCount; i++) {
            seats.add("C" + i);
        }
        booking.setSeatNumbers(seats);
        booking.setNumberOfSeats(seatCount);
        booking.setTotalAmount(seatCount * 250.0);
        booking = bookingRepository.saveAndFlush(booking);

        booking.setRazorpayOrderId("order_cancel_" + booking.getId());
        booking = bookingRepository.saveAndFlush(booking);
        reserveSeatsForPayment(booking);

        return bookingRepository.findById(
                bookingService.confirmPaidBooking(
                        booking.getRazorpayOrderId(),
                        "pay_cancel_" + booking.getId()).getId())
                .orElseThrow();
    }

    @Test
    void refundCalculatorUsesNinetyPercentWithPaiseRounding() {
        // 101 paise * 0.90 = 90.9 -> HALF_UP = 91.
        assertThat(calculator.refundPaise(101)).isEqualTo(91);
        assertThat(calculator.deductionPaise(101)).isEqualTo(10);
        assertThat(calculator.refundPaise(1000)).isEqualTo(900);
        assertThat(calculator.refundPaise(1)).isEqualTo(1);
        assertThat(calculator.refundPaise(0)).isZero();
    }

    @Test
    void fullCancellationRefundsNinetyPercentAndCancelsAllTickets() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Cancel Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, LocalDateTime.of(2026, 11, 22, 18, 0));

        AtomicInteger providerSequence = new AtomicInteger();
        when(refundGateway.createRefund(anyString(), anyLong(), anyString(), anyString()))
                .thenAnswer(invocation -> new RazorpayRefundGateway.RefundCreationResult(
                        "rfnd_full_" + providerSequence.incrementAndGet(),
                        "pending",
                        invocation.getArgument(1),
                        "INR",
                        invocation.getArgument(0),
                        "{\"status\":\"pending\"}"));

        CancellationPreviewView preview = cancellationService.preview(
                booking.getId(), String.valueOf(customer.getId()), null);
        assertThat(preview.eligible()).isTrue();
        assertThat(preview.selectedEligibleAmountPaise()).isEqualTo(50_000);
        assertThat(preview.refundAmountPaise()).isEqualTo(45_000);
        assertThat(preview.deductionAmountPaise()).isEqualTo(5_000);

        CancellationService.CancellationResult result = cancellationService.cancel(
                booking.getId(),
                String.valueOf(customer.getId()),
                new CancelBookingRequest(),
                "full-1");

        result.refundIds().forEach(refundDispatchService::dispatch);

        assertThat(unitRepository.findAllByBookingId(booking.getId()))
                .allMatch(unit -> "CANCELLED".equals(unit.getStatus()));
        assertThat(bookingRepository.findById(booking.getId()).orElseThrow().getStatus())
                .isEqualTo("CANCELLED");

        RefundView view = cancellationService.refundView(
                booking.getId(), String.valueOf(customer.getId()));
        assertThat(view.refundStatus()).isEqualTo(RefundStatus.PENDING.name());
        assertThat(view.refundAmountPaise()).isEqualTo(45_000);
        assertThat(view.razorpayRefundId()).startsWith("rfnd_full_");
    }

    @Test
    void partialCancellationOnlyCancelsSelectedTicketAndSeat() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Partial Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, LocalDateTime.of(2026, 11, 22, 18, 0));

        AtomicInteger providerSequence = new AtomicInteger();
        when(refundGateway.createRefund(anyString(), anyLong(), anyString(), anyString()))
                .thenAnswer(invocation -> new RazorpayRefundGateway.RefundCreationResult(
                        "rfnd_partial_" + providerSequence.incrementAndGet(),
                        "pending",
                        invocation.getArgument(1),
                        "INR",
                        invocation.getArgument(0),
                        "{\"status\":\"pending\"}"));

        List<BookingCancellationUnit> units = unitRepository.findAllByBookingId(booking.getId());
        Long selected = units.get(0).getId();
        Long remaining = units.get(1).getId();
        String cancelledSeat = units.get(0).getSeatNumber();

        CancelBookingRequest request = new CancelBookingRequest();
        request.setTicketIds(List.of(selected));

        CancellationPreviewView preview = cancellationService.preview(
                booking.getId(), String.valueOf(customer.getId()), List.of(selected));
        assertThat(preview.selectedEligibleAmountPaise()).isEqualTo(25_000);
        assertThat(preview.refundAmountPaise()).isEqualTo(22_500);

        CancellationService.CancellationResult result = cancellationService.cancel(
                booking.getId(), String.valueOf(customer.getId()), request, "partial-1");
        result.refundIds().forEach(refundDispatchService::dispatch);

        assertThat(unitRepository.findById(selected).orElseThrow().getStatus())
                .isEqualTo("CANCELLED");
        assertThat(unitRepository.findById(remaining).orElseThrow().getStatus())
                .isEqualTo("ACTIVE");
        assertThat(bookingRepository.findById(booking.getId()).orElseThrow().getStatus())
                .isEqualTo("CONFIRMED");

        assertThat(seatRepository.findByShowIdAndSeatNumber(
                booking.getShow().getId(), cancelledSeat).orElseThrow().isBooked()).isFalse();
    }

    @Test
    void duplicateCancellationRequestIsIdempotent() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Idem Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, LocalDateTime.of(2026, 11, 22, 18, 0));

        AtomicInteger providerSequence = new AtomicInteger();
        when(refundGateway.createRefund(anyString(), anyLong(), anyString(), anyString()))
                .thenAnswer(invocation -> new RazorpayRefundGateway.RefundCreationResult(
                        "rfnd_idem_" + providerSequence.incrementAndGet(), "pending",
                        invocation.getArgument(1), "INR", invocation.getArgument(0), "{}"));

        CancellationService.CancellationResult first = cancellationService.cancel(
                booking.getId(), String.valueOf(customer.getId()),
                new CancelBookingRequest(), "idem-1");
        first.refundIds().forEach(refundDispatchService::dispatch);

        CancellationService.CancellationResult replay = cancellationService.cancel(
                booking.getId(), String.valueOf(customer.getId()),
                new CancelBookingRequest(), "idem-1");

        assertThat(replay.replay()).isTrue();
        assertThat(replay.cancellationId()).isEqualTo(first.cancellationId());
        assertThat(replay.refundIds()).hasSize(first.refundIds().size());
    }

    @Test
    void cancellationIsRejectedOutsideCutoffAndForWrongOwner() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Cutoff Customer", "USER");
        User other = createUser("Wrong Owner", "USER");
        Booking booking = confirmedBooking(customer, 2, LocalDateTime.of(2026, 11, 20, 18, 30));

        CancellationPreviewView ineligible = cancellationService.preview(
                booking.getId(), String.valueOf(customer.getId()), null);
        assertThat(ineligible.eligible()).isFalse();
        assertThat(ineligible.reason()).contains("No eligible ticket");

        Booking future = confirmedBooking(customer, 2, LocalDateTime.of(2026, 11, 22, 18, 0));
        assertThatThrownBy(() -> cancellationService.preview(
                future.getId(), String.valueOf(other.getId()), null))
                .isInstanceOf(com.srh.cinepass.exception.CancellationException.class)
                .hasMessageContaining("another customer");
    }

    @Test
    void signedRefundWebhookMarksLocalRefundProcessed() throws org.json.JSONException {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Webhook Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, LocalDateTime.of(2026, 11, 22, 18, 0));

        when(refundGateway.createRefund(anyString(), anyLong(), anyString(), anyString()))
                .thenAnswer(invocation -> new RazorpayRefundGateway.RefundCreationResult(
                        "rfnd_webhook_" + invocation.getArgument(3).hashCode(),
                        "pending", invocation.getArgument(1), "INR",
                        invocation.getArgument(0), "{}"));

        CancellationService.CancellationResult result = cancellationService.cancel(
                booking.getId(), String.valueOf(customer.getId()),
                new CancelBookingRequest(), "webhook-1");
        result.refundIds().forEach(refundDispatchService::dispatch);

        com.srh.cinepass.entity.BookingRefund firstRefund =
                refundRepository.findById(result.refundIds().get(0)).orElseThrow();

        JSONObject refundEntity = new JSONObject();
        refundEntity.put("id", firstRefund.getRazorpayRefundId());
        refundEntity.put("status", "processed");

        JSONObject payload = new JSONObject();
        payload.put("refund", new JSONObject().put("entity", refundEntity));

        JSONObject event = new JSONObject();
        event.put("payload", payload);

        webhookProcessor.process(
                "evt_refund_processed_1", "refund.processed", event);

        assertThat(refundRepository.findById(firstRefund.getId()).orElseThrow().getStatus())
                .isEqualTo(RefundStatus.PROCESSED.name());
    }

    @Test
    void providerReconciliationMarksRefundProcessedOnlyAfterVerifiedStatus() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Reconcile Customer", "USER");
        Booking booking = confirmedBooking(customer, 2, LocalDateTime.of(2026, 11, 22, 18, 0));

        AtomicInteger providerSequence = new AtomicInteger();
        when(refundGateway.createRefund(anyString(), anyLong(), anyString(), anyString()))
                .thenAnswer(invocation -> new RazorpayRefundGateway.RefundCreationResult(
                        "rfnd_reconcile_" + providerSequence.incrementAndGet(), "pending",
                        invocation.getArgument(1), "INR", invocation.getArgument(0), "{}"));
        when(refundGateway.fetchRefundStatus(anyString())).thenReturn("processed");

        CancellationService.CancellationResult result = cancellationService.cancel(
                booking.getId(), String.valueOf(customer.getId()),
                new CancelBookingRequest(), "reconcile-1");
        result.refundIds().forEach(refundDispatchService::dispatch);

        assertThat(cancellationService.refundView(
                booking.getId(), String.valueOf(customer.getId())).refundStatus())
                .isEqualTo(RefundStatus.PENDING.name());

        result.refundIds().forEach(refundDispatchService::reconcile);

        assertThat(cancellationService.refundView(
                booking.getId(), String.valueOf(customer.getId())).refundStatus())
                .isEqualTo(RefundStatus.PROCESSED.name());
    }
}
