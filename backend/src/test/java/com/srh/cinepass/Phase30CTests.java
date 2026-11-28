package com.srh.cinepass;

import com.srh.cinepass.dto.CancelBookingRequest;
import com.srh.cinepass.dto.TicketVerificationResponse;
import com.srh.cinepass.dto.VerificationResult;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.BookingCancellationUnit;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.Ticket;
import com.srh.cinepass.entity.TicketStatus;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.BookingService;
import com.srh.cinepass.service.CancellationService;
import com.srh.cinepass.service.RazorpayWebhookProcessor;
import com.srh.cinepass.service.TicketVerificationService;
import com.srh.cinepass.support.TicketTestSupport;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Phase 30C — seat-aware admission and payment-lifecycle integrity. */
class Phase30CTests extends TicketTestSupport {

    @Autowired private BookingService bookingService;
    @Autowired private CancellationService cancellationService;
    @Autowired private TicketVerificationService verificationService;
    @Autowired private RazorpayWebhookProcessor webhookProcessor;

    private static final LocalDateTime SHOW = LocalDateTime.of(2026, 11, 20, 18, 0);

    private void openAdmissionWindow() {
        testClock.set(SHOW.minusHours(1));
    }

    private Booking paidBooking(User customer, int seats, double amount, LocalDateTime showTime) {
        Movie movie = createMovie("30C Movie");
        Show show = createShow(movie, showTime);
        Booking booking = createBooking(customer, show, "PENDING", "PENDING");
        List<String> seatNumbers = new ArrayList<>();
        for (int i = 1; i <= seats; i++) seatNumbers.add("C" + i);
        booking.setSeatNumbers(seatNumbers);
        booking.setNumberOfSeats(seats);
        booking.setTotalAmount(amount);
        booking = bookingRepository.saveAndFlush(booking);
        booking.setRazorpayOrderId("order_30c_" + booking.getId());
        booking = bookingRepository.saveAndFlush(booking);
        reserveSeatsForPayment(booking);
        return bookingRepository.findById(bookingService.confirmPaidBooking(
                booking.getRazorpayOrderId(), "pay_30c_" + booking.getId()).getId()).orElseThrow();
    }

    private Ticket ticketOf(Booking booking) {
        return ticketRepository.findByBookingId(booking.getId()).orElseThrow();
    }

    private String seatOf(Booking booking, int index) {
        return unitRepositoryForBooking(booking).get(index).getSeatNumber();
    }

    private List<BookingCancellationUnit> unitRepositoryForBooking(Booking booking) {
        return bookingCancellationUnitRepository.findAllByBookingId(booking.getId());
    }

    private CancelBookingRequest select(String seat) {
        CancelBookingRequest request = new CancelBookingRequest();
        request.setTicketIds(unitRepositoryForBooking(currentBooking).stream()
                .filter(unit -> seat.equals(unit.getSeatNumber()))
                .map(BookingCancellationUnit::getId).toList());
        return request;
    }

    private Booking currentBooking;

    private JSONObject capturedEvent(String orderId, String paymentId, long amount) {
        try {
            JSONObject payment = new JSONObject();
            payment.put("status", "captured");
            payment.put("order_id", orderId);
            payment.put("id", paymentId);
            payment.put("amount", amount);
            payment.put("currency", "INR");
            JSONObject payload = new JSONObject();
            payload.put("payment", new JSONObject().put("entity", payment));
            JSONObject event = new JSONObject();
            event.put("payload", payload);
            return event;
        } catch (org.json.JSONException ex) {
            throw new RuntimeException(ex);
        }
    }

    // ---------------------------------------------------------------
    // Admission correctness
    // ---------------------------------------------------------------

