package com.srh.cinepass.service;

import com.srh.cinepass.dto.NotificationDtos.NotificationPage;
import com.srh.cinepass.dto.NotificationDtos.NotificationView;
import com.srh.cinepass.dto.NotificationDtos.PreferencesUpdate;
import com.srh.cinepass.dto.NotificationDtos.PreferencesView;
import com.srh.cinepass.entity.NotificationPreference;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.entity.UserNotification;
import com.srh.cinepass.repository.NotificationPreferenceRepository;
import com.srh.cinepass.repository.UserNotificationRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The customer notification centre.
 *
 * <p>Every read and write is scoped to the authenticated user's id; no request
 * can address another customer's notification. Creation is idempotent through
 * the unique {@code dedupe_key}, so webhook retries, scheduler restarts and
 * concurrent instances cannot duplicate an event notification.</p>
 */
@Service
public class NotificationService {

    public static final String CATEGORY_BOOKINGS = "BOOKINGS";
    public static final String CATEGORY_PAYMENTS = "PAYMENTS";
    public static final String CATEGORY_REMINDERS = "REMINDERS";
    public static final String CATEGORY_WATCHLIST = "WATCHLIST";
    public static final String CATEGORY_REWARDS = "REWARDS";
    public static final String CATEGORY_OFFERS = "OFFERS";
    public static final String CATEGORY_SYSTEM = "SYSTEM";

    private static final Set<String> CATEGORIES = Set.of(
            CATEGORY_BOOKINGS, CATEGORY_PAYMENTS, CATEGORY_REMINDERS,
            CATEGORY_WATCHLIST, CATEGORY_REWARDS, CATEGORY_OFFERS, CATEGORY_SYSTEM);

    private static final int MAX_PAGE_SIZE = 50;

    /** A notification to create. All fields are already user-facing text. */
    public record Command(
            String type,
            String category,
            String title,
            String message,
            String actionUrl,
            String referenceType,
            String referenceId,
            String metadata,
            String dedupeKey,
            LocalDateTime expiresAt) {
    }

    private final UserNotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final Clock clock;

