package com.srh.cinepass;

import com.srh.cinepass.dto.BookingRequest;
import com.srh.cinepass.dto.WebhookResult;
import com.srh.cinepass.dto.WebhookResult.WebhookOutcome;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.RewardAccount;
import com.srh.cinepass.entity.RewardTransaction;
import com.srh.cinepass.entity.Seat;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.Ticket;
import com.srh.cinepass.entity.TicketStatus;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.BookingService;
import com.srh.cinepass.service.RazorpayWebhookEventStore;
import com.srh.cinepass.service.RazorpayWebhookService;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Phase 9B: real MySQL 8 / InnoDB transaction and locking tests.
 *
 * <p><strong>This is NOT migration validation.</strong> Hibernate's
 * {@code create-drop} schema generation is used only as a temporary
 * disposable baseline so that the real service transactions and pessimistic
 * locks can be exercised against MySQL instead of H2. Migrations 001 and 002
 * remain additive and incomplete and are reserved for Phase 9C.</p>
 *
 * <p>The class is skipped (not silently redirected to H2) when Docker is not
 * available. When it runs, the datasource points at the container's mapped
 * JDBC port and uses throw-away credentials only.</p>
 */
@ActiveProfiles("mysql-it")
@Testcontainers(disabledWithoutDocker = true)
class MySqlInnoDbTransactionTests extends TicketTestSupport {

    private static final String MYSQL_IMAGE = "mysql:8.0.36";
    private static final String WEBHOOK_SECRET = "test_webhook_secret";
    private static final long AMOUNT_IN_PAISE = 50_000L;

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer(
            DockerImageName.parse(MYSQL_IMAGE))
            .withDatabaseName("cinepass_it")
            .withUsername("cinepass")
            .withPassword("cinepass");

