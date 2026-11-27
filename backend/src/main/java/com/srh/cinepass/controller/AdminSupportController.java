package com.srh.cinepass.controller;

import com.srh.cinepass.dto.SupportAssignRequest;
import com.srh.cinepass.dto.SupportMessageRequest;
import com.srh.cinepass.dto.SupportMessageView;
import com.srh.cinepass.dto.SupportPriorityUpdateRequest;
import com.srh.cinepass.dto.SupportStatusUpdateRequest;
import com.srh.cinepass.dto.SupportTicketView;
import com.srh.cinepass.entity.SupportCategory;
import com.srh.cinepass.entity.SupportPriority;
import com.srh.cinepass.entity.SupportStatus;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.exception.SupportTicketAccessDeniedException;
import com.srh.cinepass.service.AdminSupportService;

import jakarta.validation.Valid;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

@RestController
@RequestMapping("/api/admin/support/tickets")
public class AdminSupportController {

    private final AdminSupportService adminSupportService;

    public AdminSupportController(AdminSupportService adminSupportService) {
        this.adminSupportService = adminSupportService;
    }

    @GetMapping
    public ResponseEntity<List<SupportTicketView>> list(
            @RequestParam(required = false) SupportStatus status,
            @RequestParam(required = false) SupportPriority priority,
            @RequestParam(required = false) SupportCategory category,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "newest") String sort,
            Authentication authentication) {

        requireAdmin(authentication);

        LocalDateTime fromDate = from == null ? null : from.atStartOfDay();
        LocalDateTime toDate = to == null ? null : to.atTime(LocalTime.MAX);

        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                adminSupportService.listTickets(
                        status, priority, category, search, fromDate, toDate, sort));
    }

    @GetMapping("/{ticketId}")
    public ResponseEntity<SupportTicketView> get(@PathVariable Long ticketId, Authentication authentication) {
        requireAdmin(authentication);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(adminSupportService.getTicket(ticketId));
    }

    @GetMapping("/{ticketId}/messages")
    public ResponseEntity<List<SupportMessageView>> messages(
            @PathVariable Long ticketId, Authentication authentication) {
        requireAdmin(authentication);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(adminSupportService.listMessages(ticketId));
    }

    @PatchMapping("/{ticketId}/status")
    public ResponseEntity<SupportTicketView> status(
            @PathVariable Long ticketId,
            @Valid @RequestBody SupportStatusUpdateRequest request,
            Authentication authentication) {

        requireAdmin(authentication);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(adminSupportService.updateStatus(ticketId, request));
    }

    @PatchMapping("/{ticketId}/priority")
    public ResponseEntity<SupportTicketView> priority(
            @PathVariable Long ticketId,
            @Valid @RequestBody SupportPriorityUpdateRequest request,
            Authentication authentication) {

        requireAdmin(authentication);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(adminSupportService.updatePriority(ticketId, request));
    }

    @PostMapping("/{ticketId}/assign")
    public ResponseEntity<SupportTicketView> assign(
            @PathVariable Long ticketId,
            @Valid @RequestBody SupportAssignRequest request,
            Authentication authentication) {

        requireAdmin(authentication);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(adminSupportService.assign(ticketId, request.getUserId()));
    }

    @PostMapping("/{ticketId}/messages")
    public ResponseEntity<SupportMessageView> message(
            @PathVariable Long ticketId,
            @AuthenticationPrincipal User agent,
            @Valid @RequestBody SupportMessageRequest request) {

        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(adminSupportService.addAgentMessage(ticketId, requireAdminUserId(agent), request, false));
    }

    @PostMapping("/{ticketId}/notes")
    public ResponseEntity<SupportMessageView> note(
            @PathVariable Long ticketId,
            @AuthenticationPrincipal User agent,
            @Valid @RequestBody SupportMessageRequest request) {

        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(adminSupportService.addAgentMessage(ticketId, requireAdminUserId(agent), request, true));
    }

    private void requireAdmin(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof User user)
                || !"ADMIN".equalsIgnoreCase(user.getRole())) {
            throw new SupportTicketAccessDeniedException();
        }
    }

    private Long requireAdminUserId(User user) {
        if (user == null || user.getRole() == null || !"ADMIN".equalsIgnoreCase(user.getRole())) {
            throw new SupportTicketAccessDeniedException();
        }
        return user.getId();
    }
}
