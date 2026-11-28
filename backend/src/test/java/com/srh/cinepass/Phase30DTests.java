package com.srh.cinepass;

import com.srh.cinepass.dto.CancelBookingRequest;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.BookingCancellationUnit;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.RewardCoupon;
import com.srh.cinepass.entity.RewardRedemption;
import com.srh.cinepass.entity.RewardTransaction;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.repository.RewardCouponRepository;
import com.srh.cinepass.repository.RewardRedemptionRepository;
import com.srh.cinepass.repository.RewardTransactionRepository;
import com.srh.cinepass.service.BookingService;
import com.srh.cinepass.service.CancellationService;
import com.srh.cinepass.service.RazorpayWebhookProcessor;
import com.srh.cinepass.service.RewardService;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Phase 30D — reward, coupon and cancellation accounting invariants. */
class Phase30DTests extends TicketTestSupport {

    private static final LocalDateTime SHOW = LocalDateTime.of(2026, 11, 20, 18, 0);

    @Autowired private BookingService bookingService;
    @Autowired private CancellationService cancellationService;
    @Autowired private RewardService rewardService;
    @Autowired private TicketVerificationService verificationService;
    @Autowired private RazorpayWebhookProcessor webhookProcessor;

    private Booking booking(User customer, int seats, double amount) {
        testClock.set(SHOW.minusHours(6));
        Movie movie = createMovie("30D Movie");
        Show show = createShow(movie, SHOW);
        Booking b = createBooking(customer, show, "PENDING", "PENDING");
        List<String> seatNumbers = new ArrayList<>();
        for (int i = 1; i <= seats; i++) seatNumbers.add("C" + i);
        b.setSeatNumbers(seatNumbers);
        b.setNumberOfSeats(seats);
        b.setTotalAmount(amount);
        b = bookingRepository.saveAndFlush(b);
        b.setRazorpayOrderId("order_30d_" + b.getId());
        b = bookingRepository.saveAndFlush(b);
        reserveSeatsForPayment(b);
        return bookingRepository.findById(bookingService.confirmPaidBooking(
                b.getRazorpayOrderId(), "pay_30d_" + b.getId()).getId()).orElseThrow();
    }

    private List<BookingCancellationUnit> units(Booking b) {
        return bookingCancellationUnitRepository.findAllByBookingId(b.getId());
    }

    private CancelBookingRequest select(Booking b, int... indices) {
        List<Long> ids = new ArrayList<>();
        List<BookingCancellationUnit> all = units(b);
        for (int index : indices) ids.add(all.get(index).getId());
        CancelBookingRequest request = new CancelBookingRequest();
        request.setTicketIds(ids);
        return request;
    }

    private void cancel(Booking b, User customer, CancelBookingRequest request, String key) {
        cancellationService.cancel(b.getId(), String.valueOf(customer.getId()), request, key);
    }

    private void seedEarn(Booking b, User customer, int points) {
        var account = rewardService.getOrCreateAccount(customer.getId());
        account.setAvailablePoints(points);
        account.setLifetimePoints(points);
        rewardAccountRepository.saveAndFlush(account);

        RewardTransaction earn = new RewardTransaction();
        earn.setUserId(customer.getId());
        earn.setType("EARN");
        earn.setPoints(points);
        earn.setBalanceAfter(points);
        earn.setReferenceType("BOOKING");
        earn.setReferenceId(String.valueOf(b.getId()));
        earn.setIdempotencyKey("EARN:BOOKING:" + b.getId());
        earn.setCreatedAt(LocalDateTime.now(testClock));
        rewardTransactionRepository.saveAndFlush(earn);
    }

    private RewardRedemption seedRedemption(Booking b, User customer, int points, String couponCode) {
        RewardRedemption redemption = new RewardRedemption();
        redemption.setUserId(customer.getId());
        redemption.setPointsSpent(points);
        redemption.setDiscountAmount(points / 10.0);
        redemption.setStatus("CONSUMED");
        redemption.setBookingId(b.getId());
        redemption.setCouponCode(couponCode);
        redemption.setIdempotencyKey("REDEEM:BOOKING:" + b.getId());
        redemption.setCreatedAt(LocalDateTime.now(testClock));
        redemption.setUpdatedAt(LocalDateTime.now(testClock));
        return rewardRedemptionRepository.saveAndFlush(redemption);
    }

