package com.srh.cinepass.service;

import com.srh.cinepass.entity.SupportNotification;

import com.srh.cinepass.repository.SupportNotificationRepository;

import com.srh.cinepass.dto.SupportNotificationView;
import com.srh.cinepass.entity.SupportNotification;
import com.srh.cinepass.repository.SupportNotificationRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class SupportNotificationService {

    private final SupportNotificationRepository notificationRepository;

    public SupportNotificationService(SupportNotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    @Transactional(readOnly = true)
    public List<SupportNotificationView> list(Long userId) {
        return notificationRepository.findAllByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(SupportNotificationView::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return notificationRepository.countByUserIdAndReadFalse(userId);
    }

    @Transactional
    public void notify(Long userId, Long ticketId, String type, String message) {
        SupportNotification notification = new SupportNotification();
        notification.setUserId(userId);
        notification.setTicketId(ticketId);
        notification.setNotificationType(type);
        // Keep the record bounded so a malformed internal message cannot
        // break the customer endpoint.
        notification.setMessage(message == null ? "Your support ticket was updated"
                : message.substring(0, Math.min(message.length(), 500)));
        notificationRepository.saveAndFlush(notification);
    }

    @Transactional
    public void markAllRead(Long userId) {
        notificationRepository.findAllByUserIdOrderByCreatedAtDesc(userId)
                .forEach(notification -> notification.setRead(true));
    }
}