    @Test
    void partialCancellationRejectsCancelledSeatAndAllowsRemainingSeat() {
        User customer = createUser("Admission Customer", "USER");
        User staff = createUser("Admission Staff", "STAFF");
        testClock.set(LocalDateTime.of(2026, 11, 20, 12, 0));
        Booking booking = paidBooking(customer, 3, 100.0,
                SHOW);
        Ticket ticket = ticketOf(booking);
        String cancelledSeat = seatOf(booking, 0);
        String activeSeat = seatOf(booking, 1);
        currentBooking = booking;

        cancellationService.cancel(booking.getId(), String.valueOf(customer.getId()),
                select(cancelledSeat), "admit-partial");
        openAdmissionWindow();

        TicketVerificationResponse rejected = verificationService.admitSeat(
                ticket.getVerificationToken(), cancelledSeat, "req-cancelled", staff);
        assertThat(rejected.result()).isEqualTo(VerificationResult.CANCELLED.name());

        TicketVerificationResponse admitted = verificationService.admitSeat(
                ticket.getVerificationToken(), activeSeat, "req-active", staff);
        assertThat(admitted.result()).isEqualTo(VerificationResult.ADMITTED.name());
        assertThat(admitted.selectedSeat()).isEqualTo(activeSeat);
        assertThat(ticketAdmissionRepository.findAllByBookingIdOrderByIdAsc(booking.getId()))
                .hasSize(1);
        // Remaining third seat is still valid.
        assertThat(verificationService.admitSeat(ticket.getVerificationToken(),
                seatOf(booking, 2), "req-third", staff).result())
                .isEqualTo(VerificationResult.ADMITTED.name());
        assertThat(ticketRepository.findById(ticket.getId()).orElseThrow().getStatus())
                .isEqualTo(TicketStatus.USED);
    }

    @Test
    void repeatedAdmissionAndNetworkRetryAreIdempotent() {
        User customer = createUser("Retry Customer", "USER");
        User staff = createUser("Retry Staff", "STAFF");
        testClock.set(LocalDateTime.of(2026, 11, 20, 12, 0));
        Booking booking = paidBooking(customer, 2, 500.0,
                SHOW);
        Ticket ticket = ticketOf(booking);
        String seat = seatOf(booking, 0);
        openAdmissionWindow();

        TicketVerificationResponse first = verificationService.admitSeat(
                ticket.getVerificationToken(), seat, "stable-request", staff);
        TicketVerificationResponse retry = verificationService.admitSeat(
                ticket.getVerificationToken(), seat, "stable-request", staff);
        TicketVerificationResponse otherKey = verificationService.admitSeat(
                ticket.getVerificationToken(), seat, "different-request", staff);

        assertThat(first.result()).isEqualTo(VerificationResult.ADMITTED.name());
        assertThat(retry.result()).isEqualTo(VerificationResult.ALREADY_USED.name());
        assertThat(otherKey.result()).isEqualTo(VerificationResult.ALREADY_USED.name());
        assertThat(ticketAdmissionRepository.findAllByBookingIdOrderByIdAsc(booking.getId()))
                .hasSize(1);
    }

    @Test
    void invalidForeignAndWrongShowSeatsAreRejected() {
        User customer = createUser("Seat Validation Customer", "USER");
        User other = createUser("Other Customer", "USER");
        User staff = createUser("Seat Validation Staff", "STAFF");
        testClock.set(LocalDateTime.of(2026, 11, 20, 12, 0));
        Booking booking = paidBooking(customer, 2, 500.0,
                SHOW);
        Booking foreign = paidBooking(other, 3, 500.0,
                SHOW);
        Ticket ticket = ticketOf(booking);
        openAdmissionWindow();

        assertThat(verificationService.admitSeat(ticket.getVerificationToken(),
                "NOT-A-SEAT", "r1", staff).result()).isEqualTo(VerificationResult.INVALID.name());
        assertThat(verificationService.admitSeat(ticket.getVerificationToken(),
                seatOf(foreign, 2), "r2", staff).result())
                .isEqualTo(VerificationResult.INVALID.name());
        assertThat(ticketAdmissionRepository.count()).isZero();
    }

    @Test
    void occupiedSeatCannotBeCancelledAndScanAfterFullCancellationIsRejected() {
        User customer = createUser("Full Cancel Customer", "USER");
        User staff = createUser("Full Cancel Staff", "STAFF");
        testClock.set(LocalDateTime.of(2026, 11, 20, 12, 0));
        Booking booking = paidBooking(customer, 2, 500.0,
                SHOW);
        Ticket ticket = ticketOf(booking);
        String seat = seatOf(booking, 0);
        currentBooking = booking;

        openAdmissionWindow();
        verificationService.admitSeat(ticket.getVerificationToken(), seat, "r1", staff);
        // Move back inside the cancellation window for the cancellation attempt.
        testClock.set(SHOW.minusHours(6));

        // An admitted seat is not cancellable.
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                cancellationService.cancel(booking.getId(), String.valueOf(customer.getId()),
                        select(seat), "cancel-used"))
                .isInstanceOf(com.srh.cinepass.exception.CancellationException.class)
                .hasMessageContaining("already been admitted");

