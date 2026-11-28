package com.srh.cinepass.controller;

import com.srh.cinepass.dto.AdminRefundView;
import com.srh.cinepass.entity.BookingRefund;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.exception.TicketAccessDeniedException;
import com.srh.cinepass.repository.BookingRefundRepository;
import com.srh.cinepass.service.RefundDispatchService;
import com.srh.cinepass.service.RefundStateService;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Admin read-only inspection plus provider reconciliation. */
@RestController
@RequestMapping("/api/admin/refunds")
public class AdminRefundController {

    private final BookingRefundRepository refundRepository;
    private final RefundDispatchService refundDispatchService;

    public AdminRefundController(
            BookingRefundRepository refundRepository,
            RefundDispatchService refundDispatchService) {

        this.refundRepository = refundRepository;
        this.refundDispatchService = refundDispatchService;
    }

    @GetMapping
    public ResponseEntity<List<AdminRefundView>> list(
            @RequestParam(required = false) String status,
            Authentication authentication) {

        requireAdmin(authentication);

        List<BookingRefund> refunds = status == null || status.isBlank()
                ? refundRepository.findAll()
                : refundRepository.findAllByStatus(status.trim());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(refunds.stream().map(AdminRefundController::toView).toList());
    }

    @GetMapping("/{id}")
    public ResponseEntity<AdminRefundView> get(
            @PathVariable Long id, Authentication authentication) {

        requireAdmin(authentication);

        return refundRepository.findById(id)
                .map(refund -> ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore()).body(toView(refund)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/{id}/reconcile")
    public ResponseEntity<Map<String, Object>> reconcile(
            @PathVariable Long id, Authentication authentication) {

        requireAdmin(authentication);

        boolean verified = refundDispatchService.reconcile(id);
        BookingRefund refund = refundRepository.findById(id).orElse(null);

        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of(
                "verified", verified,
                "status", refund == null ? "NOT_FOUND" : refund.getStatus()));
    }

    private static AdminRefundView toView(BookingRefund refund) {
        return new AdminRefundView(
                refund.getId(),
                refund.getBookingId(),
                "CINEPASS-" + refund.getBookingId(),
                refund.getCancellationId(),
                refund.getStatus(),
                refund.getCurrency(),
                refund.getAmountPaise(),
                refund.getDeductionAmountPaise(),
                refund.getRefundAmountPaise(),
                refund.getRazorpayRefundId(),
                RefundStateService.sanitize(refund.getFailureReason()),
                refund.getAttemptCount(),
                refund.getRequestedAt(),
                refund.getProcessedAt(),
                refund.getUpdatedAt());
    }

    private void requireAdmin(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof User user)
                || !"ADMIN".equalsIgnoreCase(user.getRole())) {
            throw new TicketAccessDeniedException();
        }
    }
}
