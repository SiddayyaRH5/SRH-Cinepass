package com.srh.cinepass.service;

import com.srh.cinepass.dto.ApplyReferralRequest;
import com.srh.cinepass.dto.RedeemRequest;
import com.srh.cinepass.dto.ReferralEntryView;
import com.srh.cinepass.dto.ReferralView;
import com.srh.cinepass.dto.RewardCouponView;
import com.srh.cinepass.dto.RewardPreviewRequest;
import com.srh.cinepass.dto.RewardPreviewView;
import com.srh.cinepass.dto.RewardSummaryView;
import com.srh.cinepass.dto.RewardTransactionView;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.Referral;
import com.srh.cinepass.entity.RewardAccount;
import com.srh.cinepass.entity.RewardCoupon;
import com.srh.cinepass.entity.RewardRedemption;
import com.srh.cinepass.entity.RewardTier;
import com.srh.cinepass.entity.RewardTransaction;
import com.srh.cinepass.repository.BookingRepository;
import com.srh.cinepass.repository.ReferralRepository;
import com.srh.cinepass.repository.RewardAccountRepository;
import com.srh.cinepass.repository.RewardCouponRepository;
import com.srh.cinepass.repository.RewardRedemptionRepository;
import com.srh.cinepass.repository.RewardTransactionRepository;
import com.srh.cinepass.repository.UserRepository;