    @DynamicPropertySource
    static void mysqlDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name",
                () -> "com.mysql.cj.jdbc.Driver");
    }

    @Autowired
    private BookingService bookingService;

    @Autowired
    private RazorpayWebhookService webhookService;

    @Autowired
    private RazorpayWebhookEventStore eventStore;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // ------------------------------------------------------------------
    // Proof that the container is real MySQL and the default engine is InnoDB
    // ------------------------------------------------------------------

    @Test
    void runsAgainstRealMySqlWithInnoDb() {
        String version = jdbcTemplate.queryForObject("SELECT VERSION()", String.class);
        String engine = jdbcTemplate.queryForObject(
                "SELECT @@default_storage_engine", String.class);
        String database = jdbcTemplate.queryForObject("SELECT DATABASE()", String.class);

        assertThat(version).startsWith("8.");
        assertThat(engine).isEqualToIgnoringCase("InnoDB");
        assertThat(database).isEqualTo("cinepass_it");
    }

    // ------------------------------------------------------------------
    // 1. Booking row locking: concurrent cancellation + confirmation
    // ------------------------------------------------------------------

    @Test
    void concurrentCancellationAndCapturedPaymentEndsConfirmedPaidWithOneTicket()
            throws Exception {

        testClock.set(LocalDateTime.of(2026, 11, 15, 17, 0));

        Booking booking = pendingBookingWithOrder("order_mysql_race_1");
        Long bookingId = booking.getId();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Callable<Booking> confirmation = () -> {
                start.await(10, TimeUnit.SECONDS);
                return bookingService.confirmPaidBooking(
                        "order_mysql_race_1",
                        "pay_mysql_race_1");
            };

            Callable<Booking> cancellation = () -> {
                start.await(10, TimeUnit.SECONDS);
                return bookingService.cancelPendingBooking(bookingId);
            };

            Future<Booking> confirmationResult = executor.submit(confirmation);
            Future<Booking> cancellationResult = executor.submit(cancellation);

            start.countDown();

            confirmationResult.get(60, TimeUnit.SECONDS);
            cancellationResult.get(60, TimeUnit.SECONDS);

        } finally {
            executor.shutdownNow();
        }

        Booking finalBooking = bookingRepository.findById(bookingId).orElseThrow();

        assertThat(finalBooking.getStatus()).isEqualTo("CONFIRMED");
        assertThat(finalBooking.getStatus()).isNotEqualTo("CANCELLED");
        assertThat(finalBooking.getPaymentStatus()).isEqualTo("PAID");
        assertThat(finalBooking.getRazorpayPaymentId()).isEqualTo("pay_mysql_race_1");

        Ticket ticket = ticketRepository.findByBookingId(bookingId).orElseThrow();

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.BOOKED);
        assertThat(ticket.getCancelledAt()).isNull();
        assertThat(ticketRepository.count()).isEqualTo(1);
    }

    // ------------------------------------------------------------------
    // 2. Seat locking: two competing bookings for the same seat
    // ------------------------------------------------------------------

    @Test
    void competingBookingsForTheSameSeatProduceExactlyOneReservation()
            throws Exception {

        testClock.set(LocalDateTime.of(2026, 11, 15, 17, 0));

        User firstCustomer = createUser("MySQL Seat Race A", "USER");
        User secondCustomer = createUser("MySQL Seat Race B", "USER");
        Movie movie = createMovie("MySQL Seat Race Movie");
        Show show = createShow(movie, showTimeWithinAdmissionWindow());

        Seat seat = new Seat();
        seat.setSeatNumber("S1");
        seat.setShow(show);
        seat = seatRepository.saveAndFlush(seat);

        Long seatId = seat.getId();

        BookingRequest firstRequest = bookingRequest(firstCustomer, show, seatId);
        BookingRequest secondRequest = bookingRequest(secondCustomer, show, seatId);

        AtomicInteger successes = new AtomicInteger();
        AtomicReference<Booking> winner = new AtomicReference<>();
        AtomicReference<Throwable> loser = new AtomicReference<>();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Callable<Void> firstAttempt = () -> {
                start.await(10, TimeUnit.SECONDS);

                try {
                    winner.set(bookingService.createPendingBooking(firstRequest));
                    successes.incrementAndGet();
                } catch (Throwable failure) {
                    loser.set(failure);
                }

                return null;
            };

            Callable<Void> secondAttempt = () -> {
                start.await(10, TimeUnit.SECONDS);

                try {
                    winner.set(bookingService.createPendingBooking(secondRequest));
                    successes.incrementAndGet();
                } catch (Throwable failure) {
                    loser.set(failure);
                }

                return null;
            };

            Future<Void> firstResult = executor.submit(firstAttempt);
            Future<Void> secondResult = executor.submit(secondAttempt);

            start.countDown();

            firstResult.get(60, TimeUnit.SECONDS);
            secondResult.get(60, TimeUnit.SECONDS);

        } finally {
            executor.shutdownNow();
        }

        assertThat(successes.get()).isEqualTo(1);
        assertThat(winner.get()).isNotNull();
        assertThat(loser.get()).isNotNull();
        assertThat(loser.get()).isInstanceOf(IllegalArgumentException.class);
        assertThat(loser.get().getMessage()).contains("already booked or reserved");

        Seat reloaded = seatRepository.findById(seatId).orElseThrow();

        assertThat(reloaded.isPermanentlyBooked()).isFalse();
        assertThat(reloaded.getReservedByBookingId()).isEqualTo(winner.get().getId());
        assertThat(reloaded.getReservedUntil())
                .isAfter(LocalDateTime.now(testClock));

        assertThat(bookingRepository.findAll()).hasSize(1);
    }

    // ------------------------------------------------------------------
    // 3. Webhook event uniqueness and retryable behaviour
    // ------------------------------------------------------------------

    @Test
    void concurrentWebhookEventClaimsAllowOnlyOneWinnerAndLoserGetsRetryableState()
            throws Exception {

        String eventId = "evt_mysql_concurrent_1";

        List<RazorpayWebhookEventStore.Claim> claims = claimConcurrently(eventId);

        long winners = claims.stream()
                .filter(RazorpayWebhookEventStore.Claim::claimed)
                .count();

        assertThat(winners).isEqualTo(1);

        RazorpayWebhookEventStore.Claim loser = claims.stream()
                .filter(claim -> !claim.claimed())
                .findFirst()
                .orElseThrow();

        assertThat(loser.event()).isNotNull();
        assertThat(loser.event().getStatus()).isEqualTo("PROCESSING");

        String payload = "{\"event\":\"payment.captured\",\"payload\":{}}";

        // While the winner is still PROCESSING, a duplicate delivery must be
        // told to retry, never acknowledged with a terminal 200.
        WebhookResult retry = webhookService.handle(
                payload.getBytes(StandardCharsets.UTF_8),
                sign(payload),
                eventId);

        assertThat(retry.status()).isEqualTo(WebhookOutcome.RETRY);

        // Once the winner completes, the duplicate is terminal.
        eventStore.complete(
                eventId,
                WebhookResult.processed("completed", null, eventId),
                null);

        WebhookResult duplicate = webhookService.handle(
                payload.getBytes(StandardCharsets.UTF_8),
                sign(payload),
                eventId);

        assertThat(duplicate.status()).isEqualTo(WebhookOutcome.DUPLICATE);
    }

    @Test
    void completedDuplicateWebhookDeliveryDoesNotIssueASecondTicket()
            throws Exception {

        testClock.set(LocalDateTime.of(2026, 11, 15, 17, 0));

        Booking booking = pendingBookingWithOrder("order_mysql_duplicate_1");

        String payload = capturedPaymentPayload(
                "payment.captured",
                "order_mysql_duplicate_1",
                "pay_mysql_duplicate_1",
                AMOUNT_IN_PAISE,
                "INR");

        String signature = sign(payload);
        String eventId = "evt_mysql_duplicate_1";

        WebhookResult first = webhookService.handle(
                payload.getBytes(StandardCharsets.UTF_8),
                signature,
                eventId);

        assertThat(first.status()).isEqualTo(WebhookOutcome.PROCESSED);
        assertThat(ticketRepository.count()).isEqualTo(1);

        WebhookResult second = webhookService.handle(
                payload.getBytes(StandardCharsets.UTF_8),
                signature,
                eventId);

        assertThat(second.status()).isEqualTo(WebhookOutcome.DUPLICATE);
        assertThat(ticketRepository.count()).isEqualTo(1);

        Booking confirmed = bookingRepository.findById(booking.getId()).orElseThrow();

        assertThat(confirmed.getStatus()).isEqualTo("CONFIRMED");
        assertThat(confirmed.getPaymentStatus()).isEqualTo("PAID");
    }

    // ------------------------------------------------------------------
    // 4. Late payment recovery on MySQL
    // ------------------------------------------------------------------

    @Test
    void cancelledBookingThenCapturedPaymentRecoversFreeSeatsAndIssuesOneTicket() {
        testClock.set(LocalDateTime.of(2026, 11, 15, 17, 0));

        User customer = createUser("MySQL Late Capture Customer", "USER");
        Movie movie = createMovie("MySQL Late Capture Movie");
        Show show = createShow(movie, showTimeWithinAdmissionWindow());

        Booking booking = createBooking(customer, show, "PENDING", "PENDING");
        booking.setRazorpayOrderId("order_mysql_late_capture_1");
        bookingRepository.saveAndFlush(booking);
        booking = reserveSeatsForPayment(booking);

        Long bookingId = booking.getId();
        String orderId = booking.getRazorpayOrderId();
        Double totalAmount = booking.getTotalAmount();

        Booking cancelled = bookingService.cancelPendingBooking(bookingId);

        assertThat(cancelled.getStatus()).isEqualTo("CANCELLED");
        assertThat(cancelled.getPaymentStatus()).isEqualTo("FAILED");
        assertThat(cancelled.getRazorpayOrderId()).isEqualTo(orderId);
        assertThat(cancelled.getTotalAmount()).isEqualTo(totalAmount);
        assertThat(cancelled.getReservationExpiresAt()).isNull();

        for (Seat seat : seatRepository.findByShowIdOrderByIdAsc(show.getId())) {
            assertThat(seat.isPermanentlyBooked()).isFalse();
            assertThat(seat.getReservedByBookingId()).isNull();
            assertThat(seat.getReservedUntil()).isNull();
        }

        Booking confirmed = bookingService.confirmPaidBooking(
                orderId,
                "pay_mysql_late_capture_1");

        assertThat(confirmed.getStatus()).isEqualTo("CONFIRMED");
        assertThat(confirmed.getPaymentStatus()).isEqualTo("PAID");
        assertThat(confirmed.getPaymentRecoveryStatus())
                .isEqualTo(BookingService.RECOVERY_RECOVERED);
        assertThat(confirmed.getRazorpayPaymentId())
                .isEqualTo("pay_mysql_late_capture_1");
        assertThat(confirmed.getRazorpayOrderId()).isEqualTo(orderId);
        assertThat(confirmed.getTotalAmount()).isEqualTo(totalAmount);

        for (Seat seat : seatRepository.findByShowIdOrderByIdAsc(show.getId())) {
            assertThat(seat.isPermanentlyBooked()).isTrue();
            assertThat(seat.getReservedByBookingId()).isNull();
            assertThat(seat.getReservedUntil()).isNull();
        }

        List<Ticket> tickets = ticketRepository.findAll();

        assertThat(tickets).hasSize(1);
        assertThat(tickets.get(0).getBooking().getId()).isEqualTo(bookingId);
        assertThat(tickets.get(0).getStatus()).isEqualTo(TicketStatus.BOOKED);
        assertThat(tickets.get(0).getCancelledAt()).isNull();

        bookingService.confirmPaidBooking(orderId, "pay_mysql_late_capture_1");

        assertThat(ticketRepository.count()).isEqualTo(1);
    }

    @Test
    void cancelledBookingThenCapturedPaymentWithResoldSeatsParksForManualReview() {
        testClock.set(LocalDateTime.of(2026, 11, 15, 17, 0));

        User firstCustomer = createUser("MySQL Resold First", "USER");
        User secondCustomer = createUser("MySQL Resold Second", "USER");
        Movie movie = createMovie("MySQL Resold Late Capture Movie");
        Show show = createShow(movie, showTimeWithinAdmissionWindow());

        Booking first = createBooking(firstCustomer, show, "PENDING", "PENDING");
        first.setRazorpayOrderId("order_mysql_late_resold_1");
        bookingRepository.saveAndFlush(first);
        first = reserveSeatsForPayment(first);

        Long firstBookingId = first.getId();
        String firstOrderId = first.getRazorpayOrderId();

        Booking firstCancelled = bookingService.cancelPendingBooking(firstBookingId);

        assertThat(firstCancelled.getStatus()).isEqualTo("CANCELLED");
        assertThat(firstCancelled.getPaymentStatus()).isEqualTo("FAILED");

        Booking second = createBooking(secondCustomer, show, "PENDING", "PENDING");
        second = reserveExistingSeatsFor(second);

        Long secondBookingId = second.getId();
        LocalDateTime secondReservationExpiry = second.getReservationExpiresAt();

        assertThat(secondReservationExpiry).isNotNull();

        Booking reviewed = bookingService.confirmPaidBooking(
                firstOrderId,
                "pay_mysql_late_resold_1");

        assertThat(reviewed.getStatus()).isEqualTo("PAYMENT_REVIEW");
        assertThat(reviewed.getPaymentStatus()).isEqualTo("PAID");
        assertThat(reviewed.getPaymentRecoveryStatus())
                .isEqualTo(BookingService.RECOVERY_MANUAL_REVIEW);
        assertThat(reviewed.getRazorpayPaymentId())
                .isEqualTo("pay_mysql_late_resold_1");
        assertThat(reviewed.getPaymentRecoveryReason()).contains("no longer available");

        assertThat(ticketRepository.findByBookingId(firstBookingId)).isEmpty();
        assertThat(ticketRepository.count()).isZero();

        for (Seat seat : seatRepository.findByShowIdOrderByIdAsc(show.getId())) {
            assertThat(seat.isPermanentlyBooked()).isFalse();
            assertThat(seat.getReservedByBookingId()).isEqualTo(secondBookingId);
            assertThat(seat.getReservedUntil()).isEqualTo(secondReservationExpiry);
        }

        Booking reloadedSecond = bookingRepository.findById(secondBookingId).orElseThrow();

        assertThat(reloadedSecond.getStatus()).isEqualTo("PENDING");
        assertThat(reloadedSecond.getPaymentStatus()).isEqualTo("PENDING");
        assertThat(reloadedSecond.getReservationExpiresAt())
                .isEqualTo(secondReservationExpiry);
    }

    // ------------------------------------------------------------------
    // 5. Reward-account creation on the first paid confirmation
    //
    // Regression guard for the InnoDB gap-lock self-deadlock: a
    // PESSIMISTIC_WRITE read of a missing reward account locked the gap that
    // the REQUIRES_NEW initializer had to insert into, so confirmation died
    // with "Lock wait timeout exceeded" after ~50s.
    // ------------------------------------------------------------------

    @Test
    void firstPaymentConfirmationCreatesRewardAccountWithoutLockWait() {
        testClock.set(LocalDateTime.of(2026, 11, 15, 17, 0));

        Booking booking = pendingBookingWithOrder("order_mysql_reward_first_1");
        Long userId = Long.parseLong(booking.getUserId());

        long startedAt = System.nanoTime();

        Booking confirmed = bookingService.confirmPaidBooking(
                "order_mysql_reward_first_1",
                "pay_mysql_reward_first_1");

        long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000;

        assertThat(confirmed.getStatus()).isEqualTo("CONFIRMED");
        assertThat(confirmed.getPaymentStatus()).isEqualTo("PAID");
        assertThat(elapsedMillis)
                .as("reward account creation must not wait for innodb_lock_wait_timeout")
                .isLessThan(20_000L);

        RewardAccount account = rewardAccountRepository
                .findByUserId(userId)
                .orElseThrow();

        assertThat(account.getAvailablePoints()).isPositive();
        assertThat(rewardTransactionRepository
                .findByIdempotencyKey("EARN:BOOKING:" + confirmed.getId()))
                .isPresent();
    }

    @Test
    void concurrentFirstConfirmationsForTheSameCustomerCreditEachBookingOnce()
            throws Exception {

        testClock.set(LocalDateTime.of(2026, 11, 15, 17, 0));

        User customer = createUser("MySQL Reward Race Customer", "USER");
        Booking first = pendingBookingForUser(customer, "order_mysql_reward_race_a");
        Booking second = pendingBookingForUser(customer, "order_mysql_reward_race_b");

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Future<Booking> firstResult = executor.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return bookingService.confirmPaidBooking(
                        "order_mysql_reward_race_a", "pay_mysql_reward_race_a");
            });

            Future<Booking> secondResult = executor.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return bookingService.confirmPaidBooking(
                        "order_mysql_reward_race_b", "pay_mysql_reward_race_b");
            });

            start.countDown();

            assertThat(firstResult.get(60, TimeUnit.SECONDS).getStatus())
                    .isEqualTo("CONFIRMED");
            assertThat(secondResult.get(60, TimeUnit.SECONDS).getStatus())
                    .isEqualTo("CONFIRMED");
        } finally {
            executor.shutdownNow();
        }

        assertThat(rewardAccountRepository.findAll()).hasSize(1);

        RewardAccount account = rewardAccountRepository
                .findByUserId(customer.getId())
                .orElseThrow();

        List<RewardTransaction> earnings = rewardTransactionRepository.findAll().stream()
                .filter(tx -> "EARN".equals(tx.getType()))
                .toList();

        assertThat(earnings)
                .extracting(RewardTransaction::getIdempotencyKey)
                .containsExactlyInAnyOrder(
                        "EARN:BOOKING:" + first.getId(),
                        "EARN:BOOKING:" + second.getId());

        int expectedPoints = earnings.stream()
                .mapToInt(RewardTransaction::getPoints)
                .sum();

        assertThat(account.getAvailablePoints()).isEqualTo(expectedPoints);
    }

    // ------------------------------------------------------------------
    // 6. Seat-reservation lifecycle and lock release against real InnoDB
    // ------------------------------------------------------------------

    @Test
    void expiredReservationCanBeReclaimedByAnotherCustomer() {
        testClock.set(LocalDateTime.of(2026, 11, 15, 17, 0));

        User firstCustomer = createUser("MySQL Expiry First", "USER");
        User secondCustomer = createUser("MySQL Expiry Second", "USER");
        Movie movie = createMovie("MySQL Expiry Movie");
        Show show = createShow(movie, showTimeWithinAdmissionWindow());
        Seat seat = createSeat(show, "S1");

        Booking first = bookingService.createPendingBooking(
                bookingRequest(firstCustomer, show, seat.getId()));

        assertThat(first.getStatus()).isEqualTo("PENDING");
        assertThat(first.getReservationExpiresAt())
                .isEqualTo(LocalDateTime.now(testClock).plusMinutes(10));

        assertThatThrownBy(() -> bookingService.createPendingBooking(
                bookingRequest(secondCustomer, show, seat.getId())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already booked or reserved");

        // The 10-minute reservation window lapses.
        testClock.set(LocalDateTime.now(testClock).plusMinutes(11));

        Booking second = bookingService.createPendingBooking(
                bookingRequest(secondCustomer, show, seat.getId()));

        Seat reclaimed = seatRepository.findById(seat.getId()).orElseThrow();

        assertThat(reclaimed.isPermanentlyBooked()).isFalse();
        assertThat(reclaimed.getReservedByBookingId()).isEqualTo(second.getId());
        assertThat(reclaimed.getReservedUntil()).isEqualTo(second.getReservationExpiresAt());
        assertThat(bookingRepository.findAll()).hasSize(2);
    }

    @Test
    void rejectedBookingRollsBackAndReleasesItsLocks() {
        testClock.set(LocalDateTime.of(2026, 11, 15, 17, 0));

        User firstCustomer = createUser("MySQL Rollback First", "USER");
        User secondCustomer = createUser("MySQL Rollback Second", "USER");
        Movie movie = createMovie("MySQL Rollback Movie");
        Show show = createShow(movie, showTimeWithinAdmissionWindow());
        Seat seat = createSeat(show, "S1");

        Booking first = bookingService.createPendingBooking(
                bookingRequest(firstCustomer, show, seat.getId()));

        assertThatThrownBy(() -> bookingService.createPendingBooking(
                bookingRequest(secondCustomer, show, seat.getId())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already booked or reserved");

        // The rejected attempt left no booking row and no half-applied seat
        // reservation behind, and it did not keep the seat row locked.
        assertThat(bookingRepository.findAll()).hasSize(1);
        assertThat(seatRepository.findById(seat.getId()).orElseThrow()
                .getReservedByBookingId()).isEqualTo(first.getId());

        bookingService.cancelPendingBooking(first.getId());

        Booking second = bookingService.createPendingBooking(
                bookingRequest(secondCustomer, show, seat.getId()));

        assertThat(seatRepository.findById(seat.getId()).orElseThrow()
                .getReservedByBookingId()).isEqualTo(second.getId());
    }

    @Test
    void differentCustomersReserveDifferentSeatsConcurrently() throws Exception {
        testClock.set(LocalDateTime.of(2026, 11, 15, 17, 0));

        User firstCustomer = createUser("MySQL Parallel First", "USER");
        User secondCustomer = createUser("MySQL Parallel Second", "USER");
        Movie movie = createMovie("MySQL Parallel Movie");
        Show show = createShow(movie, showTimeWithinAdmissionWindow());
        Seat firstSeat = createSeat(show, "S1");
        Seat secondSeat = createSeat(show, "S2");

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Future<Booking> firstResult = executor.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return bookingService.createPendingBooking(
                        bookingRequest(firstCustomer, show, firstSeat.getId()));
            });

            Future<Booking> secondResult = executor.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return bookingService.createPendingBooking(
                        bookingRequest(secondCustomer, show, secondSeat.getId()));
            });

            start.countDown();

            Booking first = firstResult.get(60, TimeUnit.SECONDS);
            Booking second = secondResult.get(60, TimeUnit.SECONDS);

            assertThat(first.getStatus()).isEqualTo("PENDING");
            assertThat(second.getStatus()).isEqualTo("PENDING");
            assertThat(seatRepository.findById(firstSeat.getId()).orElseThrow()
                    .getReservedByBookingId()).isEqualTo(first.getId());
            assertThat(seatRepository.findById(secondSeat.getId()).orElseThrow()
                    .getReservedByBookingId()).isEqualTo(second.getId());
        } finally {
            executor.shutdownNow();
        }

        assertThat(bookingRepository.findAll()).hasSize(2);
    }

    @Test
    void concurrentMultiSeatReservationsInOppositeOrderDoNotDeadlock() throws Exception {
        testClock.set(LocalDateTime.of(2026, 11, 15, 17, 0));

        User firstCustomer = createUser("MySQL Opposite First", "USER");
        User secondCustomer = createUser("MySQL Opposite Second", "USER");
        Movie movie = createMovie("MySQL Opposite Movie");
        Show show = createShow(movie, showTimeWithinAdmissionWindow());
        Seat firstSeat = createSeat(show, "S1");
        Seat secondSeat = createSeat(show, "S2");
        Seat thirdSeat = createSeat(show, "S3");

        // Deliberately opposite request order: the service must sort seat IDs
        // ascending before locking so the two transactions cannot deadlock.
        BookingRequest firstRequest = bookingRequest(firstCustomer, show,
                List.of(thirdSeat.getId(), firstSeat.getId()));
        BookingRequest secondRequest = bookingRequest(secondCustomer, show,
                List.of(firstSeat.getId(), thirdSeat.getId()));

        AtomicInteger successes = new AtomicInteger();
        AtomicReference<Throwable> failure = new AtomicReference<>();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);

        long startedAt = System.nanoTime();

        try {
            for (BookingRequest request : List.of(firstRequest, secondRequest)) {
                executor.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    try {
                        bookingService.createPendingBooking(request);
                        successes.incrementAndGet();
                    } catch (Throwable throwable) {
                        failure.set(throwable);
                    }
                    return null;
                });
            }

            start.countDown();

            // Wait for both attempts to finish rather than for a result, so a
            // deadlock would show up as a timeout instead of a silent pass.
            executor.shutdown();
            assertThat(executor.awaitTermination(60, TimeUnit.SECONDS)).isTrue();
        } finally {
            executor.shutdownNow();
        }

        long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000;

        assertThat(successes.get()).isEqualTo(1);
        assertThat(failure.get()).isInstanceOf(IllegalArgumentException.class);
        assertThat(elapsedMillis)
                .as("ascending seat locking must not deadlock")
                .isLessThan(45_000L);

        List<Seat> seats = seatRepository.findByShowIdOrderByIdAsc(show.getId());
        Set<Long> reservedBy = new java.util.HashSet<>();

        for (Seat seat : seats) {
            if (seat.getReservedByBookingId() != null) {
                reservedBy.add(seat.getReservedByBookingId());
            }
        }

        assertThat(reservedBy).hasSize(1);
        assertThat(bookingRepository.findAll()).hasSize(1);
    }

    @Test
    void repeatedCapturedPaymentConfirmationCreditsRewardsOnlyOnce() {
        testClock.set(LocalDateTime.of(2026, 11, 15, 17, 0));

        Booking booking = pendingBookingWithOrder("order_mysql_reward_dup_1");
        Long userId = Long.parseLong(booking.getUserId());

        bookingService.confirmPaidBooking(
                "order_mysql_reward_dup_1", "pay_mysql_reward_dup_1");

        int pointsAfterFirst = rewardAccountRepository
                .findByUserId(userId)
                .orElseThrow()
                .getAvailablePoints();

        Booking duplicate = bookingService.confirmPaidBooking(
                "order_mysql_reward_dup_1", "pay_mysql_reward_dup_1");

        assertThat(pointsAfterFirst).isPositive();
        assertThat(duplicate.getStatus()).isEqualTo("CONFIRMED");
        assertThat(ticketRepository.count()).isEqualTo(1);
        assertThat(rewardTransactionRepository.findAll()).hasSize(1);
        assertThat(rewardAccountRepository
                .findByUserId(userId)
                .orElseThrow()
                .getAvailablePoints()).isEqualTo(pointsAfterFirst);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private List<RazorpayWebhookEventStore.Claim> claimConcurrently(String eventId)
            throws Exception {

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Callable<RazorpayWebhookEventStore.Claim> claim = () -> {
                start.await(10, TimeUnit.SECONDS);
                return eventStore.claim(eventId, "payment.captured");
            };

            Future<RazorpayWebhookEventStore.Claim> first = executor.submit(claim);
            Future<RazorpayWebhookEventStore.Claim> second = executor.submit(claim);

            start.countDown();

            return List.of(
                    first.get(60, TimeUnit.SECONDS),
                    second.get(60, TimeUnit.SECONDS));

        } finally {
            executor.shutdownNow();
        }
    }

    private Booking pendingBookingWithOrder(String orderId) {
        User customer = createUser("MySQL Webhook Customer " + orderId, "USER");
        Movie movie = createMovie("MySQL Webhook Movie " + orderId);
        Show show = createShow(movie, showTimeWithinAdmissionWindow());

        Booking booking = createBooking(customer, show, "PENDING", "PENDING");
        booking.setRazorpayOrderId(orderId);
        bookingRepository.saveAndFlush(booking);

        return reserveSeatsForPayment(booking);
    }

    private BookingRequest bookingRequest(User user, Show show, Long seatId) {
        return bookingRequest(user, show, List.of(seatId));
    }

    private BookingRequest bookingRequest(User user, Show show, List<Long> seatIds) {
        BookingRequest request = new BookingRequest();
        request.setUserId(String.valueOf(user.getId()));
        request.setUserEmail(user.getEmail());
        request.setShowId(show.getId());
        request.setSeatIds(seatIds);

        return request;
    }

    private Seat createSeat(Show show, String seatNumber) {
        Seat seat = new Seat();
        seat.setSeatNumber(seatNumber);
        seat.setShow(show);

        return seatRepository.saveAndFlush(seat);
    }

    /**
     * A pending booking for an existing customer on its own show, so parallel
     * confirmations for the same user do not contend for the same seat rows.
     */
    private Booking pendingBookingForUser(User customer, String orderId) {
        Movie movie = createMovie("MySQL Reward Race Movie " + orderId);
        Show show = createShow(movie, showTimeWithinAdmissionWindow());

        Booking booking = createBooking(customer, show, "PENDING", "PENDING");
        booking.setRazorpayOrderId(orderId);
        bookingRepository.saveAndFlush(booking);

        return reserveSeatsForPayment(booking);
    }

    private Booking reserveExistingSeatsFor(Booking booking) {
        LocalDateTime expiresAt = LocalDateTime.now(testClock).plusMinutes(10);

        booking.setReservationExpiresAt(expiresAt);
        Booking saved = bookingRepository.saveAndFlush(booking);

        List<Seat> seats = seatRepository.findByShowIdOrderByIdAsc(
                saved.getShow().getId());

        for (Seat seat : seats) {
            if (saved.getSeatNumbers().contains(seat.getSeatNumber())) {
                seat.setReservedByBookingId(saved.getId());
                seat.setReservedUntil(expiresAt);
            }
        }

        seatRepository.saveAllAndFlush(seats);

        return saved;
    }

    private String capturedPaymentPayload(
            String event,
            String orderId,
            String paymentId,
            long amount,
            String currency) {

        return """
                {"entity":"event","account_id":"acc_test","event":"%s","contains":["payment"],
                 "payload":{"payment":{"entity":{"id":"%s","entity":"payment","amount":%d,
                 "currency":"%s","status":"captured","order_id":"%s","method":"card"}}},
                 "created_at":1700000000}
                """.formatted(event, paymentId, amount, currency, orderId);
    }

    private String sign(String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(
                WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"));

        return HexFormat.of().formatHex(
                mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }
}
