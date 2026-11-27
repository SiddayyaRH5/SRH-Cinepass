package com.srh.cinepass;

import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.RewardAccount;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.RewardCoupon;
import com.srh.cinepass.entity.RewardRedemption;
import com.srh.cinepass.entity.RewardTier;
import com.srh.cinepass.entity.RewardTransaction;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.repository.RewardAccountRepository;
import com.srh.cinepass.repository.RewardCouponRepository;
import com.srh.cinepass.repository.RewardRedemptionRepository;
import com.srh.cinepass.repository.RewardTransactionRepository;
import com.srh.cinepass.dto.RewardCouponView;
import com.srh.cinepass.service.BookingService;
import com.srh.cinepass.service.RewardService;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RewardApiTests extends TicketTestSupport {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private RewardService rewardService;

    @Autowired
    private RewardAccountRepository rewardAccountRepository;

    @Autowired
    private RewardTransactionRepository rewardTransactionRepository;

    @Autowired
    private RewardCouponRepository rewardCouponRepository;

    @Autowired
    private RewardRedemptionRepository rewardRedemptionRepository;

    private Booking createConfirmedBookingWithPayment(User customer) {
        Movie movie = createMovie("Reward Movie");
        Show show = createShow(movie, showTimeWithinAdmissionWindow());
        Booking booking = createBooking(customer, show, "PENDING", "PENDING");
        booking.setRazorpayOrderId("order_reward_" + booking.getId());
        bookingRepository.saveAndFlush(booking);
        booking = reserveSeatsForPayment(booking);
        bookingService.confirmPaidBooking(booking.getRazorpayOrderId(), "pay_reward_" + booking.getId());
        return bookingRepository.findById(booking.getId()).orElseThrow();
    }

    @Test
    void pointsAreCreditedAfterConfirmedBooking() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Reward Customer", "USER");

        Booking booking = createConfirmedBookingWithPayment(customer);
        assertThat(booking.getStatus()).isEqualTo("CONFIRMED");

        RewardAccount account = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow();
        assertThat(account.getAvailablePoints()).isEqualTo(50); // 500/100*10
        assertThat(account.getLifetimePoints()).isEqualTo(50);

        List<RewardTransaction> txs = rewardTransactionRepository.findByUserIdOrderByCreatedAtDesc(
                customer.getId(), org.springframework.data.domain.PageRequest.of(0, 10));
        assertThat(txs).anyMatch(t -> "EARN".equals(t.getType()));
    }

    @Test
    void duplicateConfirmationDoesNotDoubleCredit() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Dup Customer", "USER");

        Booking booking = createConfirmedBookingWithPayment(customer);
        bookingService.confirmPaidBooking(booking.getRazorpayOrderId(), "pay_reward_" + booking.getId());

        RewardAccount account = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow();
        assertThat(account.getAvailablePoints()).isEqualTo(50);

        long earnCount = rewardTransactionRepository.findByUserIdOrderByCreatedAtDesc(
                customer.getId(), org.springframework.data.domain.PageRequest.of(0, 10))
                .stream().filter(t -> "EARN".equals(t.getType())).count();
        assertThat(earnCount).isEqualTo(1);
    }

    @Test
    void failedPaymentDoesNotCreditPoints() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Failed Customer", "USER");
        Movie movie = createMovie("Failed Movie");
        Show show = createShow(movie, showTimeWithinAdmissionWindow());
        Booking booking = createBooking(customer, show, "PENDING", "PENDING");
        booking.setRazorpayOrderId("order_failed_" + booking.getId());
        bookingRepository.saveAndFlush(booking);

        bookingService.cancelPendingBooking(booking.getId());

        assertThat(rewardAccountRepository.findByUserId(customer.getId())).isEmpty();
    }

    @Test
    void insufficientPointsRedemptionIsRejected() throws Exception {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Poor Customer", "USER");
        rewardService.getOrCreateAccount(customer.getId());

        String body = "{\"points\":100}";
        mockMvc.perform(post("/api/rewards/redeem")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void couponExpiryIsRejected() throws Exception {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Coupon Customer", "USER");
        rewardService.getOrCreateAccount(customer.getId());

        RewardCoupon coupon = new RewardCoupon();
        coupon.setCode("EXPIRED1");
        coupon.setDescription("Expired");
        coupon.setDiscountType("FLAT");
        coupon.setDiscountValue(50.0);
        coupon.setPointsCost(10);
        coupon.setExpiresAt(LocalDateTime.now(testClock).minusDays(1));
        coupon.setActive(true);
        coupon.setCurrentRedemptions(0);
        coupon.setCreatedAt(LocalDateTime.now(testClock));
        rewardCouponRepository.saveAndFlush(coupon);

        // Give enough points
        RewardAccount acc = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow();
        acc.setAvailablePoints(100);
        rewardAccountRepository.saveAndFlush(acc);

        String body = "{\"couponCode\":\"EXPIRED1\",\"points\":10}";
        mockMvc.perform(post("/api/rewards/redeem")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void membershipTierUpgradesAfterEnoughPoints() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Tier Customer", "USER");

        // Credit 600 points via a large booking
        Movie movie = createMovie("Big Movie");
        Show show = createShow(movie, showTimeWithinAdmissionWindow());
        Booking booking = createBooking(customer, show, "PENDING", "PENDING");
        booking.setTotalAmount(6000.0);
        booking.setRazorpayOrderId("order_tier_" + booking.getId());
        bookingRepository.saveAndFlush(booking);
        booking = reserveSeatsForPayment(booking);
        bookingService.confirmPaidBooking(booking.getRazorpayOrderId(), "pay_tier_" + booking.getId());

        RewardAccount account = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow();
        assertThat(account.getTier()).isEqualTo(RewardTier.SILVER);
    }

    @Test
    void selfReferralIsRejected() throws Exception {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Self Ref Customer", "USER");
        rewardService.getOrCreateAccount(customer.getId());
        String code = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow().getReferralCode();

        String body = "{\"code\":\"" + code + "\"}";
        mockMvc.perform(post("/api/rewards/referral/apply")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void duplicateReferralApplicationIsRejected() throws Exception {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User referrer = createUser("Referrer", "USER");
        User referee = createUser("Referee", "USER");
        rewardService.getOrCreateAccount(referrer.getId());
        rewardService.getOrCreateAccount(referee.getId());
        String code = rewardAccountRepository.findByUserId(referrer.getId()).orElseThrow().getReferralCode();

        String body = "{\"code\":\"" + code + "\"}";
        mockMvc.perform(post("/api/rewards/referral/apply")
                        .header("Authorization", bearer(referee))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/rewards/referral/apply")
                        .header("Authorization", bearer(referee))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rewardDataIsIsolatedBetweenCustomers() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User first = createUser("First Reward", "USER");
        User second = createUser("Second Reward", "USER");

        createConfirmedBookingWithPayment(first);

        assertThat(rewardAccountRepository.findByUserId(first.getId())).isPresent();
        assertThat(rewardAccountRepository.findByUserId(second.getId())).isEmpty();
    }

    @Test
    void reserveAndReleasePointsRestoresBalance() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Reserve Customer", "USER");
        RewardAccount acc = rewardService.getOrCreateAccount(customer.getId());
        acc.setAvailablePoints(200);
        rewardAccountRepository.saveAndFlush(acc);

        RewardRedemption redemption = rewardService.reservePoints(customer.getId(), 100, null, "idem-1");
        assertThat(redemption.getStatus()).isEqualTo("RESERVED");

        RewardAccount after = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow();
        assertThat(after.getAvailablePoints()).isEqualTo(100);
        assertThat(after.getReservedPoints()).isEqualTo(100);

        rewardService.releaseReservedPoints(redemption.getId());
        RewardAccount restored = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow();
        assertThat(restored.getAvailablePoints()).isEqualTo(200);
        assertThat(restored.getReservedPoints()).isEqualTo(0);
    }

    @Test
    void reversePointsForBookingRemovesEarnedPoints() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Reverse Customer", "USER");
        Booking booking = createConfirmedBookingWithPayment(customer);

        rewardService.reversePointsForBooking(booking.getId());

        RewardAccount account = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow();
        assertThat(account.getAvailablePoints()).isEqualTo(0);
    }

    @Test
    void summaryEndpointReturnsTierAndPoints() throws Exception {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Summary Customer", "USER");
        createConfirmedBookingWithPayment(customer);

        mockMvc.perform(get("/api/rewards/summary")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availablePoints").value(50))
                .andExpect(jsonPath("$.tier").value("BRONZE"));
    }

    @Test
    void concurrentRedemptionsCannotSpendTheSamePoints() throws Exception {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Concurrent Customer", "USER");
        RewardAccount acc = rewardService.getOrCreateAccount(customer.getId());
        acc.setAvailablePoints(100);
        rewardAccountRepository.saveAndFlush(acc);

        java.util.concurrent.ExecutorService executor =
                java.util.concurrent.Executors.newFixedThreadPool(2);
        java.util.concurrent.Callable<RewardRedemption> task = () ->
                rewardService.reservePoints(customer.getId(), 100, null, "idem-" + java.util.UUID.randomUUID());

        java.util.concurrent.Future<RewardRedemption> f1 = executor.submit(task);
        java.util.concurrent.Future<RewardRedemption> f2 = executor.submit(task);

        int successes = 0;
        int failures = 0;
        try { f1.get(); successes++; } catch (Exception e) { failures++; }
        try { f2.get(); successes++; } catch (Exception e) { failures++; }
        executor.shutdown();

        assertThat(successes).isEqualTo(1);
        assertThat(failures).isEqualTo(1);

        RewardAccount after = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow();
        assertThat(after.getAvailablePoints()).isEqualTo(0);
        assertThat(after.getReservedPoints()).isEqualTo(100);
    }

    @Test
    void idempotencyKeyPreventsDuplicateReserve() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Idempotent Customer", "USER");
        RewardAccount acc = rewardService.getOrCreateAccount(customer.getId());
        acc.setAvailablePoints(200);
        rewardAccountRepository.saveAndFlush(acc);

        RewardRedemption r1 = rewardService.reservePoints(customer.getId(), 100, null, "idem-same");
        RewardRedemption r2 = rewardService.reservePoints(customer.getId(), 100, null, "idem-same");

        assertThat(r1.getId()).isEqualTo(r2.getId());

        RewardAccount after = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow();
        assertThat(after.getAvailablePoints()).isEqualTo(100);
        assertThat(after.getReservedPoints()).isEqualTo(100);
    }

    @Test
    void previewDoesNotMutateBalances() throws Exception {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Preview Customer", "USER");
        RewardAccount acc = rewardService.getOrCreateAccount(customer.getId());
        acc.setAvailablePoints(200);
        rewardAccountRepository.saveAndFlush(acc);

        String body = "{\"bookingAmount\":500.0,\"points\":100,\"couponCode\":null}";
        mockMvc.perform(post("/api/rewards/preview")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.pointsDiscount").value(10.0))
                .andExpect(jsonPath("$.payableAmount").value(490.0));

        RewardAccount after = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow();
        assertThat(after.getAvailablePoints()).isEqualTo(200);
        assertThat(after.getReservedPoints()).isEqualTo(0);
    }

    @Test
    void previewRejectsExpiredCoupon() throws Exception {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Preview Coupon Customer", "USER");
        rewardService.getOrCreateAccount(customer.getId());

        RewardCoupon coupon = new RewardCoupon();
        coupon.setCode("PREVIEWEXP");
        coupon.setDescription("Expired");
        coupon.setDiscountType("FLAT");
        coupon.setDiscountValue(50.0);
        coupon.setPointsCost(0);
        coupon.setExpiresAt(LocalDateTime.now(testClock).minusDays(1));
        coupon.setActive(true);
        coupon.setCurrentRedemptions(0);
        coupon.setCreatedAt(LocalDateTime.now(testClock));
        rewardCouponRepository.saveAndFlush(coupon);

        String body = "{\"bookingAmount\":500.0,\"points\":0,\"couponCode\":\"PREVIEWEXP\"}";
        mockMvc.perform(post("/api/rewards/preview")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false));
    }

    @Test
    void privateRewardEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/rewards/summary"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/rewards/transactions"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void previewDoesNotCreateOrMutateRewardAccount() throws Exception {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Preview No Create", "USER");

        String body = "{\"bookingAmount\":500.0,\"points\":100,\"couponCode\":null}";
        mockMvc.perform(post("/api/rewards/preview")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        // A preview must never create an account or mutate balances.
        assertThat(rewardAccountRepository.findByUserId(customer.getId())).isEmpty();
    }

    @Test
    void expiredRewardReservationsAreReleased() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Cleanup Customer", "USER");
        RewardAccount acc = rewardService.getOrCreateAccount(customer.getId());
        acc.setAvailablePoints(200);
        rewardAccountRepository.saveAndFlush(acc);

        RewardRedemption redemption = rewardService.reservePoints(customer.getId(), 100, null, "cleanup-idem-1");
        RewardRedemption reserved = rewardRedemptionRepository.findById(redemption.getId()).orElseThrow();
        reserved.setExpiresAt(LocalDateTime.now(testClock).minusMinutes(1));
        rewardRedemptionRepository.saveAndFlush(reserved);

        rewardService.releaseExpiredReservations();
        rewardService.releaseExpiredBookingRewards();

        RewardAccount after = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow();
        assertThat(after.getAvailablePoints()).isEqualTo(200);
        assertThat(after.getReservedPoints()).isZero();
    }

    @Test
    void duplicateCouponRedemptionIsIdempotent() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Coupon Idem", "USER");
        RewardAccount acc = rewardService.getOrCreateAccount(customer.getId());
        acc.setAvailablePoints(100);
        rewardAccountRepository.saveAndFlush(acc);

        RewardCoupon coupon = new RewardCoupon();
        coupon.setCode("IDEMCOUPON1");
        coupon.setDescription("Idempotent coupon");
        coupon.setDiscountType("FLAT");
        coupon.setDiscountValue(20.0);
        coupon.setPointsCost(10);
        coupon.setMinBookingAmount(100.0);
        coupon.setMaxDiscount(50.0);
        coupon.setExpiresAt(LocalDateTime.now(testClock).plusDays(1));
        coupon.setActive(true);
        coupon.setCurrentRedemptions(0);
        coupon.setCreatedAt(LocalDateTime.now(testClock));
        rewardCouponRepository.saveAndFlush(coupon);

        RewardCouponView first = rewardService.redeemCoupon(customer.getId(), "IDEMCOUPON1", "idem-coupon-key");
        RewardCouponView second = rewardService.redeemCoupon(customer.getId(), "IDEMCOUPON1", "idem-coupon-key");

        assertThat(second.code()).isEqualTo(first.code());
        assertThat(second.pointsCost()).isEqualTo(10);

        RewardAccount after = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow();
        assertThat(after.getAvailablePoints()).isEqualTo(90);
        assertThat(after.getRedeemedPoints()).isEqualTo(10);

        RewardCoupon savedCoupon = rewardCouponRepository.findByCode("IDEMCOUPON1").orElseThrow();
        assertThat(savedCoupon.getCurrentRedemptions()).isEqualTo(1);
    }

    @Test
    void customerCannotRedeemTheSameCouponTwice() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
        User customer = createUser("Coupon Limit", "USER");
        RewardAccount acc = rewardService.getOrCreateAccount(customer.getId());
        acc.setAvailablePoints(200);
        rewardAccountRepository.saveAndFlush(acc);

        RewardCoupon coupon = new RewardCoupon();
        coupon.setCode("LIMITCOUPON1");
        coupon.setDescription("Per customer limit");
        coupon.setDiscountType("FLAT");
        coupon.setDiscountValue(20.0);
        coupon.setPointsCost(10);
        coupon.setExpiresAt(LocalDateTime.now(testClock).plusDays(1));
        coupon.setActive(true);
        coupon.setCurrentRedemptions(0);
        coupon.setCreatedAt(LocalDateTime.now(testClock));
        rewardCouponRepository.saveAndFlush(coupon);

        rewardService.redeemCoupon(customer.getId(), "LIMITCOUPON1", "idem-coupon-a");
        assertThatThrownBy(() -> rewardService.redeemCoupon(customer.getId(), "LIMITCOUPON1", "idem-coupon-b"))
                .isInstanceOf(IllegalArgumentException.class);

        RewardAccount after = rewardAccountRepository.findByUserId(customer.getId()).orElseThrow();
        assertThat(after.getAvailablePoints()).isEqualTo(190);
        assertThat(after.getRedeemedPoints()).isEqualTo(10);
    }
}