    private int pointsOfType(Booking b, String type) {
        return rewardTransactionRepository
                .findByReferenceTypeAndReferenceId("BOOKING", String.valueOf(b.getId()))
                .stream().filter(tx -> type.equals(tx.getType()))
                .mapToInt(tx -> Math.abs(tx.getPoints())).sum();
    }

    private long countOfType(Booking b, String type) {
        return rewardTransactionRepository
                .findByReferenceTypeAndReferenceId("BOOKING", String.valueOf(b.getId()))
                .stream().filter(tx -> type.equals(tx.getType())).count();
    }

    private RewardCoupon coupon(String code, int maxRedemptions, int current) {
        RewardCoupon coupon = new RewardCoupon();
        coupon.setCode(code);
        coupon.setDiscountType("FLAT");
        coupon.setDiscountValue(50.0);
        coupon.setPointsCost(0);
        coupon.setMaxRedemptions(maxRedemptions);
        coupon.setCurrentRedemptions(current);
        coupon.setActive(true);
        coupon.setCreatedAt(LocalDateTime.now(testClock));
        return rewardCouponRepository.saveAndFlush(coupon);
    }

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
    // Earned points reversal
    // ---------------------------------------------------------------

    @Test
    void fourSeatEarnedReversalIsOrderIndependentAndExact() {
        int[][] sequences = {{1, 1, 1, 1}, {2, 1, 1}, {1, 2, 1}, {4}};
        for (int i = 0; i < sequences.length; i++) {
            User customer = createUser("Earn Seq " + i, "USER");
            Booking b = booking(customer, 4, 50.0); // below earn threshold: no auto EARN
            seedEarn(b, customer, 101);

            int[] steps = sequences[i];
            int cursor = 0;
            for (int cancelled : steps) {
                List<Integer> chosen = new ArrayList<>();
                for (int k = 0; k < cancelled; k++) chosen.add(cursor++);
                int[] indices = chosen.stream().mapToInt(Integer::intValue).toArray();
                cancel(b, customer, select(b, indices), "earn-seq-" + i + "-" + cursor);
            }

            assertThat(pointsOfType(b, "REVERSAL")).as("sequence %d", i).isEqualTo(101);
            assertThat(rewardAccountRepository.findByUserId(customer.getId()).orElseThrow()
                    .getAvailablePoints()).as("balance sequence %d", i).isZero();
            assertThat(rewardAccountRepository.findByUserId(customer.getId()).orElseThrow()
                    .getLifetimePoints()).as("lifetime sequence %d", i).isZero();
        }
    }

    @Test
    void repeatedCancellationNeverReversesTwice() {
        User customer = createUser("Earn Repeat", "USER");
        Booking b = booking(customer, 4, 50.0);
        seedEarn(b, customer, 10);

        CancelBookingRequest request = select(b, 0);
        cancel(b, customer, request, "repeat-key");
        cancel(b, customer, request, "repeat-key");
        assertThatThrownBy(() -> cancel(b, customer, request, "different-key"))
                .isInstanceOf(com.srh.cinepass.exception.CancellationException.class);

        assertThat(pointsOfType(b, "REVERSAL")).isEqualTo(3); // round(10 * 1 / 4)
    }

    // ---------------------------------------------------------------
    // Redeemed points restoration
    // ---------------------------------------------------------------

    @Test
    void oddPointTotalsRestoreExactlyOnceAcrossPartials() {
        int[] totals = {1, 3, 7, 11, 101};
        for (int points : totals) {
            User customer = createUser("Restore " + points, "USER");
            Booking b = booking(customer, 4, 50.0);
            seedRedemption(b, customer, points, null);
            var account = rewardService.getOrCreateAccount(customer.getId());
            account.setAvailablePoints(0);
            rewardAccountRepository.saveAndFlush(account);

            for (int i = 0; i < 4; i++) {
                cancel(b, customer, select(b, i), "restore-" + points + "-" + i);
            }

            assertThat(pointsOfType(b, "REDEEM_RESTORE")).as("points %d", points).isEqualTo(points);
            assertThat(rewardAccountRepository.findByUserId(customer.getId())
                    .orElseThrow().getAvailablePoints()).as("balance %d", points).isEqualTo(points);
        }
    }

