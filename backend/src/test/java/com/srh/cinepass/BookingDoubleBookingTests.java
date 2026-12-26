package com.srh.cinepass;

import com.srh.cinepass.dto.BookingRequest;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.Seat;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.BookingService;
import com.srh.cinepass.support.TicketTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies that concurrent seat booking attempts never double-book seats and
 * never deadlock when overlapping seats are requested in reversed order.
 */
class BookingDoubleBookingTests extends TicketTestSupport {

    @Autowired
    private BookingService bookingService;

    @Test
    void highContentionSameSeatBookingAllowsExactlyOneWinner() throws Exception {
        testClock.set(LocalDateTime.of(2026, 12, 26, 12, 0));

        Movie movie = createMovie("Flash Drop Movie");
        Show show = createShow(movie, showTimeWithinAdmissionWindow());
        Seat seat = saveSeat(show, "A1");

        int contenders = 10;
        List<BookingRequest> requests = new ArrayList<>();
        for (int i = 0; i < contenders; i++) {
            User user = createUser("Flash Customer " + i, "USER");
            requests.add(requestFor(user, show, List.of(seat.getId())));
        }

        AtomicInteger successes = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        AtomicReference<Long> winningBookingId = new AtomicReference<>();

        ExecutorService executor = Executors.newFixedThreadPool(contenders);
        CountDownLatch ready = new CountDownLatch(contenders);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Void>> futures = new ArrayList<>();

        try {
            for (BookingRequest req : requests) {
                Callable<Void> task = () -> {
                    ready.countDown();
                    start.await(10, TimeUnit.SECONDS);
                    try {
                        Booking booking = bookingService.createPendingBooking(req);
                        winningBookingId.set(booking.getId());
                        successes.incrementAndGet();
                    } catch (IllegalArgumentException ex) {
                        assertThat(ex.getMessage()).contains("already booked or reserved");
                        conflicts.incrementAndGet();
                    }
                    return null;
                };
                futures.add(executor.submit(task));
            }

            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            for (Future<Void> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(successes.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(contenders - 1);
        assertThat(winningBookingId.get()).isNotNull();

        Seat reloaded = seatRepository.findById(seat.getId()).orElseThrow();
        assertThat(reloaded.getReservedByBookingId()).isEqualTo(winningBookingId.get());
        assertThat(bookingRepository.findByShowId(show.getId())).hasSize(1);
    }

    @Test
    void overlappingSeatsRequestedInOppositeOrderNeverDeadlockOrPartiallyReserve() throws Exception {
        testClock.set(LocalDateTime.of(2026, 12, 26, 12, 0));

        Movie movie = createMovie("Overlap Movie");
        Show show = createShow(movie, showTimeWithinAdmissionWindow());
        Seat seat1 = saveSeat(show, "B1");
        Seat seat2 = saveSeat(show, "B2");

        int contenders = 6;
        ExecutorService executor = Executors.newFixedThreadPool(contenders);
        CountDownLatch ready = new CountDownLatch(contenders);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        AtomicReference<Long> winningBookingId = new AtomicReference<>();
        List<Future<Void>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < contenders; i++) {
                User user = createUser("Overlap Customer " + i, "USER");
                List<Long> order = (i % 2 == 0)
                        ? List.of(seat1.getId(), seat2.getId())
                        : List.of(seat2.getId(), seat1.getId());
                BookingRequest req = requestFor(user, show, order);

                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await(10, TimeUnit.SECONDS);
                    try {
                        Booking booking = bookingService.createPendingBooking(req);
                        winningBookingId.set(booking.getId());
                        successes.incrementAndGet();
                    } catch (IllegalArgumentException ex) {
                        assertThat(ex.getMessage()).contains("already booked or reserved");
                        conflicts.incrementAndGet();
                    }
                    return null;
                }));
            }

            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            for (Future<Void> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(successes.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(contenders - 1);

        Seat reloaded1 = seatRepository.findById(seat1.getId()).orElseThrow();
        Seat reloaded2 = seatRepository.findById(seat2.getId()).orElseThrow();
        assertThat(reloaded1.getReservedByBookingId()).isEqualTo(winningBookingId.get());
        assertThat(reloaded2.getReservedByBookingId()).isEqualTo(winningBookingId.get());
        assertThat(bookingRepository.findByShowId(show.getId())).hasSize(1);
    }

    private Seat saveSeat(Show show, String seatNumber) {
        Seat seat = new Seat();
        seat.setSeatNumber(seatNumber);
        seat.setBooked(false);
        seat.setShow(show);
        return seatRepository.saveAndFlush(seat);
    }

    private BookingRequest requestFor(User user, Show show, List<Long> seatIds) {
        BookingRequest request = new BookingRequest();
        request.setUserId(String.valueOf(user.getId()));
        request.setUserEmail(user.getEmail());
        request.setShowId(show.getId());
        request.setSeatIds(seatIds);
        return request;
    }
}
