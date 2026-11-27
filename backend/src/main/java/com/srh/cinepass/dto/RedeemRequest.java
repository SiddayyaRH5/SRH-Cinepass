package com.srh.cinepass.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public class RedeemRequest {

    @NotNull
    @Min(1)
    private Integer points;

    private String idempotencyKey;

    private Long bookingId;

    private String couponCode;

    public Integer getPoints() { return points; }
    public void setPoints(Integer points) { this.points = points; }

    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }

    public Long getBookingId() { return bookingId; }
    public void setBookingId(Long bookingId) { this.bookingId = bookingId; }

    public String getCouponCode() { return couponCode; }
    public void setCouponCode(String couponCode) { this.couponCode = couponCode; }
}