    @Test
    void fullCancellationAfterPartialsRestoresOnlyRemainder() {
        User customer = createUser("Restore Mixed", "USER");
        Booking b = booking(customer, 4, 50.0);
        seedRedemption(b, customer, 7, null);

        cancel(b, customer, select(b, 0), "mixed-1");
        cancel(b, customer, select(b, 1), "mixed-2");
        cancel(b, customer, select(b, 2, 3), "mixed-full");

        assertThat(pointsOfType(b, "REDEEM_RESTORE")).isEqualTo(7);
    }

    @Test
    void zeroPointBookingsCreateNoAccountingEntries() {
        User customer = createUser("Zero Points", "USER");
        Booking b = booking(customer, 2, 50.0);
        cancel(b, customer, select(b, 0), "zero-1");
        cancel(b, customer, select(b, 1), "zero-2");
        assertThat(rewardTransactionRepository.findByReferenceTypeAndReferenceId(
                "BOOKING", String.valueOf(b.getId()))).isEmpty();
    }

    // ---------------------------------------------------------------
    // Coupon restoration
    // ---------------------------------------------------------------

    @Test
    void couponRestoresOnFullCancellationOnlyWithDefaultPerUserLimit() {
        User customer = createUser("Coupon Full", "USER");
        Booking b = booking(customer, 2, 500.0);
        RewardCoupon c = coupon("CPFULL", 1, 1);
        seedRedemption(b, customer, 100, c.getCode());

        cancel(b, customer, select(b, 0), "coupon-partial");
        assertThat(rewardCouponRepository.findByCode(c.getCode()).orElseThrow()
                .getCurrentRedemptions()).isEqualTo(1);
        assertThat(countOfType(b, "COUPON_RESTORE")).isZero();

        cancel(b, customer, select(b, 1), "coupon-full");
        assertThat(rewardCouponRepository.findByCode(c.getCode()).orElseThrow()
                .getCurrentRedemptions()).isZero();
        assertThat(countOfType(b, "COUPON_RESTORE")).isEqualTo(1);
    }

    @Test
    void expiredCouponIsNotRestored() {
        User customer = createUser("Coupon Expired", "USER");
        Booking b = booking(customer, 2, 500.0);
        RewardCoupon c = coupon("CPEXPIRED", 10, 1);
        c.setExpiresAt(LocalDateTime.now(testClock).minusDays(1));
        rewardCouponRepository.saveAndFlush(c);
        seedRedemption(b, customer, 100, c.getCode());

        cancel(b, customer, select(b, 0, 1), "coupon-expired");

        assertThat(rewardCouponRepository.findByCode(c.getCode()).orElseThrow()
                .getCurrentRedemptions()).isEqualTo(1);
        assertThat(countOfType(b, "COUPON_RESTORE")).isZero();
    }

    @Test
    void globalLimitOfOneDoesNotBlockRestoringItsOwnUsage() {
        User customer = createUser("Coupon Global", "USER");
        Booking b = booking(customer, 2, 500.0);
        RewardCoupon c = coupon("CPGLOBAL", 1, 1);
        seedRedemption(b, customer, 100, c.getCode());

        cancel(b, customer, select(b, 0, 1), "coupon-global");

        assertThat(rewardCouponRepository.findByCode(c.getCode()).orElseThrow()
                .getCurrentRedemptions()).isZero();
        assertThat(countOfType(b, "COUPON_RESTORE")).isEqualTo(1);
    }

    @Test
    void concurrentCouponRestorationIsIdempotent() throws Exception {
        User customer = createUser("Coupon Race", "USER");
        Booking b = booking(customer, 2, 500.0);
        RewardCoupon c = coupon("CPRACE", 10, 1);
        seedRedemption(b, customer, 100, c.getCode());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<?> first = pool.submit(() -> {
                start.await();
                rewardService.restoreCouponForFullCancellation(b.getId(), "race-1");
                return null;
            });
            Future<?> second = pool.submit(() -> {
                start.await();
                rewardService.restoreCouponForFullCancellation(b.getId(), "race-2");
                return null;
            });
            start.countDown();
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(countOfType(b, "COUPON_RESTORE")).isEqualTo(1);
        assertThat(rewardCouponRepository.findByCode(c.getCode()).orElseThrow()
                .getCurrentRedemptions()).isZero();
    }

