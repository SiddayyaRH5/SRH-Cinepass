package com.srh.cinepass.service;

import com.srh.cinepass.dto.RewardSummaryView;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.SupportStatus;
import com.srh.cinepass.entity.SupportTicket;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.repository.SupportTicketRepository;
import com.srh.cinepass.repository.UserRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Builds the minimum account-specific context the assistant is allowed to
 * see. No email addresses, phone numbers, payment ids, tokens or JWT claims
 * are ever included. The provider receives only the returned summary string.
 */
@Service
public class AiContextService {

    private final RewardService rewardService;
    private final BookingService bookingService;
    private final SupportTicketRepository supportTicketRepository;
    private final UserRepository userRepository;

    public AiContextService(
            RewardService rewardService,
            BookingService bookingService,
            SupportTicketRepository supportTicketRepository,
            UserRepository userRepository) {

        this.rewardService = rewardService;
        this.bookingService = bookingService;
        this.supportTicketRepository = supportTicketRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public String buildContext(Long userId) {
        if (userId == null) {
            return "The customer is not signed in. Give general guidance only.";
        }

        StringBuilder context = new StringBuilder(600);
        context.append("Authenticated customer account context (minimum necessary):\n");

        User user = userRepository.findById(userId).orElse(null);
        if (user != null && user.getName() != null && !user.getName().isBlank()) {
            context.append("- Name: ").append(sanitize(user.getName(), 80)).append('\n');
        }

        try {
            RewardSummaryView reward = rewardService.summary(userId);
            context.append("- Reward tier: ")
                    .append(reward.tier() == null ? "BRONZE" : reward.tier()).append('\n');
            context.append("- Available reward points: ").append(reward.availablePoints()).append('\n');
            context.append("- Lifetime reward points: ").append(reward.lifetimePoints()).append('\n');
            context.append("- Referral code available: ")
                    .append(reward.referralCode() != null && !reward.referralCode().isBlank())
                    .append('\n');
        } catch (RuntimeException ex) {
            context.append("- Reward information is temporarily unavailable\n");
        }

        try {
            List<Booking> bookings = bookingService.getBookingsByUser(String.valueOf(userId));
            int recent = Math.min(3, bookings.size());
            context.append("- Recent bookings ( newest ").append(recent).append(" ):\n");
            for (int i = 0; i < recent; i++) {
                Booking booking = bookings.get(i);
                context.append("  * booking #").append(booking.getId())
                        .append(", status ").append(booking.getStatus() == null ? "UNKNOWN" : booking.getStatus())
                        .append(", payment ").append(booking.getPaymentStatus() == null
                                ? "UNKNOWN" : booking.getPaymentStatus())
                        .append(", show date ").append(booking.getShow() == null
                                ? "unknown" : booking.getShow().getShowDate())
                        .append('\n');
            }
        } catch (RuntimeException ex) {
            context.append("- Booking information is temporarily unavailable\n");
        }

        try {
            long openTickets = supportTicketRepository.findAllByUserIdOrderByCreatedAtDesc(userId)
                    .stream()
                    .filter(ticket -> ticket.getStatus() != null
                            && ticket.getStatus() != SupportStatus.RESOLVED
                            && ticket.getStatus() != SupportStatus.CLOSED)
                    .count();
            context.append("- Open support tickets: ").append(openTickets).append('\n');
        } catch (RuntimeException ex) {
            context.append("- Support ticket information is temporarily unavailable\n");
        }

        context.append("Never report payment success, refund success, cancellation or reward changes "
                + "unless the backend has confirmed them. Do not perform financial actions.\n");

        return context.toString();
    }

    private String sanitize(String value, int maxLength) {
        String cleaned = value.replaceAll("[\\p{Cntrl}]", " ").trim();
        return cleaned.substring(0, Math.min(cleaned.length(), maxLength));
    }
}