import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class RewardService {

    private static final Logger log = LoggerFactory.getLogger(RewardService.class);

    private final RewardAccountRepository accountRepository;
    private final RewardTransactionRepository transactionRepository;
    private final RewardCouponRepository couponRepository;
    private final RewardRedemptionRepository redemptionRepository;
    private final ReferralRepository referralRepository;
    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final Clock clock;
    private final RewardAccountInitializer rewardAccountInitializer;

    @Value("${reward.points.per-100-rupees:10}")
    private int pointsPer100Rupees;

    @Value("${reward.min.booking.amount:100}")
    private double minBookingAmount;

    @Value("${reward.tier.silver:500}")
    private int silverThreshold;

    @Value("${reward.tier.gold:2000}")
    private int goldThreshold;

    @Value("${reward.tier.platinum:5000}")
    private int platinumThreshold;

    @Value("${reward.redemption.min-points:100}")
    private int minRedemptionPoints;

    @Value("${reward.redemption.points-per-rupee:10}")
    private int redemptionPointsPerRupee;

    @Value("${reward.reservation.minutes:10}")
    private int reservationMinutes;

    @Value("${reward.referral.reward-points:100}")
    private int referralRewardPoints;

    @Value("${reward.referral.min-booking-amount:200}")
    private double referralMinBookingAmount;

    @Value("${reward.coupon.max-per-user:1}")
    private int maxCouponRedemptionsPerUser;

    public RewardService(
            RewardAccountRepository accountRepository,
            RewardTransactionRepository transactionRepository,
            RewardCouponRepository couponRepository,
            RewardRedemptionRepository redemptionRepository,
            ReferralRepository referralRepository,
            BookingRepository bookingRepository,
            UserRepository userRepository,
            Clock clock,
            RewardAccountInitializer rewardAccountInitializer) {

        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.couponRepository = couponRepository;
        this.redemptionRepository = redemptionRepository;
        this.referralRepository = referralRepository;
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.clock = clock;
        this.rewardAccountInitializer = rewardAccountInitializer;
    }

    // ============================================================
    // Account
    // ============================================================

    @Transactional
    public RewardAccount getOrCreateAccount(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("Authentication is required");
        }
        RewardAccount existing = accountRepository.findByUserId(userId)
                .orElse(null);
        if (existing != null) {
            return existing;
        }

        // Serialize first-time creation on the owning user row so this read
        // path cannot race the locking credit/redemption path into a
        // duplicate-key failure.
        if (userRepository.findByIdForUpdate(userId).isEmpty()) {
            throw new IllegalArgumentException("User not found: " + userId);
        }

        RewardAccount raced = accountRepository.findByUserIdForUpdate(userId)
                .orElse(null);
        if (raced != null) {
            return raced;
        }

        return rewardAccountInitializer.initializeInCurrentTransaction(userId);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public RewardAccount getOrCreateAccountForUpdate(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("Authentication is required");
        }
        /*
         * Plain existence check first: loading or locking the row loads
         * nothing into the persistence context, while a locking read of a
         * missing row would hold a gap lock on MySQL/TiDB.
         */
        if (accountRepository.existsByUserId(userId)) {
            return accountRepository.findByUserIdForUpdate(userId)
                    .orElseThrow(() -> new IllegalStateException(
                            "Reward account could not be locked for user " + userId));
        }

        /*
         * Serialize first-time creation on the owning user row. Taking the
         * reward-account lock first would leave a gap lock around the missing
         * user_id on MySQL/TiDB while another transaction inserts the row.
         * Once this lock is held, the locking lookup uses a current read on
         * InnoDB to observe a competing creator that already committed; on H2
         * the account is created in this same transaction so the snapshot
         * immediately observes its own row.
         */
        if (userRepository.findByIdForUpdate(userId).isEmpty()) {
            throw new IllegalArgumentException("User not found: " + userId);
        }

        RewardAccount raced = accountRepository.findByUserIdForUpdate(userId)
                .orElse(null);
        if (raced != null) {
            return raced;
        }

        return rewardAccountInitializer.initializeInCurrentTransaction(userId);
    }

    private String generateReferralCode(Long userId) {
        String base = "CP" + userId;
        // Ensure uniqueness by appending a short random suffix.
        return (base + UUID.randomUUID().toString().substring(0, 4)).toUpperCase();
    }

    // ============================================================
    // Summary
    // ============================================================

    @Transactional
    public RewardSummaryView summary(Long userId) {
        RewardAccount account = getOrCreateAccount(userId);
        List<RewardCouponView> coupons = availableCoupons();
        String nextTier = nextTier(account.getTier());
        int threshold = tierThreshold(nextTier);
        int toNext = nextTier == null ? 0 : Math.max(0, threshold - account.getLifetimePoints());
        return new RewardSummaryView(
                userId,
                account.getAvailablePoints(),
                account.getReservedPoints(),
                account.getLifetimePoints(),
                account.getRedeemedPoints(),
                account.getTier().name(),
                nextTier,
                toNext,
                redemptionPointsPerRupee,
                pointsPer100Rupees,
                account.getReferralCode(),
                coupons);
    }

    private String nextTier(RewardTier tier) {
        return switch (tier) {
            case BRONZE -> "SILVER";
            case SILVER -> "GOLD";
            case GOLD -> "PLATINUM";
            case PLATINUM -> null;
        };
    }

    private int tierThreshold(String tier) {
        if (tier == null) return 0;
        return switch (tier) {
            case "SILVER" -> silverThreshold;
            case "GOLD" -> goldThreshold;
            case "PLATINUM" -> platinumThreshold;
            default -> 0;
        };
    }

    @Transactional(readOnly = true)
    public List<RewardTransactionView> transactions(Long userId, int limit) {
        int capped = Math.min(Math.max(limit, 1), 50);
        return transactionRepository
                .findByUserIdOrderByCreatedAtDesc(userId, org.springframework.data.domain.PageRequest.of(0, capped))
                .stream()
                .map(t -> new RewardTransactionView(
                        t.getId(), t.getType(), t.getPoints(), t.getBalanceAfter(),
                        t.getReason(), t.getReferenceType(), t.getReferenceId(), t.getCreatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RewardCouponView> availableCoupons() {
        LocalDateTime now = LocalDateTime.now(clock);
        return couponRepository.findAll().stream()
                .filter(RewardCoupon::isActive)
                .filter(c -> c.getExpiresAt() == null || c.getExpiresAt().isAfter(now))
                .filter(c -> c.getMaxRedemptions() == null
                        || c.getCurrentRedemptions() < c.getMaxRedemptions())
                .map(c -> new RewardCouponView(
                        c.getCode(), c.getDescription(), c.getDiscountType(), c.getDiscountValue(),
                        c.getMinBookingAmount(), c.getMaxDiscount(), c.getPointsCost(),
                        c.getExpiresAt(), c.isActive()))
                .toList();
    }

    // ============================================================
    // Points credit / reversal
    // ============================================================

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public void creditPointsForBooking(Booking booking) {
        if (booking == null || booking.getId() == null) return;
        if (!"CONFIRMED".equalsIgnoreCase(booking.getStatus())
                || !"PAID".equalsIgnoreCase(booking.getPaymentStatus())) return;
        if (booking.getTotalAmount() == null || booking.getTotalAmount() < minBookingAmount) return;

        String idempotencyKey = "EARN:BOOKING:" + booking.getId();
        if (transactionRepository.findByIdempotencyKey(idempotencyKey).isPresent()) {
            return; // already credited
        }

        int points = (int) Math.floor(booking.getTotalAmount() / 100.0 * pointsPer100Rupees);
        if (points <= 0) return;

        RewardAccount account = getOrCreateAccountForUpdate(Long.parseLong(booking.getUserId()));
        account.setAvailablePoints(account.getAvailablePoints() + points);
        account.setLifetimePoints(account.getLifetimePoints() + points);
        account.setTier(computeTier(account.getLifetimePoints()));
        account.setUpdatedAt(LocalDateTime.now(clock));
        accountRepository.save(account);

        RewardTransaction tx = new RewardTransaction();
        tx.setUserId(account.getUserId());
        tx.setType("EARN");
        tx.setPoints(points);
        tx.setBalanceAfter(account.getAvailablePoints());
        tx.setReason("Points earned from booking #" + booking.getId());
        tx.setReferenceType("BOOKING");
        tx.setReferenceId(String.valueOf(booking.getId()));
        tx.setIdempotencyKey(idempotencyKey);
        tx.setCreatedAt(LocalDateTime.now(clock));
        transactionRepository.save(tx);

        // Referral qualification
        qualifyReferral(booking);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public void reversePointsForBooking(Long bookingId) {
        if (bookingId == null) return;
        String earnKey = "EARN:BOOKING:" + bookingId;
        Optional<RewardTransaction> earn = transactionRepository.findByIdempotencyKey(earnKey);
        if (earn.isEmpty()) return;

        String reversalKey = "REVERSAL:BOOKING:" + bookingId;
        if (transactionRepository.findByIdempotencyKey(reversalKey).isPresent()) {
            return; // already reversed
        }

        int points = earn.get().getPoints();
        Long userId = earn.get().getUserId();
        RewardAccount account = getOrCreateAccountForUpdate(userId);

        // Reverse from available (and lifetime) but never below zero.
        int reverse = Math.min(points, account.getAvailablePoints());
        account.setAvailablePoints(account.getAvailablePoints() - reverse);
        account.setLifetimePoints(Math.max(0, account.getLifetimePoints() - points));
        account.setTier(computeTier(account.getLifetimePoints()));
        account.setUpdatedAt(LocalDateTime.now(clock));
        accountRepository.save(account);

        RewardTransaction tx = new RewardTransaction();
        tx.setUserId(userId);
        tx.setType("REVERSAL");
        tx.setPoints(-points);
        tx.setBalanceAfter(account.getAvailablePoints());
        tx.setReason("Points reversed for booking #" + bookingId);
        tx.setReferenceType("BOOKING");
        tx.setReferenceId(String.valueOf(bookingId));
        tx.setIdempotencyKey(reversalKey);
        tx.setCreatedAt(LocalDateTime.now(clock));
        transactionRepository.save(tx);
    }

    private RewardTier computeTier(int lifetime) {
        if (lifetime >= platinumThreshold) return RewardTier.PLATINUM;
        if (lifetime >= goldThreshold) return RewardTier.GOLD;
        if (lifetime >= silverThreshold) return RewardTier.SILVER;
        return RewardTier.BRONZE;
    }

    private void qualifyReferral(Booking booking) {
        if (booking.getTotalAmount() == null || booking.getTotalAmount() < referralMinBookingAmount) return;
        Long refereeId;
        try {
            refereeId = Long.parseLong(booking.getUserId());
        } catch (NumberFormatException e) {
            return;
        }
        Referral referral = referralRepository.findByRefereeUserId(refereeId).orElse(null);
        if (referral == null) {
            return;
        }
        // Lock the referral row before evaluating qualification so concurrent
        // booking confirmations cannot award the referral reward twice.
        referral = referralRepository.findByIdForUpdate(referral.getId()).orElse(null);
        if (referral == null || !"PENDING".equals(referral.getStatus())) {
            return;
        }

        referral.setStatus("QUALIFIED");
        referral.setQualifyingBookingId(booking.getId());
        referral.setQualifiedAt(LocalDateTime.now(clock));
        referralRepository.save(referral);

        // Reward the referrer.
        String idempotencyKey = "REFERRAL:REWARD:" + referral.getId();
        if (transactionRepository.findByIdempotencyKey(idempotencyKey).isPresent()) return;

        RewardAccount referrerAccount = getOrCreateAccountForUpdate(referral.getReferrerUserId());
        referrerAccount.setAvailablePoints(referrerAccount.getAvailablePoints() + referralRewardPoints);
        referrerAccount.setLifetimePoints(referrerAccount.getLifetimePoints() + referralRewardPoints);
        referrerAccount.setTier(computeTier(referrerAccount.getLifetimePoints()));
        referrerAccount.setUpdatedAt(LocalDateTime.now(clock));
        accountRepository.save(referrerAccount);

        RewardTransaction tx = new RewardTransaction();
        tx.setUserId(referral.getReferrerUserId());
        tx.setType("REFERRAL");
        tx.setPoints(referralRewardPoints);
        tx.setBalanceAfter(referrerAccount.getAvailablePoints());
        tx.setReason("Referral reward for user " + refereeId);
        tx.setReferenceType("REFERRAL");
        tx.setReferenceId(String.valueOf(referral.getId()));
        tx.setIdempotencyKey(idempotencyKey);
        tx.setCreatedAt(LocalDateTime.now(clock));
        transactionRepository.save(tx);

        referral.setStatus("REWARDED");
        referral.setRewardPoints(referralRewardPoints);
        referralRepository.save(referral);
    }

    // ============================================================
    // Redemption (points -> booking discount)
    // ============================================================

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public RewardRedemption reservePoints(Long userId, int points, Long bookingId, String idempotencyKey) {
        if (userId == null) throw new IllegalArgumentException("Authentication is required");
        if (points < minRedemptionPoints) {
            throw new IllegalArgumentException("Minimum " + minRedemptionPoints + " points required");
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Optional<RewardRedemption> existing = redemptionRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) return existing.get();
        }

        if (bookingId != null && redemptionRepository.findByBookingId(bookingId).isPresent()) {
            throw new IllegalArgumentException("Reward points are already reserved for this booking");
        }

        RewardAccount account = getOrCreateAccountForUpdate(userId);
        if (account.getAvailablePoints() < points) {
            throw new IllegalArgumentException("Insufficient points");
        }

        double discount = points / (double) redemptionPointsPerRupee;
        // cap discount to booking amount if booking provided
        if (bookingId != null) {
            Booking booking = bookingRepository.findById(bookingId).orElse(null);
            if (booking != null && booking.getTotalAmount() != null) {
                discount = Math.min(discount, booking.getTotalAmount());
            }
        }

        // move available -> reserved
        account.setAvailablePoints(account.getAvailablePoints() - points);
        account.setReservedPoints(account.getReservedPoints() + points);
        account.setUpdatedAt(LocalDateTime.now(clock));
        accountRepository.save(account);

        RewardRedemption redemption = new RewardRedemption();
        redemption.setUserId(userId);
        redemption.setPointsSpent(points);
        redemption.setDiscountAmount(discount);
        redemption.setStatus("RESERVED");
        redemption.setBookingId(bookingId);
        redemption.setIdempotencyKey(idempotencyKey == null || idempotencyKey.isBlank()
                ? "RESERVE:" + userId + ":" + UUID.randomUUID() : idempotencyKey);
        redemption.setExpiresAt(LocalDateTime.now(clock).plusMinutes(reservationMinutes));
        redemption.setCreatedAt(LocalDateTime.now(clock));
        redemption.setUpdatedAt(LocalDateTime.now(clock));
        redemptionRepository.save(redemption);

        // ledger entry
        RewardTransaction tx = new RewardTransaction();
        tx.setUserId(userId);
        tx.setType("RESERVE");
        tx.setPoints(-points);
        tx.setBalanceAfter(account.getAvailablePoints());
        tx.setReason("Reserved " + points + " points for booking discount");
        tx.setReferenceType("REDEMPTION");
        tx.setReferenceId(String.valueOf(redemption.getId()));
        tx.setIdempotencyKey("RESERVE-TX:" + redemption.getId());
        tx.setCreatedAt(LocalDateTime.now(clock));
        transactionRepository.save(tx);

        return redemption;
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public void consumeReservedPoints(Long redemptionId) {
        RewardRedemption redemption = redemptionRepository.findByIdForUpdate(redemptionId).orElse(null);
        if (redemption == null || !"RESERVED".equals(redemption.getStatus())) return;

        RewardAccount account = getOrCreateAccountForUpdate(redemption.getUserId());
        account.setReservedPoints(Math.max(0, account.getReservedPoints() - redemption.getPointsSpent()));
        account.setRedeemedPoints(account.getRedeemedPoints() + redemption.getPointsSpent());
        account.setUpdatedAt(LocalDateTime.now(clock));
        accountRepository.save(account);

        redemption.setStatus("CONSUMED");
        redemption.setUpdatedAt(LocalDateTime.now(clock));
        redemptionRepository.save(redemption);

        RewardTransaction tx = new RewardTransaction();
        tx.setUserId(redemption.getUserId());
        tx.setType("REDEEM");
        tx.setPoints(-redemption.getPointsSpent());
        tx.setBalanceAfter(account.getAvailablePoints());
        tx.setReason("Redeemed " + redemption.getPointsSpent() + " points");
        tx.setReferenceType("REDEMPTION");
        tx.setReferenceId(String.valueOf(redemption.getId()));
        tx.setIdempotencyKey("CONSUME-TX:" + redemption.getId());
        tx.setCreatedAt(LocalDateTime.now(clock));
        transactionRepository.save(tx);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public void releaseReservedPoints(Long redemptionId) {
        RewardRedemption redemption = redemptionRepository.findByIdForUpdate(redemptionId).orElse(null);
        if (redemption == null || !"RESERVED".equals(redemption.getStatus())) return;

        RewardAccount account = getOrCreateAccountForUpdate(redemption.getUserId());
        account.setAvailablePoints(account.getAvailablePoints() + redemption.getPointsSpent());
        account.setReservedPoints(Math.max(0, account.getReservedPoints() - redemption.getPointsSpent()));
        account.setUpdatedAt(LocalDateTime.now(clock));
        accountRepository.save(account);

        redemption.setStatus("RELEASED");
        redemption.setUpdatedAt(LocalDateTime.now(clock));
        redemptionRepository.save(redemption);

        RewardTransaction tx = new RewardTransaction();
        tx.setUserId(redemption.getUserId());
        tx.setType("RELEASE");
        tx.setPoints(redemption.getPointsSpent());
        tx.setBalanceAfter(account.getAvailablePoints());
        tx.setReason("Released reserved points");
        tx.setReferenceType("REDEMPTION");
        tx.setReferenceId(String.valueOf(redemption.getId()));
        tx.setIdempotencyKey("RELEASE-TX:" + redemption.getId());
        tx.setCreatedAt(LocalDateTime.now(clock));
        transactionRepository.save(tx);
    }

    // ============================================================
    // Coupon redemption (points -> coupon)
    // ============================================================

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public RewardCouponView redeemCoupon(Long userId, String couponCode, String idempotencyKey) {
        RewardCoupon coupon = couponRepository.findByCode(couponCode)
                .orElseThrow(() -> new IllegalArgumentException("Coupon not found"));
        LocalDateTime now = LocalDateTime.now(clock);
        if (!coupon.isActive()) throw new IllegalArgumentException("Coupon is not active");
        if (coupon.getExpiresAt() != null && !coupon.getExpiresAt().isAfter(now)) {
            throw new IllegalArgumentException("Coupon has expired");
        }
        if (coupon.getMaxRedemptions() != null && coupon.getCurrentRedemptions() >= coupon.getMaxRedemptions()) {
            throw new IllegalArgumentException("Coupon redemption limit reached");
        }

        String effectiveKey = (idempotencyKey == null || idempotencyKey.isBlank())
                ? "COUPON:" + userId + ":" + coupon.getCode() + ":" + UUID.randomUUID()
                : "COUPON:" + userId + ":" + coupon.getCode() + ":" + idempotencyKey;

        // Idempotent replay protection: a repeated redeem for the same coupon
        // and idempotency key must not spend points or consume usage twice.
        if (transactionRepository.findByIdempotencyKey(effectiveKey).isPresent()) {
            return couponView(coupon);
        }

        if (userId != null && countUserCouponRedemptions(coupon.getCode(), userId) >= maxCouponRedemptionsPerUser) {
            throw new IllegalArgumentException("This customer has already used the maximum redemptions for this coupon");
        }

        if (coupon.getPointsCost() > 0) {
            RewardAccount account = getOrCreateAccountForUpdate(userId);
            if (account.getAvailablePoints() < coupon.getPointsCost()) {
                throw new IllegalArgumentException("Insufficient points");
            }
            account.setAvailablePoints(account.getAvailablePoints() - coupon.getPointsCost());
            account.setRedeemedPoints(account.getRedeemedPoints() + coupon.getPointsCost());
            account.setUpdatedAt(now);
            accountRepository.save(account);

            RewardTransaction tx = new RewardTransaction();
            tx.setUserId(userId);
            tx.setType("REDEEM");
            tx.setPoints(-coupon.getPointsCost());
            tx.setBalanceAfter(account.getAvailablePoints());
            tx.setReason("Redeemed coupon " + coupon.getCode());
            tx.setReferenceType("COUPON");
            tx.setReferenceId(coupon.getCode());
            tx.setIdempotencyKey(effectiveKey);
            tx.setCreatedAt(now);
            transactionRepository.save(tx);

            RewardRedemption redemption = new RewardRedemption();
            redemption.setUserId(userId);
            redemption.setPointsSpent(coupon.getPointsCost());
            redemption.setDiscountAmount(coupon.getDiscountValue());
            redemption.setStatus("CONSUMED");
            redemption.setCouponCode(coupon.getCode());
            redemption.setIdempotencyKey(effectiveKey);
            redemption.setCreatedAt(now);
            redemption.setUpdatedAt(now);
            redemptionRepository.save(redemption);
        }

        coupon.setCurrentRedemptions(coupon.getCurrentRedemptions() + 1);
        couponRepository.save(coupon);

        return couponView(coupon);
    }

    private RewardCouponView couponView(RewardCoupon coupon) {
        return new RewardCouponView(
                coupon.getCode(), coupon.getDescription(), coupon.getDiscountType(), coupon.getDiscountValue(),
                coupon.getMinBookingAmount(), coupon.getMaxDiscount(), coupon.getPointsCost(),
                coupon.getExpiresAt(), coupon.isActive());
    }

    private int countUserCouponRedemptions(String couponCode, Long userId) {
        if (userId == null) {
            return 0;
        }
        return (int) redemptionRepository.findByCouponCodeAndUserId(couponCode, userId).stream()
                .filter(r -> !"RELEASED".equals(r.getStatus()))
                .count();
    }

    // ============================================================
    // Referral
    // ============================================================

    @Transactional
    public ReferralView referral(Long userId) {
        RewardAccount account = getOrCreateAccount(userId);
        List<Referral> referrals = referralRepository.findByReferrerUserIdOrderByCreatedAtDesc(userId);
        int qualified = (int) referrals.stream().filter(r -> "QUALIFIED".equals(r.getStatus()) || "REWARDED".equals(r.getStatus())).count();
        List<ReferralEntryView> entries = referrals.stream()
                .map(r -> new ReferralEntryView(r.getRefereeUserId(), r.getStatus(), r.getRewardPoints(),
                        r.getCreatedAt(), r.getQualifiedAt()))
                .toList();
        return new ReferralView(account.getReferralCode(), referralRewardPoints, referrals.size(), qualified, entries);
    }

    @Transactional
    public void applyReferral(Long refereeUserId, String code) {
        if (refereeUserId == null) throw new IllegalArgumentException("Authentication is required");
        if (code == null || code.isBlank()) throw new IllegalArgumentException("Referral code is required");

        RewardAccount referrerAccount = accountRepository.findByReferralCode(code.trim().toUpperCase())
                .orElseThrow(() -> new IllegalArgumentException("Invalid referral code"));
        Long referrerUserId = referrerAccount.getUserId();

        if (referrerUserId.equals(refereeUserId)) {
            throw new IllegalArgumentException("You cannot refer yourself");
        }

        // Prevent duplicate referral for the same referee.
        if (referralRepository.findByRefereeUserId(refereeUserId).isPresent()) {
            throw new IllegalArgumentException("A referral has already been applied to this account");
        }

        Referral referral = new Referral();
        referral.setReferrerUserId(referrerUserId);
        referral.setRefereeUserId(refereeUserId);
        referral.setCode(code.trim().toUpperCase());
        referral.setStatus("PENDING");
        referral.setRewardPoints(referralRewardPoints);
        referral.setCreatedAt(LocalDateTime.now(clock));
        referralRepository.save(referral);
    }

    // ============================================================
    // Coupon application at checkout
    // ============================================================

    @Transactional
    public double applyCoupon(String code, double bookingAmount) {
        if (code == null || code.isBlank()) return 0.0;
        RewardCoupon coupon = couponRepository.findByCode(code.trim().toUpperCase())
                .orElseThrow(() -> new IllegalArgumentException("Coupon not found"));
        LocalDateTime now = LocalDateTime.now(clock);
        if (!coupon.isActive()) throw new IllegalArgumentException("Coupon is not active");
        if (coupon.getExpiresAt() != null && !coupon.getExpiresAt().isAfter(now)) {
            throw new IllegalArgumentException("Coupon has expired");
        }
        if (coupon.getMinBookingAmount() != null && bookingAmount < coupon.getMinBookingAmount()) {
            throw new IllegalArgumentException("Minimum booking amount not met");
        }
        if (coupon.getMaxRedemptions() != null && coupon.getCurrentRedemptions() >= coupon.getMaxRedemptions()) {
            throw new IllegalArgumentException("Coupon usage limit reached");
        }

        double discount;
        if ("PERCENT".equalsIgnoreCase(coupon.getDiscountType())) {
            discount = bookingAmount * coupon.getDiscountValue() / 100.0;
            if (coupon.getMaxDiscount() != null) discount = Math.min(discount, coupon.getMaxDiscount());
        } else {
            discount = coupon.getDiscountValue();
        }
        discount = Math.min(discount, bookingAmount);

        return discount;
    }

    // ============================================================
    // Preview (no mutation)
    // ============================================================

    @Transactional(readOnly = true)
    public RewardPreviewView preview(Long userId, RewardPreviewRequest request) {
        double bookingAmount = request.getBookingAmount() == null ? 0.0 : request.getBookingAmount();
        int points = request.getPoints() == null ? 0 : request.getPoints();
        String couponCode = request.getCouponCode();

        if (bookingAmount <= 0) {
            return new RewardPreviewView(bookingAmount, points, 0, 0, 0, 0, bookingAmount,
                    false, "Booking amount must be positive");
        }

        // Preview is strictly read-only: never create or mutate an account.
        RewardAccount account = accountRepository.findByUserId(userId).orElse(null);
        int availablePoints = account == null ? 0 : account.getAvailablePoints();

        // Points validation
        int pointsAccepted = 0;
        double pointsDiscount = 0.0;
        String message = "OK";
        boolean valid = true;

        if (points > 0) {
            if (points < minRedemptionPoints) {
                valid = false;
                message = "Minimum " + minRedemptionPoints + " points required";
            } else if (availablePoints < points) {
                valid = false;
                message = "Insufficient points";
            } else {
                pointsAccepted = points;
                pointsDiscount = points / (double) redemptionPointsPerRupee;
                pointsDiscount = Math.min(pointsDiscount, bookingAmount);
            }
        }

        // Coupon validation (read-only: do not increment usage)
        double couponDiscount = 0.0;
        if (valid && couponCode != null && !couponCode.isBlank()) {
            try {
                RewardCoupon coupon = couponRepository.findByCode(couponCode.trim().toUpperCase())
                        .orElseThrow(() -> new IllegalArgumentException("Coupon not found"));
                LocalDateTime now = LocalDateTime.now(clock);
                if (!coupon.isActive()) throw new IllegalArgumentException("Coupon is not active");
                if (coupon.getExpiresAt() != null && !coupon.getExpiresAt().isAfter(now)) {
                    throw new IllegalArgumentException("Coupon has expired");
                }
                if (coupon.getMinBookingAmount() != null && bookingAmount < coupon.getMinBookingAmount()) {
                    throw new IllegalArgumentException("Minimum booking amount not met");
                }
                if (coupon.getMaxRedemptions() != null && coupon.getCurrentRedemptions() >= coupon.getMaxRedemptions()) {
                    throw new IllegalArgumentException("Coupon usage limit reached");
                }
                if ("PERCENT".equalsIgnoreCase(coupon.getDiscountType())) {
                    couponDiscount = bookingAmount * coupon.getDiscountValue() / 100.0;
                    if (coupon.getMaxDiscount() != null) couponDiscount = Math.min(couponDiscount, coupon.getMaxDiscount());
                } else {
                    couponDiscount = coupon.getDiscountValue();
                }
                couponDiscount = Math.min(couponDiscount, bookingAmount - pointsDiscount);
                if (couponDiscount < 0) couponDiscount = 0;
            } catch (IllegalArgumentException ex) {
                valid = false;
                message = ex.getMessage();
            }
        }

        double totalDiscount = pointsDiscount + couponDiscount;
        if (totalDiscount > bookingAmount) totalDiscount = bookingAmount;
        double payable = Math.max(0, bookingAmount - totalDiscount);

        if (!valid) {
            return new RewardPreviewView(bookingAmount, points, 0, 0, 0, 0, bookingAmount, false, message);
        }
        return new RewardPreviewView(bookingAmount, points, pointsAccepted, pointsDiscount, couponDiscount,
                totalDiscount, payable, true, "OK");
    }

    // ============================================================
    // Coupon reservation (atomic usage tracking)
    // ============================================================

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public double reserveCoupon(Long userId, String couponCode, double bookingAmount) {
        if (couponCode == null || couponCode.isBlank()) return 0.0;
        RewardCoupon coupon = couponRepository.findByCodeForUpdate(couponCode.trim().toUpperCase())
                .orElseThrow(() -> new IllegalArgumentException("Coupon not found"));
        LocalDateTime now = LocalDateTime.now(clock);
        if (!coupon.isActive()) throw new IllegalArgumentException("Coupon is not active");
        if (coupon.getExpiresAt() != null && !coupon.getExpiresAt().isAfter(now)) {
            throw new IllegalArgumentException("Coupon has expired");
        }
        if (coupon.getMinBookingAmount() != null && bookingAmount < coupon.getMinBookingAmount()) {
            throw new IllegalArgumentException("Minimum booking amount not met");
        }
        if (coupon.getMaxRedemptions() != null && coupon.getCurrentRedemptions() >= coupon.getMaxRedemptions()) {
            throw new IllegalArgumentException("Coupon usage limit reached");
        }
        if (userId != null && countUserCouponRedemptions(coupon.getCode(), userId) >= maxCouponRedemptionsPerUser) {
            throw new IllegalArgumentException("This customer has already used the maximum redemptions for this coupon");
        }

        double discount;
        if ("PERCENT".equalsIgnoreCase(coupon.getDiscountType())) {
            discount = bookingAmount * coupon.getDiscountValue() / 100.0;
            if (coupon.getMaxDiscount() != null) discount = Math.min(discount, coupon.getMaxDiscount());
        } else {
            discount = coupon.getDiscountValue();
        }
        discount = Math.min(discount, bookingAmount);

        coupon.setCurrentRedemptions(coupon.getCurrentRedemptions() + 1);
        couponRepository.save(coupon);

        return discount;
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public void releaseCoupon(String code) {
        if (code == null || code.isBlank()) return;
        RewardCoupon coupon = couponRepository.findByCodeForUpdate(code.trim().toUpperCase()).orElse(null);
        if (coupon == null) return;
        if (coupon.getCurrentRedemptions() > 0) {
            coupon.setCurrentRedemptions(coupon.getCurrentRedemptions() - 1);
            couponRepository.save(coupon);
        }
    }

    // ============================================================
    // Reservation release (expired)
    // ============================================================

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public void releaseExpiredBookingRewards() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Booking> expired = bookingRepository.findByStatusAndReservationExpiresAtBefore("PENDING", now);
        for (Booking candidate : expired) {
            Booking b = bookingRepository.findByIdForUpdate(candidate.getId()).orElse(null);
            if (b == null
                    || !"PENDING".equalsIgnoreCase(b.getStatus())
                    || b.getReservationExpiresAt() == null
                    || !b.getReservationExpiresAt().isBefore(now)) {
                continue;
            }
            if (b.getRewardRedemptionId() != null) {
                releaseReservedPoints(b.getRewardRedemptionId());
            }
            if (b.getRewardCouponCode() != null) {
                releaseCoupon(b.getRewardCouponCode());
            }
            b.setRewardRedemptionId(null);
            b.setRewardCouponCode(null);
            bookingRepository.save(b);
        }
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public void releaseExpiredReservations() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<RewardRedemption> expired = redemptionRepository.findByStatusAndExpiresAtBefore("RESERVED", now);
        int released = 0;
        int failed = 0;
        int limit = 100;
        for (RewardRedemption r : expired) {
            if (released + failed >= limit) break;
            // Lock the booking row before checking status so cleanup cannot
            // race with a concurrent confirmPaidBooking transaction.
            if (r.getBookingId() != null) {
                Booking b = bookingRepository.findByIdForUpdate(r.getBookingId()).orElse(null);
                if (b != null && ("PAYMENT_REVIEW".equalsIgnoreCase(b.getStatus())
                        || "CONFIRMED".equalsIgnoreCase(b.getStatus()))) {
                    continue;
                }
            }
            try {
                releaseReservedPoints(r.getId());
                released++;
            } catch (RuntimeException ex) {
                failed++;
                log.warn("Failed to release redemption {}: {}", r.getId(), ex.getMessage());
            }
        }
        log.info("Reward reservation cleanup: processed={}, released={}, failed={}",
                Math.min(expired.size(), limit), released, failed);
    }

    // ============================================================
    // Booking integration helpers
    // ============================================================

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public RewardRedemption applyPointsToBooking(Long userId, int points, Long bookingId, String idempotencyKey) {
        return reservePoints(userId, points, bookingId, idempotencyKey);
    }

    // ============================================================
    // Cancellation reversals
    // ============================================================

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public void reverseEarnedPointsForTickets(
            Long bookingId, int cancelledTickets, int totalTickets, String suffix) {

        if (bookingId == null || cancelledTickets <= 0 || totalTickets <= 0) return;

        String earnKey = "EARN:BOOKING:" + bookingId;
        String reversalKey = "REVERSAL:BOOKING:" + bookingId + ":" + suffix;
        if (transactionRepository.findByIdempotencyKey(reversalKey).isPresent()) return;

        RewardTransaction earn = transactionRepository.findByIdempotencyKey(earnKey).orElse(null);
        if (earn == null || earn.getPoints() <= 0) return;

        /*
         * Target-led accounting: compute the cumulative amount that SHOULD have
         * been reversed after this many cancelled seats, then apply only the
         * delta. This makes the final total independent of cancellation order
         * and avoids per-request rounding drift.
         */
        int cumulative = Math.min(Math.max(cancelledTickets, 0), totalTickets);
        int target = proportional(earn.getPoints(), cumulative, totalTickets);
        int alreadyReversed = pointsByType(bookingId, "REVERSAL");
        int reversal = Math.min(target - alreadyReversed,
                Math.max(0, earn.getPoints() - alreadyReversed));
        if (reversal <= 0) return;

        RewardAccount account = getOrCreateAccountForUpdate(earn.getUserId());
        int debited = Math.min(reversal, account.getAvailablePoints());
        if (debited <= 0) return;
        account.setAvailablePoints(account.getAvailablePoints() - debited);
        account.setLifetimePoints(Math.max(0, account.getLifetimePoints() - debited));
        account.setTier(computeTier(account.getLifetimePoints()));
        account.setUpdatedAt(LocalDateTime.now(clock));
        accountRepository.save(account);

        RewardTransaction tx = new RewardTransaction();
        tx.setUserId(earn.getUserId());
        tx.setType("REVERSAL");
        tx.setPoints(-debited);
        tx.setBalanceAfter(account.getAvailablePoints());
        tx.setReason("Earned points reversed for cancelled tickets of booking #" + bookingId);
        tx.setReferenceType("BOOKING");
        tx.setReferenceId(String.valueOf(bookingId));
        tx.setIdempotencyKey(reversalKey);
        tx.setCreatedAt(LocalDateTime.now(clock));
        transactionRepository.save(tx);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public void restoreRedeemedPointsForTickets(
            Long bookingId, int cancelledTickets, int totalTickets, String suffix) {

        if (bookingId == null || cancelledTickets <= 0 || totalTickets <= 0) return;

        String restoreKey = "REDEEM_RESTORE:BOOKING:" + bookingId + ":" + suffix;
        if (transactionRepository.findByIdempotencyKey(restoreKey).isPresent()) return;

        RewardRedemption redemption = redemptionRepository.findByBookingId(bookingId).orElse(null);
        if (redemption == null
                || redemption.getPointsSpent() <= 0
                || !"CONSUMED".equalsIgnoreCase(redemption.getStatus())) {
            return;
        }

        int cumulative = Math.min(Math.max(cancelledTickets, 0), totalTickets);
        int target = proportional(redemption.getPointsSpent(), cumulative, totalTickets);
        int alreadyRestored = pointsByType(bookingId, "REDEEM_RESTORE");
        int restore = Math.min(target - alreadyRestored,
                Math.max(0, redemption.getPointsSpent() - alreadyRestored));
        if (restore <= 0) return;

        RewardAccount account = getOrCreateAccountForUpdate(redemption.getUserId());
        account.setAvailablePoints(account.getAvailablePoints() + restore);
        account.setUpdatedAt(LocalDateTime.now(clock));
        accountRepository.save(account);

        RewardTransaction tx = new RewardTransaction();
        tx.setUserId(redemption.getUserId());
        tx.setType("REDEEM_RESTORE");
        tx.setPoints(restore);
        tx.setBalanceAfter(account.getAvailablePoints());
        tx.setReason("Redeemed points restored for cancelled tickets of booking #" + bookingId);
        tx.setReferenceType("BOOKING");
        tx.setReferenceId(String.valueOf(bookingId));
        tx.setIdempotencyKey(restoreKey);
        tx.setCreatedAt(LocalDateTime.now(clock));
        transactionRepository.save(tx);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
    public void restoreCouponForFullCancellation(Long bookingId, String suffix) {
        if (bookingId == null) return;

        String restoreKey = "COUPON_RESTORE:BOOKING:" + bookingId + ":" + suffix;
        if (transactionRepository.findByIdempotencyKey(restoreKey).isPresent()) return;

        // Lock the redemption and coupon rows so concurrent cancellations cannot
        // restore the same coupon usage twice.
        RewardRedemption redemption = redemptionRepository
                .findByBookingIdForUpdate(bookingId).orElse(null);
        if (redemption == null
                || redemption.getCouponCode() == null
                || redemption.getCouponCode().isBlank()
                || !"CONSUMED".equalsIgnoreCase(redemption.getStatus())) {
            return;
        }

        RewardCoupon coupon = couponRepository
                .findByCodeForUpdate(redemption.getCouponCode()).orElse(null);
        LocalDateTime now = LocalDateTime.now(clock);

        // The usage being released belongs to THIS booking and must not count
        // against the global limit while evaluating eligibility.
        int usageAfterRelease = coupon == null ? 0 : Math.max(0, coupon.getCurrentRedemptions() - 1);
        if (coupon == null
                || !coupon.isActive()
                || (coupon.getExpiresAt() != null && !coupon.getExpiresAt().isAfter(now))
                || (coupon.getMaxRedemptions() != null
                        && usageAfterRelease >= coupon.getMaxRedemptions())) {
            return;
        }

        long userRedemptions = redemptionRepository
                .findByCouponCodeAndUserId(coupon.getCode(), redemption.getUserId())
                .stream()
                .filter(row -> "CONSUMED".equalsIgnoreCase(row.getStatus()))
                // The redemption being released by THIS cancellation must not
                // count against the user's own limit.
                .filter(row -> !java.util.Objects.equals(row.getId(), redemption.getId()))
                .count();
        if (userRedemptions >= maxCouponRedemptionsPerUser) {
            return;
        }

        coupon.setCurrentRedemptions(Math.max(0, coupon.getCurrentRedemptions() - 1));
        couponRepository.saveAndFlush(coupon);

        redemption.setStatus("RELEASED");
        redemption.setUpdatedAt(now);
        redemptionRepository.saveAndFlush(redemption);

        RewardTransaction tx = new RewardTransaction();
        tx.setUserId(redemption.getUserId());
        tx.setType("COUPON_RESTORE");
        tx.setPoints(0);
        tx.setBalanceAfter(getOrCreateAccount(redemption.getUserId()).getAvailablePoints());
        tx.setReason("Coupon restored after full booking cancellation #" + bookingId);
        tx.setReferenceType("BOOKING");
        tx.setReferenceId(String.valueOf(bookingId));
        tx.setIdempotencyKey(restoreKey);
        tx.setCreatedAt(now);
        transactionRepository.save(tx);
    }

    private int proportional(int total, int part, int whole) {
        if (whole <= 0) return 0;
        return BigDecimal.valueOf(total)
                .multiply(BigDecimal.valueOf(part))
                .divide(BigDecimal.valueOf(whole), 0, RoundingMode.HALF_UP)
                .intValueExact();
    }

    /** Absolute points already recorded for a booking and ledger type. */
    private int pointsByType(Long bookingId, String type) {
        return transactionRepository.findByReferenceTypeAndReferenceId(
                        "BOOKING", String.valueOf(bookingId)).stream()
                .filter(tx -> type.equalsIgnoreCase(tx.getType()))
                .mapToInt(tx -> Math.abs(tx.getPoints()))
                .sum();
    }
}
