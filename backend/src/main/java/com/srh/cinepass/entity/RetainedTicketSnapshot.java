package com.srh.cinepass.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Immutable, non-secret copy of a ticket. The verification token is
 * deliberately absent: it is a bearer credential and must never be copied into
 * an analytics or history table.
 */
@Entity
@Table(name = "retained_ticket_snapshots")
public class RetainedTicketSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ticket_id", nullable = false, unique = true)
    private Long ticketId;

    @Column(name = "booking_id", nullable = false)
    private Long bookingId;

    @Column(name = "booking_snapshot_id")
    private Long bookingSnapshotId;

    @Column(name = "ticket_reference", length = 32)
    private String ticketReference;

    @Column(name = "status", length = 20)
    private String status;

    @Column(name = "ticket_created_at")
    private LocalDateTime ticketCreatedAt;

    @Column(name = "verified_at")
    private LocalDateTime verifiedAt;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "allocated_amount_paise")
    private Long allocatedAmountPaise;

    @Column(name = "cancellation_id")
    private Long cancellationId;

    @Column(name = "seat_number", length = 20)
    private String seatNumber;

    @Column(name = "snapshot_created_at", nullable = false)
    private LocalDateTime snapshotCreatedAt;

    public RetainedTicketSnapshot() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getTicketId() { return ticketId; }
    public void setTicketId(Long ticketId) { this.ticketId = ticketId; }

    public Long getBookingId() { return bookingId; }
    public void setBookingId(Long bookingId) { this.bookingId = bookingId; }

    public Long getBookingSnapshotId() { return bookingSnapshotId; }
    public void setBookingSnapshotId(Long bookingSnapshotId) { this.bookingSnapshotId = bookingSnapshotId; }

    public String getTicketReference() { return ticketReference; }
    public void setTicketReference(String ticketReference) { this.ticketReference = ticketReference; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public LocalDateTime getTicketCreatedAt() { return ticketCreatedAt; }
    public void setTicketCreatedAt(LocalDateTime ticketCreatedAt) { this.ticketCreatedAt = ticketCreatedAt; }

    public LocalDateTime getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(LocalDateTime verifiedAt) { this.verifiedAt = verifiedAt; }

    public LocalDateTime getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(LocalDateTime cancelledAt) { this.cancelledAt = cancelledAt; }

    public Long getAllocatedAmountPaise() { return allocatedAmountPaise; }
    public void setAllocatedAmountPaise(Long allocatedAmountPaise) { this.allocatedAmountPaise = allocatedAmountPaise; }

    public Long getCancellationId() { return cancellationId; }
    public void setCancellationId(Long cancellationId) { this.cancellationId = cancellationId; }

    public String getSeatNumber() { return seatNumber; }
    public void setSeatNumber(String seatNumber) { this.seatNumber = seatNumber; }

    public LocalDateTime getSnapshotCreatedAt() { return snapshotCreatedAt; }
    public void setSnapshotCreatedAt(LocalDateTime snapshotCreatedAt) {
        this.snapshotCreatedAt = snapshotCreatedAt;
    }
}
