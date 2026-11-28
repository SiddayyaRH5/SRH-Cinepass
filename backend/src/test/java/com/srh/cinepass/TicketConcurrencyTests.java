package com.srh.cinepass;

import com.srh.cinepass.dto.TicketVerificationResponse;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.Ticket;
import com.srh.cinepass.entity.TicketStatus;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.TicketVerificationService;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class TicketConcurrencyTests extends TicketTestSupport {

    @Autowired
    private TicketVerificationService verificationService;

    @Test
    void concurrentAdmissionsOfTheSameSeatAdmitExactlyOnce() throws Exception {
        User customer = createUser("Race Customer", "USER");
        User firstStaff = createUser("First Gate", "STAFF");
        User secondStaff = createUser("Second Gate", "STAFF");
        Movie movie = createMovie("Mad Max");
        Show show = createShow(movie, showTimeWithinAdmissionWindow());
        Booking booking = createConfirmedBooking(customer, show);
        Ticket ticket = issueTicket(booking);
        String seat = booking.getSeatNumbers().get(0);

        String token = ticket.getVerificationToken();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Callable<String> first = admit(start, token, seat, "req-first", firstStaff);
            Callable<String> second = admit(start, token, seat, "req-second", secondStaff);

            Future<String> firstResult = executor.submit(first);
            Future<String> secondResult = executor.submit(second);

            start.countDown();

            List<String> results = new ArrayList<>();
            results.add(firstResult.get(30, TimeUnit.SECONDS));
            results.add(secondResult.get(30, TimeUnit.SECONDS));

            assertThat(results).containsExactlyInAnyOrder("ADMITTED", "ALREADY_USED");
            assertThat(ticketAdmissionRepository.findAllByBookingIdOrderByIdAsc(booking.getId()))
                    .hasSize(1);
            // Other seats remain valid.
            assertThat(ticketRepository.findById(ticket.getId()).orElseThrow().getStatus())
                    .isEqualTo(TicketStatus.BOOKED);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentAdmissionsOfDifferentSeatsAreBothRecorded() throws Exception {
        User customer = createUser("Two Seat Customer", "USER");
        User staff = createUser("Two Seat Gate", "STAFF");
        Movie movie = createMovie("Furiosa");
        Show show = createShow(movie, showTimeWithinAdmissionWindow());
        Booking booking = createConfirmedBooking(customer, show);
        Ticket ticket = issueTicket(booking);
        List<String> seats = booking.getSeatNumbers();
        String token = ticket.getVerificationToken();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<String> first = executor.submit(
                    admit(start, token, seats.get(0), "req-a", staff));
            Future<String> second = executor.submit(
                    admit(start, token, seats.get(1), "req-b", staff));
            start.countDown();

            assertThat(List.of(first.get(30, TimeUnit.SECONDS),
                    second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("ADMITTED", "ADMITTED");
            assertThat(ticketAdmissionRepository.findAllByBookingIdOrderByIdAsc(booking.getId()))
                    .hasSize(2);
            assertThat(ticketRepository.findById(ticket.getId()).orElseThrow().getStatus())
                    .isEqualTo(TicketStatus.USED);
        } finally {
            executor.shutdownNow();
        }
    }

    private Callable<String> admit(
            CountDownLatch start, String token, String seat, String requestId, User staff) {
        return () -> {
            start.await(10, TimeUnit.SECONDS);
            try {
                TicketVerificationResponse response = verificationService.admitSeat(
                        token, seat, requestId, staff);
                return response.result();
            } catch (org.springframework.dao.PessimisticLockingFailureException exception) {
                return "LOCK_TIMEOUT";
            }
        };
    }
}
