package com.srh.cinepass.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Immutable copy of the financial and fulfilment fields of a booking. The live
 * booking row is never deleted; this snapshot keeps the original values even
 * if a later workflow has to change a live status.
 *
 * <p>No card number, CVV, password, token or payment secret is stored. Only
 * identifiers that the payment provider already uses as references are kept.</p>
 */
@Entity
@Table(name = "retained_booking_snapshots")
public class RetainedBookingSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "booking_id", nullable = false, unique = true)
    private Long bookingId;

    @Column(name = "show_snapshot_id")
    private Long showSnapshotId;

    @Column(name = "user_id", length = 100)
    private String userId;

    @Column(name = "user_email", length = 255)
    private String userEmail;

    @Column(name = "status", length = 40)
    private String status;

    @Column(name = "booking_date")
    private LocalDateTime bookingDate;

    @Column(name = "total_amount")
    private Double totalAmount;

    @Column(name = "currency", length = 10)
    private String currency;

    @Column(name = "number_of_seats")
    private Integer numberOfSeats;

    /** Comma-separated seat labels, matching the original booking. */
    @Column(name = "seat_numbers", columnDefinition = "TEXT")
    private String seatNumbers;

    @Column(name = "payment_status", length = 40)
    private String paymentStatus;

    @Column(name = "razorpay_order_id", length = 100)
    private String razorpayOrderId;

    @Column(name = "razorpay_payment_id", length = 100)
    private String razorpayPaymentId;

    @Column(name = "captured_amount_paise")
    private Long capturedAmountPaise;

    @Column(name = "cancellation_status", length = 20)
    private String cancellationStatus;

    @Column(name = "snapshot_created_at", nullable = false)
    private LocalDateTime snapshotCreatedAt;

    public RetainedBookingSnapshot() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getBookingId() { return bookingId; }
    public void setBookingId(Long bookingId) { this.bookingId = bookingId; }

    public Long getShowSnapshotId() { return showSnapshotId; }
    public void setShowSnapshotId(Long showSnapshotId) { this.showSnapshotId = showSnapshotId; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getUserEmail() { return userEmail; }
    public void setUserEmail(String userEmail) { this.userEmail = userEmail; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public LocalDateTime getBookingDate() { return bookingDate; }
    public void setBookingDate(LocalDateTime bookingDate) { this.bookingDate = bookingDate; }

    public Double getTotalAmount() { return totalAmount; }
    public void setTotalAmount(Double totalAmount) { this.totalAmount = totalAmount; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public Integer getNumberOfSeats() { return numberOfSeats; }
    public void setNumberOfSeats(Integer numberOfSeats) { this.numberOfSeats = numberOfSeats; }

    public String getSeatNumbers() { return seatNumbers; }
    public void setSeatNumbers(String seatNumbers) { this.seatNumbers = seatNumbers; }

    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String paymentStatus) { this.paymentStatus = paymentStatus; }

    public String getRazorpayOrderId() { return razorpayOrderId; }
    public void setRazorpayOrderId(String razorpayOrderId) { this.razorpayOrderId = razorpayOrderId; }

    public String getRazorpayPaymentId() { return razorpayPaymentId; }
    public void setRazorpayPaymentId(String razorpayPaymentId) { this.razorpayPaymentId = razorpayPaymentId; }

    public Long getCapturedAmountPaise() { return capturedAmountPaise; }
    public void setCapturedAmountPaise(Long capturedAmountPaise) { this.capturedAmountPaise = capturedAmountPaise; }

    public String getCancellationStatus() { return cancellationStatus; }
    public void setCancellationStatus(String cancellationStatus) { this.cancellationStatus = cancellationStatus; }

    public LocalDateTime getSnapshotCreatedAt() { return snapshotCreatedAt; }
    public void setSnapshotCreatedAt(LocalDateTime snapshotCreatedAt) {
        this.snapshotCreatedAt = snapshotCreatedAt;
    }
}
