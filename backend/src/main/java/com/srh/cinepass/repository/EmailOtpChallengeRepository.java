package com.srh.cinepass.repository;

import com.srh.cinepass.entity.EmailOtpChallenge;
import com.srh.cinepass.entity.OtpChallengeStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface EmailOtpChallengeRepository
        extends JpaRepository<EmailOtpChallenge, Long> {

    /**
     * Serializes every request and verification for one email address. The
     * row is shared by registration and password recovery so the hourly send
     * quota cannot be doubled by switching purpose.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select challenge
            from EmailOtpChallenge challenge
            where challenge.email = :email
            """)
    Optional<EmailOtpChallenge> findForUpdateByEmail(
            @Param("email") String email);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update EmailOtpChallenge challenge
            set challenge.status = :failedStatus
            where challenge.challengeId = :challengeId
              and challenge.status = :activeStatus
            """)
    int markSendFailed(
            @Param("challengeId") String challengeId,
            @Param("activeStatus") OtpChallengeStatus activeStatus,
            @Param("failedStatus") OtpChallengeStatus failedStatus);
}
