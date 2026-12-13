package com.srh.cinepass.controller;

import com.srh.cinepass.dto.NotificationDtos.NotificationPage;
import com.srh.cinepass.dto.NotificationDtos.NotificationView;
import com.srh.cinepass.dto.NotificationDtos.PreferencesUpdate;
import com.srh.cinepass.dto.NotificationDtos.PreferencesView;
import com.srh.cinepass.dto.NotificationDtos.UnreadCount;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.NotificationService;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * The signed-in customer's notification centre.
 *
 * <p>No endpoint accepts a user id: the account always comes from the
 * authenticated principal, which removes any IDOR surface.</p>
 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public NotificationPage list(
            @AuthenticationPrincipal User user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "false") boolean unreadOnly) {
        return notificationService.list(user, page, size, category, unreadOnly);
    }

    @GetMapping("/unread-count")
    public UnreadCount unreadCount(@AuthenticationPrincipal User user) {
        return new UnreadCount(notificationService.unreadCount(user));
    }

    @GetMapping("/preferences")
    public PreferencesView preferences(@AuthenticationPrincipal User user) {
        return notificationService.preferences(user);
    }

    @PutMapping("/preferences")
    public PreferencesView updatePreferences(
            @AuthenticationPrincipal User user,
            @RequestBody PreferencesUpdate request) {
        return notificationService.updatePreferences(user, request);
    }

    @PatchMapping("/{id}/read")
    public NotificationView markRead(
            @AuthenticationPrincipal User user,
            @PathVariable Long id) {
        return notificationService.markRead(user, id);
    }

    @PatchMapping("/read-all")
    public Map<String, Long> markAllRead(@AuthenticationPrincipal User user) {
        return Map.of("updated", notificationService.markAllRead(user));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal User user,
            @PathVariable Long id) {
        notificationService.delete(user, id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public Map<String, Long> clearAll(@AuthenticationPrincipal User user) {
        return Map.of("deleted", notificationService.clearAll(user));
    }
}
