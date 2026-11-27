package com.srh.cinepass.service;

import com.srh.cinepass.entity.RewardAccount;
import com.srh.cinepass.entity.RewardTier;
import com.srh.cinepass.repository.RewardAccountRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Creates reward accounts on demand.
 *
 * <p>Account creation runs in its own transaction so that a concurrent
 * creation race can be resolved through the database unique constraints
 * without poisoning the caller's transaction. This keeps both read paths
 * (summary, referral) and write paths (credit, reserve) consistent.</p>
 */
@Service
public class RewardAccountInitializer {

    private static final Logger log = LoggerFactory.getLogger(RewardAccountInitializer.class);

    private final RewardAccountRepository accountRepository;
    private final Clock clock;

    public RewardAccountInitializer(RewardAccountRepository accountRepository, Clock clock) {
        this.accountRepository = accountRepository;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public RewardAccount initialize(Long userId) {
        return accountRepository.findByUserId(userId)
                .orElseGet(() -> {
                    RewardAccount account = new RewardAccount();
                    account.setUserId(userId);
                    account.setAvailablePoints(0);
                    account.setReservedPoints(0);
                    account.setLifetimePoints(0);
                    account.setRedeemedPoints(0);
                    account.setTier(RewardTier.BRONZE);
                    account.setReferralCode(generateReferralCode(userId));
                    LocalDateTime now = LocalDateTime.now(clock);
                    account.setCreatedAt(now);
                    account.setUpdatedAt(now);

                    try {
                        return accountRepository.saveAndFlush(account);
                    } catch (DataIntegrityViolationException ex) {
                        return accountRepository.findByUserId(userId)
                                .orElseThrow(() -> new IllegalStateException(
                                        "Reward account could not be created for user " + userId));
                    }
                });
    }

    private String generateReferralCode(Long userId) {
        String base = "CP" + userId;
        // Ensure uniqueness by appending a short random suffix.
        return (base + java.util.UUID.randomUUID().toString().substring(0, 4)).toUpperCase();
    }
}