    // ---------------------------------------------------------------
    // Payment/admission interactions and consistency
    // ---------------------------------------------------------------

    @Test
    void duplicateLatePaymentWebhookAfterCancellationChangesNoAccounting() {
        User customer = createUser("Webhook Accounting", "USER");
        Booking b = booking(customer, 2, 50.0);
        seedEarn(b, customer, 10);
        cancel(b, customer, select(b, 0, 1), "webhook-accounting");

        long before = rewardTransactionRepository.count();
        JSONObject event = capturedEvent(b.getRazorpayOrderId(), "pay_late_30d", 5000);
        webhookProcessor.process("evt_30d_1", "payment.captured", event);
        webhookProcessor.process("evt_30d_2", "payment.captured", event);

        assertThat(bookingRepository.findById(b.getId()).orElseThrow().getStatus())
                .isNotEqualTo("CONFIRMED");
        assertThat(rewardTransactionRepository.count()).isEqualTo(before);
    }

    @Test
    void admittedSeatCannotBeCancelledOrReversePoints() {
        User customer = createUser("Admitted Seat", "USER");
        User staff = createUser("Admitted Staff", "STAFF");
        Booking b = booking(customer, 2, 50.0);
        seedEarn(b, customer, 10);
        String seat = units(b).get(0).getSeatNumber();
        testClock.set(SHOW.minusHours(1));
        verificationService.admitSeat(
                ticketRepository.findByBookingId(b.getId()).orElseThrow().getVerificationToken(),
                seat, "req-30d", staff);
        testClock.set(SHOW.minusHours(6));

        assertThatThrownBy(() -> cancel(b, customer, select(b, 0), "cancel-admitted"))
                .isInstanceOf(com.srh.cinepass.exception.CancellationException.class);
        assertThat(pointsOfType(b, "REVERSAL")).isZero();
    }

    @Test
    void ledgerBalanceRemainsConsistentForMixedAccounting() {
        User customer = createUser("Ledger Consistency", "USER");
        Booking b = booking(customer, 4, 50.0);
        seedEarn(b, customer, 11);
        seedRedemption(b, customer, 7, null);

        cancel(b, customer, select(b, 0), "ledger-1");
        cancel(b, customer, select(b, 1, 2), "ledger-2");
        cancel(b, customer, select(b, 3), "ledger-3");

        var ledger = rewardTransactionRepository
                .findByReferenceTypeAndReferenceId("BOOKING", String.valueOf(b.getId()));
        int net = ledger.stream().mapToInt(RewardTransaction::getPoints).sum();
        var account = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow();
        // EARN seed (11) minus reversals (11) plus restoration (7) = 7 available.
        assertThat(account.getAvailablePoints()).isEqualTo(7);
        assertThat(account.getAvailablePoints()).isEqualTo(net);
        assertThat(pointsOfType(b, "REVERSAL")).isEqualTo(11);
        assertThat(pointsOfType(b, "REDEEM_RESTORE")).isEqualTo(7);
    }

    @Test
    void concurrentCancellationAccountingDoesNotDoubleCount() throws Exception {
        User customer = createUser("Concurrent Accounting", "USER");
        Booking b = booking(customer, 4, 50.0);
        seedEarn(b, customer, 101);
        seedRedemption(b, customer, 101, null);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<?> first = pool.submit(() -> {
                start.await();
                cancel(b, customer, select(b, 0, 1), "conc-1");
                return null;
            });
            Future<?> second = pool.submit(() -> {
                start.await();
                try {
                    cancel(b, customer, select(b, 2, 3), "conc-2");
                } catch (RuntimeException ignored) {
                    // A serialized loser is acceptable; totals are asserted below.
                }
                return null;
            });
            start.countDown();
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(pointsOfType(b, "REVERSAL"))
                .isLessThanOrEqualTo(101);
        assertThat(pointsOfType(b, "REDEEM_RESTORE"))
                .isLessThanOrEqualTo(101);
        assertThat(rewardAccountRepository.findByUserId(customer.getId())
                .orElseThrow().getAvailablePoints()).isGreaterThanOrEqualTo(0);
    }
}
