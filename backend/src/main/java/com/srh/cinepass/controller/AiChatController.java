package com.srh.cinepass.controller;

import com.srh.cinepass.dto.AiChatRequest;
import com.srh.cinepass.dto.AiChatResponse;
import com.srh.cinepass.dto.AiConversationView;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.AiConversationService;

import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/ai")
public class AiChatController {

    private final AiConversationService conversationService;

    public AiChatController(AiConversationService conversationService) {
        this.conversationService = conversationService;
    }

    @PostMapping("/chat")
    public ResponseEntity<AiChatResponse> chat(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody AiChatRequest request) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(conversationService.chat(
                        requireUserId(user), request.getConversationId(), request.getMessage()));
    }

    @GetMapping("/conversations")
    public ResponseEntity<List<AiConversationView>> conversations(@AuthenticationPrincipal User user) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(conversationService.listConversations(requireUserId(user)));
    }

    @GetMapping("/conversations/{conversationId}")
    public ResponseEntity<AiConversationView> conversation(
            @PathVariable Long conversationId,
            @AuthenticationPrincipal User user) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(conversationService.getConversation(conversationId, requireUserId(user)));
    }

    @PostMapping("/conversations/{conversationId}/clear")
    public ResponseEntity<Void> clear(
            @PathVariable Long conversationId,
            @AuthenticationPrincipal User user) {

        conversationService.clearConversation(conversationId, requireUserId(user));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/conversations/{conversationId}")
    public ResponseEntity<Void> delete(
            @PathVariable Long conversationId,
            @AuthenticationPrincipal User user) {

        conversationService.deleteConversation(conversationId, requireUserId(user));
        return ResponseEntity.noContent().build();
    }

    private Long requireUserId(User user) {
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        return user.getId();
    }
}
