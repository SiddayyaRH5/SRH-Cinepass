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

/**
 * One immutable admission record per seat. The unique keys are the database
 * authority for "one seat admitted exactly once".
 */
@Entity
@Table(name = "ticket_admissions")
public class TicketAdmission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "booking_id", nullable = false)
    private Long bookingId;

    @Column(name = "ticket_id", nullable = false)
    private Long ticketId;

    @Column(name = "cancellation_unit_id")
    private Long cancellationUnitId;

    @Column(name = "seat_number", nullable = false, length = 20)
    private String seatNumber;

    @Column(name = "show_id")
    private Long showId;

    /** Immutable show context retained after the live show is deleted. */
    @Column(name = "show_snapshot_id")
    private Long showSnapshotId;

    @Column(name = "admission_key", nullable = false, length = 128, unique = true)
    private String admissionKey;

    @Column(name = "request_id", length = 128, unique = true)
    private String requestId;

    @Column(name = "admitted_at", nullable = false)
    private LocalDateTime admittedAt;

    @Column(name = "admitted_by_user_id", nullable = false)
    private Long admittedByUserId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getBookingId() { return bookingId; }
    public void setBookingId(Long bookingId) { this.bookingId = bookingId; }
    public Long getTicketId() { return ticketId; }
    public void setTicketId(Long ticketId) { this.ticketId = ticketId; }
    public Long getCancellationUnitId() { return cancellationUnitId; }
    public void setCancellationUnitId(Long cancellationUnitId) { this.cancellationUnitId = cancellationUnitId; }
    public String getSeatNumber() { return seatNumber; }
    public void setSeatNumber(String seatNumber) { this.seatNumber = seatNumber; }
    public Long getShowId() { return showId; }
    public void setShowId(Long showId) { this.showId = showId; }
    public Long getShowSnapshotId() { return showSnapshotId; }
    public void setShowSnapshotId(Long showSnapshotId) { this.showSnapshotId = showSnapshotId; }
    public String getAdmissionKey() { return admissionKey; }
    public void setAdmissionKey(String admissionKey) { this.admissionKey = admissionKey; }
    public String getRequestId() { return requestId; }
    public void setRequestId(String requestId) { this.requestId = requestId; }
    public LocalDateTime getAdmittedAt() { return admittedAt; }
    public void setAdmittedAt(LocalDateTime admittedAt) { this.admittedAt = admittedAt; }
    public Long getAdmittedByUserId() { return admittedByUserId; }
    public void setAdmittedByUserId(Long admittedByUserId) { this.admittedByUserId = admittedByUserId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    @PrePersist
    void onCreate() {
        LocalDateTime now = BusinessTime.now();
        if (createdAt == null) createdAt = now;
        if (admittedAt == null) admittedAt = now;
    }
}
