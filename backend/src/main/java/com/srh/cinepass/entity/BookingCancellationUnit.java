package com.srh.cinepass.entity;

import com.srh.cinepass.util.BusinessTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.LocalDateTime;

/** A cancellable seat-level unit inside a booking. */
@Entity
@Table(name = "booking_cancellation_units")
public class BookingCancellationUnit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "booking_id", nullable = false)
    private Long bookingId;

    @Column(name = "seat_number", nullable = false, length = 20)
    private String seatNumber;

    @Column(name = "allocated_amount_paise", nullable = false)
    private long allocatedAmountPaise;

    @Column(nullable = false, length = 20)
    private String status = "ACTIVE";

    @Column(name = "cancellation_id")
    private Long cancellationId;

    /** Booking-level 90% ceiling pre-allocated to this seat at confirmation. */
    @Column(name = "refundable_amount_paise", nullable = false)
    private long refundableAmountPaise;

    /** Optimistic guard in addition to the pessimistic unit-row lock. */
    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public BookingCancellationUnit() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getBookingId() { return bookingId; }
    public void setBookingId(Long bookingId) { this.bookingId = bookingId; }

    public String getSeatNumber() { return seatNumber; }
    public void setSeatNumber(String seatNumber) { this.seatNumber = seatNumber; }

    public long getAllocatedAmountPaise() { return allocatedAmountPaise; }
    public void setAllocatedAmountPaise(long allocatedAmountPaise) { this.allocatedAmountPaise = allocatedAmountPaise; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Long getCancellationId() { return cancellationId; }
    public void setCancellationId(Long cancellationId) { this.cancellationId = cancellationId; }

    public long getRefundableAmountPaise() { return refundableAmountPaise; }
    public void setRefundableAmountPaise(long refundableAmountPaise) { this.refundableAmountPaise = refundableAmountPaise; }

    public long getVersion() { return version; }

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
