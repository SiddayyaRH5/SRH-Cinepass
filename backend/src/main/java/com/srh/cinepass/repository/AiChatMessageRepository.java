package com.srh.cinepass.repository;

import com.srh.cinepass.entity.AiChatMessage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AiChatMessageRepository extends JpaRepository<AiChatMessage, Long> {

    List<AiChatMessage> findAllByConversationIdOrderByCreatedAtAsc(Long conversationId);

    void deleteAllByConversationId(Long conversationId);
}
