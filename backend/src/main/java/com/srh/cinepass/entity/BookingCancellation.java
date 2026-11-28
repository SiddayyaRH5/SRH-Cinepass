package com.srh.cinepass.entity;

import com.srh.cinepass.util.BusinessTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "booking_cancellations")
public class BookingCancellation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "booking_id", nullable = false)
    private Long bookingId;

    @Column(name = "user_id", nullable = false, length = 100)
    private String userId;

    @Column(length = 500)
    private String reason;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(name = "idempotency_key", nullable = false, length = 128, unique = true)
    private String idempotencyKey;

    @Column(name = "cancelled_ticket_count", nullable = false)
    private int cancelledTicketCount;

    @Column(name = "eligible_amount_paise", nullable = false)
    private long eligibleAmountPaise;

    @Column(name = "refund_amount_paise", nullable = false)
    private long refundAmountPaise;

    @Column(name = "deduction_amount_paise", nullable = false)
    private long deductionAmountPaise;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public BookingCancellation() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getBookingId() { return bookingId; }
    public void setBookingId(Long bookingId) { this.bookingId = bookingId; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }

    public int getCancelledTicketCount() { return cancelledTicketCount; }
    public void setCancelledTicketCount(int cancelledTicketCount) { this.cancelledTicketCount = cancelledTicketCount; }

    public long getEligibleAmountPaise() { return eligibleAmountPaise; }
    public void setEligibleAmountPaise(long eligibleAmountPaise) { this.eligibleAmountPaise = eligibleAmountPaise; }

    public long getRefundAmountPaise() { return refundAmountPaise; }
    public void setRefundAmountPaise(long refundAmountPaise) { this.refundAmountPaise = refundAmountPaise; }

    public long getDeductionAmountPaise() { return deductionAmountPaise; }
    public void setDeductionAmountPaise(long deductionAmountPaise) { this.deductionAmountPaise = deductionAmountPaise; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    @PrePersist
    void onCreate() {
        LocalDateTime now = BusinessTime.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
    }
}
