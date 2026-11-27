package com.srh.cinepass.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public class RewardPreviewRequest {

    @NotNull
    @Min(0)
    private Double bookingAmount;

    private Integer points;

    private String couponCode;

    public Double getBookingAmount() { return bookingAmount; }
    public void setBookingAmount(Double bookingAmount) { this.bookingAmount = bookingAmount; }

    public Integer getPoints() { return points; }
    public void setPoints(Integer points) { this.points = points; }

    public String getCouponCode() { return couponCode; }
    public void setCouponCode(String couponCode) { this.couponCode = couponCode; }
}
