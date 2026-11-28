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

/** Durable hold for verified refund webhooks that arrive before the local refund ID exists. */
@Entity
@Table(name = "razorpay_unmatched_refund_events")
public class UnmatchedRefundEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false, length = 120, unique = true)
    private String eventId;

    @Column(name = "provider_refund_id", nullable = false, length = 100)
    private String providerRefundId;

    @Column(name = "payment_id", length = 100)
    private String paymentId;

    @Column(name = "amount_paise")
    private Long amountPaise;

    @Column(name = "currency", length = 10)
    private String currency;

    @Column(name = "event_status", length = 30)
    private String eventStatus;

    @Column(name = "payload", length = 1000)
    private String payload;

    @Column(name = "resolved", nullable = false)
    private boolean resolved;

    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }
    public String getProviderRefundId() { return providerRefundId; }
    public void setProviderRefundId(String providerRefundId) { this.providerRefundId = providerRefundId; }
    public String getPaymentId() { return paymentId; }
    public void setPaymentId(String paymentId) { this.paymentId = paymentId; }
    public Long getAmountPaise() { return amountPaise; }
    public void setAmountPaise(Long amountPaise) { this.amountPaise = amountPaise; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getEventStatus() { return eventStatus; }
    public void setEventStatus(String eventStatus) { this.eventStatus = eventStatus; }
    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }
    public boolean isResolved() { return resolved; }
    public void setResolved(boolean resolved) { this.resolved = resolved; }
    public LocalDateTime getReceivedAt() { return receivedAt; }
    public void setReceivedAt(LocalDateTime receivedAt) { this.receivedAt = receivedAt; }

    @PrePersist
    void onCreate() {
        if (receivedAt == null) receivedAt = BusinessTime.now();
    }
}