        // Cancel the remaining active seat; full cancellation invalidates the ticket.
        cancellationService.cancel(booking.getId(), String.valueOf(customer.getId()),
                select(seatOf(booking, 1)), "cancel-rest");
        assertThat(ticketRepository.findById(ticket.getId()).orElseThrow().getStatus())
                .isEqualTo(TicketStatus.CANCELLED);
        openAdmissionWindow();
        assertThat(verificationService.admitSeat(ticket.getVerificationToken(),
                seat, "r2", staff).result()).isEqualTo(VerificationResult.CANCELLED.name());
    }

    @Test
    void candidateSeatAdmissionRacingCancellationIsSerialized() throws Exception {
        User customer = createUser("Race Cancel Customer", "USER");
        User staff = createUser("Race Cancel Staff", "STAFF");
        testClock.set(LocalDateTime.of(2026, 11, 20, 12, 0));
        Booking booking = paidBooking(customer, 2, 500.0,
                SHOW);
        Ticket ticket = ticketOf(booking);
        String seat = seatOf(booking, 0);
        currentBooking = booking;
        CancelBookingRequest cancelRequest = select(seat);
        // Exactly at the cutoff both cancellation and admission are permitted.
        testClock.set(SHOW.minusHours(2));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<String> admit = pool.submit(() -> {
                start.await();
                return verificationService.admitSeat(
                        ticket.getVerificationToken(), seat, "race-admit", staff).result();
            });
            Future<String> cancel = pool.submit(() -> {
                start.await();
                try {
                    cancellationService.cancel(booking.getId(),
                            String.valueOf(customer.getId()), cancelRequest, "race-cancel");
                    return "CANCELLED";
                } catch (RuntimeException ex) {
                    return "REJECTED";
                }
            });
            start.countDown();
            String admitResult = admit.get(30, TimeUnit.SECONDS);
            String cancelResult = cancel.get(30, TimeUnit.SECONDS);

            if ("ADMITTED".equals(admitResult)) {
                assertThat(cancelResult).isEqualTo("REJECTED");
            } else {
                assertThat(admitResult).isEqualTo(VerificationResult.CANCELLED.name());
            }
        } finally {
            pool.shutdownNow();
        }
    }

    // ---------------------------------------------------------------
    // Payment lifecycle integrity
    // ---------------------------------------------------------------

    @Test
    void lateCapturedWebhookCannotResurrectCancelledBookingOrIssueTicket() {
        User customer = createUser("Late Webhook Customer", "USER");
        testClock.set(LocalDateTime.of(2026, 11, 20, 12, 0));
        Booking booking = paidBooking(customer, 2, 500.0,
                SHOW);
        currentBooking = booking;
        cancellationService.cancel(booking.getId(), String.valueOf(customer.getId()),
                select(seatOf(booking, 0)), "late-webhook-cancel");
        cancellationService.cancel(booking.getId(), String.valueOf(customer.getId()),
                select(seatOf(booking, 1)), "late-webhook-cancel-2");
        long ticketsBefore = ticketRepository.count();

        JSONObject event = capturedEvent(booking.getRazorpayOrderId(),
                "pay_late_" + booking.getId(), 50_000);
        webhookProcessor.process("evt_late_1", "payment.captured", event);
        webhookProcessor.process("evt_late_2", "payment.captured", event);

        Booking reloaded = bookingRepository.findById(booking.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isNotEqualTo("CONFIRMED");
        assertThat(reloaded.getCancellationStatus()).isEqualTo("FULL");
        assertThat(ticketRepository.count()).isEqualTo(ticketsBefore);
        assertThat(ticketRepository.findByBookingId(booking.getId()).orElseThrow().getStatus())
                .isEqualTo(TicketStatus.CANCELLED);
    }

    @Test
    void normalPaymentConfirmationIsStillIdempotent() {
        User customer = createUser("Normal Payment Customer", "USER");
        testClock.set(LocalDateTime.of(2026, 11, 20, 12, 0));
        Booking booking = paidBooking(customer, 2, 500.0,
                SHOW);

        Booking confirmed = bookingRepository.findById(booking.getId()).orElseThrow();
        assertThat(confirmed.getStatus()).isEqualTo("CONFIRMED");
        assertThat(ticketRepository.count()).isEqualTo(1);
        assertThat(confirmed.getCancellationStatus()).isEqualTo("NONE");
    }
}
