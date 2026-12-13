package com.srh.cinepass.repository;

import com.srh.cinepass.entity.UserNotification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface UserNotificationRepository extends JpaRepository<UserNotification, Long> {

    Page<UserNotification> findAllByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    Page<UserNotification> findAllByUserIdAndCategoryOrderByCreatedAtDesc(
            Long userId, String category, Pageable pageable);

    Page<UserNotification> findAllByUserIdAndReadFalseOrderByCreatedAtDesc(
            Long userId, Pageable pageable);

    Page<UserNotification> findAllByUserIdAndCategoryAndReadFalseOrderByCreatedAtDesc(
            Long userId, String category, Pageable pageable);

    long countByUserIdAndReadFalse(Long userId);

    Optional<UserNotification> findByIdAndUserId(Long id, Long userId);

    boolean existsByDedupeKey(String dedupeKey);

    long deleteByUserId(Long userId);

    long deleteByIdAndUserId(Long id, Long userId);

    @Modifying(clearAutomatically = true)
    @Query("""
            UPDATE UserNotification n
               SET n.read = true, n.readAt = :now
             WHERE n.user.id = :userId AND n.read = false
            """)
    int markAllRead(@Param("userId") Long userId, @Param("now") LocalDateTime now);
}
