package com.srh.cinepass.service;

import com.srh.cinepass.entity.RewardAccount;
import com.srh.cinepass.entity.RewardTier;
import com.srh.cinepass.repository.RewardAccountRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Creates reward accounts on demand.
 *
 * <p>Account creation runs in its own transaction so that a concurrent
 * creation race can be resolved through the database unique constraints
 * without poisoning the caller's transaction. This keeps both read paths
 * (summary, referral) and write paths (credit, reserve) consistent.</p>
 *
 * <p>The creation attempt deliberately commits in a {@link TransactionTemplate}
 * with {@code REQUIRES_NEW} rather than a {@code @Transactional} method: when
 * two callers race, the loser's INSERT fails with a duplicate-key violation,
 * and its transaction is already rolled back before the winner's row is read.
 * Reading through the same (poisoned) Hibernate session would fail or return
 * the loser's stale snapshot.</p>
 */
@Service
public class RewardAccountInitializer {

    private static final Logger log = LoggerFactory.getLogger(RewardAccountInitializer.class);

    private final RewardAccountRepository accountRepository;
    private final TransactionTemplate requiresNew;
    private final Clock clock;

    public RewardAccountInitializer(
            RewardAccountRepository accountRepository,
            PlatformTransactionManager transactionManager,
            Clock clock) {

        this.accountRepository = accountRepository;
        this.clock = clock;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Returns the user's reward account, creating and committing it in a
     * separate transaction when it does not exist yet. All reads and writes
     * run in that separate transaction so the caller's persistence context
     * never caches a balance that a later locking read depends on.
     */
    public RewardAccount initialize(Long userId) {
        boolean exists = Boolean.TRUE.equals(requiresNew.execute(
                status -> accountRepository.existsByUserId(userId)));

        if (exists) {
            return requiresNew.execute(status -> accountRepository.findByUserId(userId)
                    .orElseThrow(() -> new IllegalStateException(
                            "Reward account disappeared for user " + userId)));
        }

        try {
            RewardAccount created = requiresNew.execute(
                    status -> accountRepository.saveAndFlush(buildAccount(userId)));
            return Objects.requireNonNull(created,
                    "Reward account creation returned no row for user " + userId);
        } catch (DataIntegrityViolationException race) {
            /*
             * Another request created the account first. The failed INSERT
             * was rolled back with its transaction, so the winner's row is
             * read in a fresh transaction rather than the caller's snapshot.
             */
            log.debug("Reward account for user {} was created concurrently", userId);

            RewardAccount winner = requiresNew.execute(
                    status -> accountRepository.findByUserId(userId)
                            .orElseThrow(() -> new IllegalStateException(
                                    "Reward account could not be created for user " + userId)));
            return Objects.requireNonNull(winner,
                    "Reward account lookup returned no row for user " + userId);
        }
    }

    /**
     * Creates an account inside the caller's current transaction.
     *
     * <p>Used by the reward locking path after it has locked the owning user
     * row. Creating in the same transaction keeps the new row visible to the
     * caller's subsequent locking read even on databases whose repeatable-read
     * snapshot does not observe a separate transaction's commit.</p>
     */
    public RewardAccount initializeInCurrentTransaction(Long userId) {
        RewardAccount created = accountRepository.saveAndFlush(buildAccount(userId));
        return Objects.requireNonNull(created,
                "Reward account creation returned no row for user " + userId);
    }

    private RewardAccount buildAccount(Long userId) {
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
        return account;
    }

    private String generateReferralCode(Long userId) {
        String base = "CP" + userId;
        // Ensure uniqueness by appending a short random suffix.
        return (base + java.util.UUID.randomUUID().toString().substring(0, 4)).toUpperCase();
    }
}