    public NotificationService(
            UserNotificationRepository notificationRepository,
            NotificationPreferenceRepository preferenceRepository,
            Clock clock) {
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ create

    /**
     * Creates one notification for {@code user}, honouring optional-category
     * preferences and deduplicating on {@code dedupeKey}. Runs in its own
     * transaction so a duplicate or preference skip can never roll back the
     * business operation that produced the event.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean notify(User user, Command command) {
        if (user == null || user.getId() == null || command == null) return false;

        NotificationPreference preferences =
                preferenceRepository.findByUserId(user.getId()).orElse(null);
        if (!allowed(preferences, command.category())) return false;

        String dedupe = trimToNull(command.dedupeKey());
        if (dedupe != null && notificationRepository.existsByDedupeKey(dedupe)) {
            return false;
        }

        UserNotification notification = new UserNotification();
        notification.setUser(user);
        notification.setTitle(trimToNull(command.title()) == null ? "CinePass" : command.title().trim());
        notification.setMessage(command.message() == null ? "" : command.message().trim());
        notification.setNotificationType(command.type());
        notification.setCategory(command.category());
        notification.setActionUrl(trimToNull(command.actionUrl()));
        notification.setReferenceType(trimToNull(command.referenceType()));
        notification.setReferenceId(trimToNull(command.referenceId()));
        notification.setMetadata(trimToNull(command.metadata()));
        notification.setDedupeKey(dedupe);
        notification.setExpiresAt(command.expiresAt());
        notification.setCreatedAt(LocalDateTime.now(clock));

        try {
            notificationRepository.saveAndFlush(notification);
            return true;
        } catch (DataIntegrityViolationException duplicate) {
            // Another instance or a retried webhook inserted the same event.
            return false;
        }
    }

    private boolean allowed(NotificationPreference preferences, String category) {
        // A user without a row gets the entity defaults: transactional notices
        // on, promotional messages opt-in.
        NotificationPreference prefs =
                preferences == null ? new NotificationPreference() : preferences;

        return switch (category) {
            case CATEGORY_REMINDERS -> prefs.isShowRemindersEnabled();
            case CATEGORY_WATCHLIST -> prefs.isWatchlistNotificationsEnabled();
            case CATEGORY_REWARDS -> prefs.isRewardNotificationsEnabled();
            case CATEGORY_OFFERS -> prefs.isPromotionalNotificationsEnabled();
            // Booking, payment and system notices are essential in-app events.
            default -> true;
        };
    }

    // -------------------------------------------------------------------- read

    @Transactional(readOnly = true)
    public NotificationPage list(User user, int page, int size, String category, boolean unreadOnly) {
        Long userId = requireUser(user);
        String normalized = normalizeCategory(category);
        Pageable pageable = PageRequest.of(Math.max(0, page), boundedSize(size));

        Page<UserNotification> result;
        if (normalized != null && unreadOnly) {
            result = notificationRepository
                    .findAllByUserIdAndCategoryAndReadFalseOrderByCreatedAtDesc(userId, normalized, pageable);
        } else if (normalized != null) {
            result = notificationRepository
                    .findAllByUserIdAndCategoryOrderByCreatedAtDesc(userId, normalized, pageable);
        } else if (unreadOnly) {
            result = notificationRepository
                    .findAllByUserIdAndReadFalseOrderByCreatedAtDesc(userId, pageable);
        } else {
            result = notificationRepository
                    .findAllByUserIdOrderByCreatedAtDesc(userId, pageable);
        }

        List<NotificationView> views = result.getContent().stream().map(this::view).toList();
        return new NotificationPage(
                views,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                notificationRepository.countByUserIdAndReadFalse(userId));
    }

    @Transactional(readOnly = true)
    public long unreadCount(User user) {
        return notificationRepository.countByUserIdAndReadFalse(requireUser(user));
    }

    // ------------------------------------------------------------------ update

    @Transactional
    public NotificationView markRead(User user, Long notificationId) {
        Long userId = requireUser(user);
        UserNotification notification = owned(notificationId, userId);
        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(LocalDateTime.now(clock));
            notificationRepository.save(notification);
        }
        return view(notification);
    }

    @Transactional
    public long markAllRead(User user) {
        return notificationRepository.markAllRead(requireUser(user), LocalDateTime.now(clock));
    }

    // ------------------------------------------------------------------ delete

    @Transactional
    public void delete(User user, Long notificationId) {
        Long userId = requireUser(user);
        UserNotification notification = owned(notificationId, userId);
        notificationRepository.delete(notification);
    }

    @Transactional
    public long clearAll(User user) {
        return notificationRepository.deleteByUserId(requireUser(user));
    }

    // ------------------------------------------------------------- preferences

    @Transactional(readOnly = true)
    public PreferencesView preferences(User user) {
        requireUser(user);
        return preferenceView(preferencesOf(user, false));
    }

    @Transactional
    public PreferencesView updatePreferences(User user, PreferencesUpdate request) {
        requireUser(user);
        NotificationPreference preferences = preferencesOf(user, true);

        if (request.bookingNotificationsEnabled() != null) {
            preferences.setBookingNotificationsEnabled(request.bookingNotificationsEnabled());
        }
        if (request.paymentNotificationsEnabled() != null) {
            preferences.setPaymentNotificationsEnabled(request.paymentNotificationsEnabled());
        }
        if (request.showRemindersEnabled() != null) {
            preferences.setShowRemindersEnabled(request.showRemindersEnabled());
        }
        if (request.watchlistNotificationsEnabled() != null) {
            preferences.setWatchlistNotificationsEnabled(request.watchlistNotificationsEnabled());
        }
        if (request.rewardNotificationsEnabled() != null) {
            preferences.setRewardNotificationsEnabled(request.rewardNotificationsEnabled());
        }
        if (request.promotionalNotificationsEnabled() != null) {
            preferences.setPromotionalNotificationsEnabled(request.promotionalNotificationsEnabled());
        }
        if (request.emailNotificationsEnabled() != null) {
            preferences.setEmailNotificationsEnabled(request.emailNotificationsEnabled());
        }

        preferences.setUpdatedAt(LocalDateTime.now(clock));
        return preferenceView(preferenceRepository.save(preferences));
    }

    private NotificationPreference preferencesOf(User user, boolean create) {
        return preferenceRepository.findByUserId(user.getId()).orElseGet(() -> {
            NotificationPreference fresh = new NotificationPreference();
            fresh.setUser(user);
            fresh.setUpdatedAt(LocalDateTime.now(clock));
            return create ? preferenceRepository.save(fresh) : fresh;
        });
    }

    // ------------------------------------------------------------------ helper

    private UserNotification owned(Long notificationId, Long userId) {
        if (notificationId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Notification id is required.");
        }
        return notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Notification not found."));
    }

    private Long requireUser(User user) {
        if (user == null || user.getId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required.");
        }
        return user.getId();
    }

    private String normalizeCategory(String category) {
        String value = trimToNull(category);
        if (value == null) return null;
        String normalized = value.toUpperCase(Locale.ROOT);
        if (!CATEGORIES.contains(normalized)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported notification category.");
        }
        return normalized;
    }

    private int boundedSize(int size) {
        return Math.max(1, Math.min(size, MAX_PAGE_SIZE));
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private NotificationView view(UserNotification notification) {
        return new NotificationView(
                notification.getId(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getNotificationType(),
                notification.getCategory(),
                notification.getReferenceType(),
                notification.getReferenceId(),
                notification.getActionUrl(),
                notification.isRead(),
                notification.getReadAt(),
                notification.getCreatedAt(),
                notification.getMetadata());
    }

    private PreferencesView preferenceView(NotificationPreference p) {
        return new PreferencesView(
                p.isBookingNotificationsEnabled(),
                p.isPaymentNotificationsEnabled(),
                p.isShowRemindersEnabled(),
                p.isWatchlistNotificationsEnabled(),
                p.isRewardNotificationsEnabled(),
                p.isPromotionalNotificationsEnabled(),
                p.isEmailNotificationsEnabled());
    }
}
