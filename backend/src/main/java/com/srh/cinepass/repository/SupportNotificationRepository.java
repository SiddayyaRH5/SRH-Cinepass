package com.srh.cinepass.repository;

import com.srh.cinepass.entity.SupportNotification;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SupportNotificationRepository extends JpaRepository<SupportNotification, Long> {

    List<SupportNotification> findAllByUserIdOrderByCreatedAtDesc(Long userId);

    long countByUserIdAndReadFalse(Long userId);
}
