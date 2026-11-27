package com.srh.cinepass.repository;

import com.srh.cinepass.entity.AiConversation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AiConversationRepository extends JpaRepository<AiConversation, Long> {

    List<AiConversation> findAllByUserIdOrderByUpdatedAtDesc(Long userId);

    Optional<AiConversation> findByIdAndUserId(Long id, Long userId);

    List<AiConversation> findAllByUpdatedAtBefore(java.time.LocalDateTime cutoff);
}
