package com.srh.cinepass.controller;

import com.srh.cinepass.dto.CancelBookingRequest;
import com.srh.cinepass.dto.CancellationPreviewView;
import com.srh.cinepass.dto.RefundView;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.exception.CancellationException;
import com.srh.cinepass.exception.RateLimitExceededException;
import com.srh.cinepass.service.ActionRateLimiter;
import com.srh.cinepass.service.CancellationService;
import com.srh.cinepass.service.RefundDispatchService;

import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

@RestController
@RequestMapping("/api/bookings")
public class CancellationController {

    private final CancellationService cancellationService;
    private final RefundDispatchService refundDispatchService;
    private final ActionRateLimiter rateLimiter;

    public CancellationController(
            CancellationService cancellationService,
            RefundDispatchService refundDispatchService,
            ActionRateLimiter rateLimiter) {

        this.cancellationService = cancellationService;
        this.refundDispatchService = refundDispatchService;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/{id}/cancellation-preview")
    public ResponseEntity<CancellationPreviewView> preview(
            @PathVariable Long id,
            @RequestParam(required = false) List<Long> ticketIds,
            @AuthenticationPrincipal User user) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(cancellationService.preview(id, requireUserId(user), ticketIds));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<RefundView> cancel(
            @PathVariable Long id,
            @Valid @RequestBody CancelBookingRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal User user) {

        String userId = requireUserId(user);
        rateLimiter.checkCancellation(user == null ? null : user.getId());
        CancellationService.CancellationResult result =
                cancellationService.cancel(id, userId, request, idempotencyKey);

        result.refundIds().forEach(refundDispatchService::dispatch);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(cancellationService.refundView(id, userId));
    }

    @GetMapping("/{id}/refund")
    public ResponseEntity<RefundView> refund(
            @PathVariable Long id,
            @AuthenticationPrincipal User user) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(cancellationService.refundView(id, requireUserId(user)));
    }

    private String requireUserId(User user) {
        if (user == null) {
            throw new CancellationException("Authentication is required");
        }
        return String.valueOf(user.getId());
    }

    @RestControllerAdvice(assignableTypes = CancellationController.class)
    public static class Handler {

        @org.springframework.web.bind.annotation.ExceptionHandler(CancellationException.class)
        public ResponseEntity<java.util.Map<String, String>> handle(CancellationException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(java.util.Map.of("message", ex.getMessage()));
        }

        @org.springframework.web.bind.annotation.ExceptionHandler(RateLimitExceededException.class)
        public ResponseEntity<java.util.Map<String, String>> rateLimited(
                RateLimitExceededException ex) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(java.util.Map.of(
                            "message", "Too many cancellation requests. Please try again shortly."));
        }
    }
}
