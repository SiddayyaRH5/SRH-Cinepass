package com.srh.cinepass.controller;

import com.srh.cinepass.dto.ApplyReferralRequest;
import com.srh.cinepass.dto.RedeemRequest;
import com.srh.cinepass.dto.ReferralView;
import com.srh.cinepass.dto.RewardCouponView;
import com.srh.cinepass.dto.RewardPreviewRequest;
import com.srh.cinepass.dto.RewardPreviewView;
import com.srh.cinepass.dto.RewardSummaryView;
import com.srh.cinepass.dto.RewardTransactionView;
import com.srh.cinepass.entity.RewardRedemption;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.RewardService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/rewards")
public class RewardController {

    private final RewardService rewardService;

    public RewardController(RewardService rewardService) {
        this.rewardService = rewardService;
    }

    @GetMapping("/summary")
    public RewardSummaryView summary(@AuthenticationPrincipal User user) {
        return rewardService.summary(requireUser(user).getId());
    }

    @GetMapping("/transactions")
    public List<RewardTransactionView> transactions(
            @AuthenticationPrincipal User user,
            @RequestParam(defaultValue = "20") int limit) {
        return rewardService.transactions(requireUser(user).getId(), limit);
    }

    @GetMapping("/coupons")
    public List<RewardCouponView> coupons() {
        return rewardService.availableCoupons();
    }

    @PostMapping("/preview")
    public RewardPreviewView preview(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody RewardPreviewRequest request) {
        return rewardService.preview(requireUser(user).getId(), request);
    }

    @PostMapping("/redeem")
    public Object redeem(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody RedeemRequest request) {

        Long userId = requireUser(user).getId();

        if (request.getCouponCode() != null && !request.getCouponCode().isBlank()) {
            return rewardService.redeemCoupon(
                    userId, request.getCouponCode(), request.getIdempotencyKey());
        }

        return rewardService.reservePoints(
                userId,
                request.getPoints() == null ? 0 : request.getPoints(),
                request.getBookingId(),
                request.getIdempotencyKey());
    }

    @GetMapping("/referral")
    public ReferralView referral(@AuthenticationPrincipal User user) {
        return rewardService.referral(requireUser(user).getId());
    }

    @PostMapping("/referral/apply")
    public void applyReferral(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody ApplyReferralRequest request) {
        rewardService.applyReferral(requireUser(user).getId(), request.getCode());
    }

    @PostMapping("/release-expired")
    public void releaseExpired() {
        rewardService.releaseExpiredReservations();
    }

    private static User requireUser(User user) {
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        return user;
    }
}
