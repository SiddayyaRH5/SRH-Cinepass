package com.srh.cinepass.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Per-user notification preferences.
 *
 * <p>In-app notifications for essential booking and payment events are always
 * delivered; these switches only control optional categories (reminders,
 * watchlist, rewards, promotions) and email delivery.</p>
 */
@Entity
@Table(
        name = "notification_preferences",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_notification_pref_user",
                columnNames = "user_id"))
public class NotificationPreference {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "booking_notifications_enabled", nullable = false)
    private boolean bookingNotificationsEnabled = true;

    @Column(name = "payment_notifications_enabled", nullable = false)
    private boolean paymentNotificationsEnabled = true;

    @Column(name = "show_reminders_enabled", nullable = false)
    private boolean showRemindersEnabled = true;

    @Column(name = "watchlist_notifications_enabled", nullable = false)
    private boolean watchlistNotificationsEnabled = true;

    @Column(name = "reward_notifications_enabled", nullable = false)
    private boolean rewardNotificationsEnabled = true;

    @Column(name = "promotional_notifications_enabled", nullable = false)
    private boolean promotionalNotificationsEnabled = false;

    @Column(name = "email_notifications_enabled", nullable = false)
    private boolean emailNotificationsEnabled = true;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public boolean isBookingNotificationsEnabled() {
        return bookingNotificationsEnabled;
    }

    public void setBookingNotificationsEnabled(boolean value) {
        this.bookingNotificationsEnabled = value;
    }

    public boolean isPaymentNotificationsEnabled() {
        return paymentNotificationsEnabled;
    }

    public void setPaymentNotificationsEnabled(boolean value) {
        this.paymentNotificationsEnabled = value;
    }

    public boolean isShowRemindersEnabled() {
        return showRemindersEnabled;
    }

    public void setShowRemindersEnabled(boolean value) {
        this.showRemindersEnabled = value;
    }

    public boolean isWatchlistNotificationsEnabled() {
        return watchlistNotificationsEnabled;
    }

    public void setWatchlistNotificationsEnabled(boolean value) {
        this.watchlistNotificationsEnabled = value;
    }

    public boolean isRewardNotificationsEnabled() {
        return rewardNotificationsEnabled;
    }

    public void setRewardNotificationsEnabled(boolean value) {
        this.rewardNotificationsEnabled = value;
    }

    public boolean isPromotionalNotificationsEnabled() {
        return promotionalNotificationsEnabled;
    }

    public void setPromotionalNotificationsEnabled(boolean value) {
        this.promotionalNotificationsEnabled = value;
    }

    public boolean isEmailNotificationsEnabled() {
        return emailNotificationsEnabled;
    }

    public void setEmailNotificationsEnabled(boolean value) {
        this.emailNotificationsEnabled = value;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
