package com.srh.cinepass.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "bookings")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // User who made the booking
    private String userId;

    private String userEmail;

    /*
     * The live show. It becomes null after the show is permanently retired;
     * showSnapshot then carries the immutable historical copy.
     */
    @ManyToOne
    @JoinColumn(name = "show_id")
    private Show show;

    /*
     * Immutable show context captured before the live show row is removed.
     * Existing bookings created before retention was enabled have no snapshot
     * while their show still exists.
     */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "show_snapshot_id")
    private RetainedShowSnapshot showSnapshot;

    // Seats included in this booking
    @ElementCollection
    @CollectionTable(name = "booking_seats", joinColumns = @JoinColumn(name = "booking_id"))
    @Column(name = "seat_number")
    private List<String> seatNumbers = new ArrayList<>();

    private Integer numberOfSeats;

    private Double totalAmount;

    private String status;

    private LocalDateTime bookingDate;

    // Razorpay payment information
    @Column(unique = true, length = 100)
    private String razorpayOrderId;

    @Column(length = 100)
    private String razorpayPaymentId;

    @Column(length = 30)
    private String paymentStatus;

    // Temporary seat reservation expiry
    private LocalDateTime reservationExpiresAt;

    /*
     * Explicit state for a captured payment that could not be confirmed
     * automatically (for example because the seats were resold). This keeps
     * the money visible to administrators instead of silently marking the
     * payment FAILED.
     */
    @Column(length = 30)
    private String paymentRecoveryStatus;

    @Column(length = 500)
    private String paymentRecoveryReason;

    private LocalDateTime paymentRecoveryAt;

    // Rewards integration (additive, nullable for legacy rows).
    @Column(name = "reward_points_used")
    private Integer rewardPointsUsed;

    @Column(name = "reward_discount_amount")
    private Double rewardDiscountAmount;

    @Column(name = "reward_redemption_id")
    private Long rewardRedemptionId;

    @Column(name = "reward_coupon_code", length = 40)
    private String rewardCouponCode;

    @Column(name = "captured_amount_paise")
    private Long capturedAmountPaise;

    @Column(name = "cancellation_status", nullable = false, length = 20)
    private String cancellationStatus = "NONE";

    public Booking() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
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

    @JsonIgnore
    public Show getShow() {
        return show;
    }

    public void setShow(Show show) {
        this.show = show;
    }

    @JsonIgnore
    public RetainedShowSnapshot getShowSnapshot() {
        return showSnapshot;
    }

    /**
     * Backwards-compatible JSON projection. While the live show exists the
     * response is unchanged; once it has been permanently retired the
     * immutable snapshot is rendered in its place, so the customer history
     * never loses the movie, theatre, date or time.
     */
    @JsonProperty("show")
    public Object getShowView() {
        return show != null ? show : showSnapshot;
    }

    public void setShowSnapshot(RetainedShowSnapshot showSnapshot) {
        this.showSnapshot = showSnapshot;
    }

    public List<String> getSeatNumbers() {
        return seatNumbers;
    }

    public void setSeatNumbers(List<String> seatNumbers) {
        this.seatNumbers = seatNumbers;
    }

    public Integer getNumberOfSeats() {
        return numberOfSeats;
    }

    public void setNumberOfSeats(Integer numberOfSeats) {
        this.numberOfSeats = numberOfSeats;
    }

    public Double getTotalAmount() {
        return totalAmount;
    }

    public void setTotalAmount(Double totalAmount) {
        this.totalAmount = totalAmount;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public LocalDateTime getBookingDate() {
        return bookingDate;
    }

    public void setBookingDate(LocalDateTime bookingDate) {
        this.bookingDate = bookingDate;
    }

    public String getRazorpayOrderId() {
        return razorpayOrderId;
    }

    public void setRazorpayOrderId(String razorpayOrderId) {
        this.razorpayOrderId = razorpayOrderId;
    }

    public String getRazorpayPaymentId() {
        return razorpayPaymentId;
    }

    public void setRazorpayPaymentId(String razorpayPaymentId) {
        this.razorpayPaymentId = razorpayPaymentId;
    }

    public String getPaymentStatus() {
        return paymentStatus;
    }

    public void setPaymentStatus(String paymentStatus) {
        this.paymentStatus = paymentStatus;
    }

    public LocalDateTime getReservationExpiresAt() {
        return reservationExpiresAt;
    }

    public void setReservationExpiresAt(LocalDateTime reservationExpiresAt) {
        this.reservationExpiresAt = reservationExpiresAt;
    }

    public String getPaymentRecoveryStatus() {
        return paymentRecoveryStatus;
    }

    public void setPaymentRecoveryStatus(String paymentRecoveryStatus) {
        this.paymentRecoveryStatus = paymentRecoveryStatus;
    }

    public String getPaymentRecoveryReason() {
        return paymentRecoveryReason;
    }

    public void setPaymentRecoveryReason(String paymentRecoveryReason) {
        this.paymentRecoveryReason = paymentRecoveryReason;
    }

    public LocalDateTime getPaymentRecoveryAt() {
        return paymentRecoveryAt;
    }

    public void setPaymentRecoveryAt(LocalDateTime paymentRecoveryAt) {
        this.paymentRecoveryAt = paymentRecoveryAt;
    }

    public Integer getRewardPointsUsed() { return rewardPointsUsed; }
    public void setRewardPointsUsed(Integer rewardPointsUsed) { this.rewardPointsUsed = rewardPointsUsed; }

    public Double getRewardDiscountAmount() { return rewardDiscountAmount; }
    public void setRewardDiscountAmount(Double rewardDiscountAmount) { this.rewardDiscountAmount = rewardDiscountAmount; }

    public Long getRewardRedemptionId() { return rewardRedemptionId; }
    public void setRewardRedemptionId(Long rewardRedemptionId) { this.rewardRedemptionId = rewardRedemptionId; }

    public String getRewardCouponCode() { return rewardCouponCode; }
    public void setRewardCouponCode(String rewardCouponCode) { this.rewardCouponCode = rewardCouponCode; }

    public Long getCapturedAmountPaise() { return capturedAmountPaise; }
    public void setCapturedAmountPaise(Long capturedAmountPaise) { this.capturedAmountPaise = capturedAmountPaise; }

    public String getCancellationStatus() { return cancellationStatus; }
    public void setCancellationStatus(String cancellationStatus) { this.cancellationStatus = cancellationStatus; }
}