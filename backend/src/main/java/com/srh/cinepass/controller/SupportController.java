package com.srh.cinepass.controller;

import com.srh.cinepass.dto.SupportHandoffRequest;
import com.srh.cinepass.dto.SupportMessageRequest;
import com.srh.cinepass.dto.SupportMessageView;
import com.srh.cinepass.dto.SupportTicketCreateRequest;
import com.srh.cinepass.dto.SupportTicketView;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.AiConversationService;
import com.srh.cinepass.service.SupportTicketService;

import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/support/tickets")
public class SupportController {

    private final SupportTicketService supportTicketService;
    private final AiConversationService aiConversationService;

    public SupportController(
            SupportTicketService supportTicketService,
            AiConversationService aiConversationService) {

        this.supportTicketService = supportTicketService;
        this.aiConversationService = aiConversationService;
    }

    @PostMapping
    public ResponseEntity<SupportTicketView> create(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody SupportTicketCreateRequest request) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(supportTicketService.createTicket(requireUserId(user), request, null));
    }

    @PostMapping("/handoff")
    public ResponseEntity<SupportTicketView> handoff(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody SupportHandoffRequest request) {

        Long userId = requireUserId(user);

        SupportTicketView ticket = supportTicketService.createTicket(
                userId,
                toCreateRequest(request),
                null,
                "CHATBOT");

        if (request.getConversationId() != null) {
            aiConversationService.markEscalated(
                    request.getConversationId(), userId, ticket.ticketId());
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ticket);
    }

    @GetMapping
    public ResponseEntity<List<SupportTicketView>> list(@AuthenticationPrincipal User user) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(supportTicketService.listTickets(requireUserId(user)));
    }

    @GetMapping("/{ticketId}")
    public ResponseEntity<SupportTicketView> get(
            @PathVariable Long ticketId,
            @AuthenticationPrincipal User user) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(supportTicketService.getTicket(ticketId, requireUserId(user)));
    }

    @GetMapping("/{ticketId}/messages")
    public ResponseEntity<List<SupportMessageView>> messages(
            @PathVariable Long ticketId,
            @AuthenticationPrincipal User user) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(supportTicketService.listMessages(ticketId, requireUserId(user)));
    }

    @PostMapping("/{ticketId}/messages")
    public ResponseEntity<SupportMessageView> message(
            @PathVariable Long ticketId,
            @AuthenticationPrincipal User user,
            @Valid @RequestBody SupportMessageRequest request) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(supportTicketService.addCustomerMessage(ticketId, requireUserId(user), request));
    }

    @PostMapping("/{ticketId}/reopen")
    public ResponseEntity<SupportTicketView> reopen(
            @PathVariable Long ticketId,
            @AuthenticationPrincipal User user) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(supportTicketService.reopenTicket(ticketId, requireUserId(user)));
    }

    private SupportTicketCreateRequest toCreateRequest(SupportHandoffRequest request) {
        SupportTicketCreateRequest create = new SupportTicketCreateRequest();
        create.setSubject(request.getSubject());
        create.setDescription(request.getDescription());
        create.setCategory(request.getCategory());
        create.setPriority(request.getPriority());
        return create;
    }

    private Long requireUserId(User user) {
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        return user.getId();
    }
}
