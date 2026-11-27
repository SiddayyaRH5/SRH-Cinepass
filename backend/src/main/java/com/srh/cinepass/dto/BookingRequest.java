package com.srh.cinepass.dto;

import java.util.List;

public class BookingRequest {

    private String userId;

    private String userEmail;

    private Long showId;

    private List<Long> seatIds;

    private Integer rewardPointsToUse;

    private String couponCode;

    public BookingRequest() {
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getUserEmail() {
        return userEmail;
    }

    public void setUserEmail(String userEmail) {
        this.userEmail = userEmail;
    }

    public Long getShowId() {
        return showId;
    }

    public void setShowId(Long showId) {
        this.showId = showId;
    }

    public List<Long> getSeatIds() {
        return seatIds;
    }

    public void setSeatIds(List<Long> seatIds) {
        this.seatIds = seatIds;
    }

    public Integer getRewardPointsToUse() { return rewardPointsToUse; }
    public void setRewardPointsToUse(Integer rewardPointsToUse) { this.rewardPointsToUse = rewardPointsToUse; }

    public String getCouponCode() { return couponCode; }
    public void setCouponCode(String couponCode) { this.couponCode = couponCode; }
}