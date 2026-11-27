package com.srh.cinepass.service;

import com.srh.cinepass.dto.SupportMessageRequest;
import com.srh.cinepass.dto.SupportMessageView;
import com.srh.cinepass.dto.SupportPriorityUpdateRequest;
import com.srh.cinepass.dto.SupportStatusUpdateRequest;
import com.srh.cinepass.dto.SupportTicketView;
import com.srh.cinepass.entity.SupportCategory;
import com.srh.cinepass.entity.SupportMessage;
import com.srh.cinepass.entity.SupportPriority;
import com.srh.cinepass.entity.SupportStatus;
import com.srh.cinepass.entity.SupportTicket;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.exception.SupportTicketNotFoundException;
import com.srh.cinepass.exception.SupportTicketOperationException;
import com.srh.cinepass.repository.SupportMessageRepository;
import com.srh.cinepass.repository.SupportTicketRepository;
import com.srh.cinepass.repository.UserRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class AdminSupportService {

    private static final Map<SupportStatus, List<SupportStatus>> ALLOWED_TRANSITIONS = Map.of(
            SupportStatus.OPEN, List.of(SupportStatus.IN_PROGRESS, SupportStatus.WAITING_FOR_CUSTOMER,
                    SupportStatus.RESOLVED, SupportStatus.CLOSED),
            SupportStatus.IN_PROGRESS, List.of(SupportStatus.WAITING_FOR_CUSTOMER, SupportStatus.RESOLVED,
                    SupportStatus.CLOSED),
            SupportStatus.WAITING_FOR_CUSTOMER, List.of(SupportStatus.IN_PROGRESS, SupportStatus.RESOLVED,
                    SupportStatus.CLOSED),
            SupportStatus.RESOLVED, List.of(SupportStatus.CLOSED, SupportStatus.OPEN));

    private final SupportTicketRepository supportTicketRepository;
    private final SupportMessageRepository supportMessageRepository;
    private final UserRepository userRepository;
    private final Clock clock;
    private final SupportNotificationService notificationService;

    public AdminSupportService(
            SupportTicketRepository supportTicketRepository,
            SupportMessageRepository supportMessageRepository,
            UserRepository userRepository,
            Clock clock,
            SupportNotificationService notificationService) {

        this.supportTicketRepository = supportTicketRepository;
        this.supportMessageRepository = supportMessageRepository;
        this.userRepository = userRepository;
        this.clock = clock;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public List<SupportTicketView> listTickets(
            SupportStatus status,
            SupportPriority priority,
            SupportCategory category,
            String search,
            LocalDateTime fromDate,
            LocalDateTime toDate,
            String sort) {

        List<SupportTicket> tickets;

        if (status != null && priority != null) {
            tickets = supportTicketRepository.findAllByStatusAndPriorityOrderByCreatedAtDesc(status, priority);
        } else if (status != null && category != null) {
            tickets = supportTicketRepository.findAllByStatusAndCategoryOrderByCreatedAtDesc(status, category);
        } else if (status != null) {
            tickets = supportTicketRepository.findAllByStatusOrderByCreatedAtDesc(status);
        } else if ("priority".equalsIgnoreCase(sort)) {
            tickets = supportTicketRepository.findAllByOrderByPriorityAscCreatedAtDesc();
        } else {
            tickets = supportTicketRepository.findAllByOrderByCreatedAtDesc();
        }

        String needle = search == null || search.isBlank() ? null : search.trim().toLowerCase(Locale.ROOT);

        return tickets.stream()
                .filter(ticket -> priority == null || priority.equals(ticket.getPriority()))
                .filter(ticket -> category == null || category.equals(ticket.getCategory()))
                .filter(ticket -> needle == null || matchesSearch(ticket, needle))
                .filter(ticket -> fromDate == null
                        || (ticket.getCreatedAt() != null && !ticket.getCreatedAt().isBefore(fromDate)))
                .filter(ticket -> toDate == null
                        || (ticket.getCreatedAt() != null && !ticket.getCreatedAt().isAfter(toDate)))
                .sorted((a, b) -> {
                    if ("oldest".equalsIgnoreCase(sort)) {
                        return compareNullsFirst(a.getCreatedAt(), b.getCreatedAt());
                    }
                    if ("priority".equalsIgnoreCase(sort)) {
                        int byPriority = Integer.compare(priorityRank(a), priorityRank(b));
                        if (byPriority != 0) {
                            return byPriority;
                        }
                    }
                    return compareNullsLast(b.getCreatedAt(), a.getCreatedAt());
                })
                .map(this::toView)
                .toList();
    }

    private boolean matchesSearch(SupportTicket ticket, String needle) {
        return contains(ticket.getTicketReference(), needle)
                || contains(ticket.getSubject(), needle)
                || contains(ticket.getDescription(), needle);
    }

    private boolean contains(String value, String needle) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needle);
    }

    private int compareNullsFirst(java.time.LocalDateTime a, java.time.LocalDateTime b) {
        if (a == null && b == null) return 0;
        if (a == null) return -1;
        if (b == null) return 1;
        return a.compareTo(b);
    }

    private int compareNullsLast(java.time.LocalDateTime a, java.time.LocalDateTime b) {
        if (a == null && b == null) return 0;
        if (a == null) return 1;
        if (b == null) return -1;
        return a.compareTo(b);
    }

    private int priorityRank(SupportTicket ticket) {
        if (ticket.getPriority() == null) {
            return 99;
        }
        return switch (ticket.getPriority()) {
            case URGENT -> 0;
            case HIGH -> 1;
            case MEDIUM -> 2;
            case LOW -> 3;
        };
    }

    @Transactional(readOnly = true)
    public SupportTicketView getTicket(Long ticketId) {
        SupportTicket ticket = supportTicketRepository.findById(ticketId)
                .orElseThrow(SupportTicketNotFoundException::new);

        return toView(ticket);
    }

    @Transactional
    public SupportTicketView updateStatus(Long ticketId, SupportStatusUpdateRequest request) {
        SupportTicket ticket = supportTicketRepository.findById(ticketId)
                .orElseThrow(SupportTicketNotFoundException::new);

        SupportStatus from = ticket.getStatus();
        SupportStatus to = request.getStatus();

        if (from == null || to == null || !ALLOWED_TRANSITIONS.getOrDefault(from, List.of()).contains(to)) {
            throw new SupportTicketOperationException(
                    "Invalid status transition from " + from + " to " + to);
        }

        LocalDateTime now = LocalDateTime.now(clock);
        ticket.setStatus(to);
        ticket.setUpdatedAt(now);

        if (SupportStatus.RESOLVED.equals(to)) {
            ticket.setResolvedAt(now);
        }
        if (SupportStatus.CLOSED.equals(to)) {
            ticket.setClosedAt(now);
        }
        if (SupportStatus.OPEN.equals(to)) {
            // A reopened ticket starts a fresh resolution window.
            ticket.setResolvedAt(null);
            ticket.setClosedAt(null);
        }

        SupportTicket saved = supportTicketRepository.saveAndFlush(ticket);

        notificationService.notify(
                ticket.getUserId(),
                ticket.getId(),
                "STATUS_CHANGE",
                "Your support ticket " + ticket.getTicketReference()
                        + " is now " + to.name().replace('_', ' ').toLowerCase(Locale.ROOT));

        return toView(saved);
    }

    @Transactional
    public SupportTicketView updatePriority(Long ticketId, SupportPriorityUpdateRequest request) {
        SupportTicket ticket = supportTicketRepository.findById(ticketId)
                .orElseThrow(SupportTicketNotFoundException::new);

        ticket.setPriority(request.getPriority() == null
                ? SupportPriority.MEDIUM : request.getPriority());
        ticket.setUpdatedAt(LocalDateTime.now(clock));

        SupportTicket saved = supportTicketRepository.saveAndFlush(ticket);

        return toView(saved);
    }

    @Transactional
    public SupportMessageView addAgentMessage(
            Long ticketId, Long agentUserId, SupportMessageRequest request, boolean internalNote) {

        SupportTicket ticket = supportTicketRepository.findById(ticketId)
                .orElseThrow(SupportTicketNotFoundException::new);

        User agent = userRepository.findById(agentUserId).orElse(null);

        SupportMessage message = new SupportMessage();
        message.setTicket(ticket);
        message.setAuthor(agent);
        message.setAuthorRole("AGENT");
        message.setBody(request.getBody());
        message.setInternalNote(internalNote);
        message.setCreatedAt(LocalDateTime.now(clock));
        message.setUpdatedAt(LocalDateTime.now(clock));
        SupportMessage saved = supportMessageRepository.saveAndFlush(message);

        if (SupportStatus.OPEN.equals(ticket.getStatus())) {
            ticket.setStatus(SupportStatus.IN_PROGRESS);
            ticket.setUpdatedAt(LocalDateTime.now(clock));
        }

        if (!internalNote) {
            notificationService.notify(
                    ticket.getUserId(),
                    ticket.getId(),
                    "AGENT_REPLY",
                    "A support agent replied to ticket " + ticket.getTicketReference());
        }

        return SupportMessageView.from(saved);
    }

    @Transactional(readOnly = true)
    public List<SupportMessageView> listMessages(Long ticketId) {
        SupportTicket ticket = supportTicketRepository.findById(ticketId)
                .orElseThrow(SupportTicketNotFoundException::new);

        return supportMessageRepository.findAllByTicketIdOrderByCreatedAtAsc(ticket.getId())
                .stream()
                .map(SupportMessageView::from)
                .toList();
    }

    @Transactional
    public SupportTicketView assign(Long ticketId, Long agentUserId) {
        SupportTicket ticket = supportTicketRepository.findById(ticketId)
                .orElseThrow(SupportTicketNotFoundException::new);

        User agent = userRepository.findById(agentUserId)
                .orElseThrow(() -> new SupportTicketOperationException("Support agent not found"));

        String role = agent.getRole() == null ? "" : agent.getRole().toUpperCase(Locale.ROOT);
        if (!"STAFF".equals(role) && !"ADMIN".equals(role)) {
            throw new SupportTicketOperationException(
                    "Tickets can only be assigned to staff or administrators");
        }

        ticket.setAssignedToUserId(agentUserId);
        ticket.setUpdatedAt(LocalDateTime.now(clock));

        SupportTicket saved = supportTicketRepository.saveAndFlush(ticket);
        return toView(saved);
    }

    private SupportTicketView toView(SupportTicket ticket) {
        String customerName = userRepository.findById(ticket.getUserId())
                .map(User::getName)
                .orElse(null);

        return SupportTicketView.from(ticket, customerName);
    }
}
