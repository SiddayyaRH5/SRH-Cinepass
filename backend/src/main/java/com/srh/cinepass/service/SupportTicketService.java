package com.srh.cinepass.service;

import com.srh.cinepass.dto.SupportMessageRequest;
import com.srh.cinepass.dto.SupportMessageView;
import com.srh.cinepass.dto.SupportTicketCreateRequest;
import com.srh.cinepass.dto.SupportTicketView;
import com.srh.cinepass.entity.SupportCategory;
import com.srh.cinepass.entity.SupportMessage;
import com.srh.cinepass.entity.SupportPriority;
import com.srh.cinepass.entity.SupportStatus;
import com.srh.cinepass.entity.SupportTicket;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.exception.SupportTicketAccessDeniedException;
import com.srh.cinepass.exception.SupportTicketNotFoundException;
import com.srh.cinepass.repository.SupportMessageRepository;
import com.srh.cinepass.repository.SupportTicketRepository;
import com.srh.cinepass.repository.UserRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class SupportTicketService {

    private final SupportTicketRepository supportTicketRepository;
    private final SupportMessageRepository supportMessageRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public SupportTicketService(
            SupportTicketRepository supportTicketRepository,
            SupportMessageRepository supportMessageRepository,
            UserRepository userRepository,
            Clock clock) {

        this.supportTicketRepository = supportTicketRepository;
        this.supportMessageRepository = supportMessageRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();
    private static final String REFERENCE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    private String generateTicketReference(Long userId) {
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder reference = new StringBuilder("SUP-");
            for (int i = 0; i < 10; i++) {
                reference.append(REFERENCE_ALPHABET.charAt(
                        RANDOM.nextInt(REFERENCE_ALPHABET.length())));
            }
            String candidate = reference.toString();
            if (supportTicketRepository.findByTicketReference(candidate).isEmpty()) {
                return candidate;
            }
        }
        throw new com.srh.cinepass.exception.SupportTicketOperationException(
                "A unique support ticket reference could not be generated");
    }

    @Transactional
    public SupportTicketView createTicket(Long userId, SupportTicketCreateRequest request, Long bookingId) {
        return createTicket(userId, request, bookingId, "CUSTOMER");
    }

    @Transactional
    public SupportTicketView createTicket(
            Long userId, SupportTicketCreateRequest request, Long bookingId, String source) {
        LocalDateTime now = LocalDateTime.now(clock);

        SupportTicket ticket = new SupportTicket();
        ticket.setTicketReference(generateTicketReference(userId));
        ticket.setUserId(userId);
        ticket.setSource(source == null || source.isBlank() ? "CUSTOMER" : source);
        ticket.setBookingId(bookingId);
        ticket.setCategory(request.getCategory() == null ? SupportCategory.OTHER : request.getCategory());
        ticket.setSubject(request.getSubject());
        ticket.setDescription(request.getDescription());
        ticket.setPriority(request.getPriority() == null ? SupportPriority.MEDIUM : request.getPriority());
        ticket.setStatus(SupportStatus.OPEN);
        ticket.setCreatedAt(now);
        ticket.setUpdatedAt(now);

        SupportTicket saved = supportTicketRepository.saveAndFlush(ticket);

        User author = userRepository.findById(userId).orElse(null);

        SupportMessage opening = new SupportMessage();
        opening.setTicket(saved);
        opening.setAuthor(author);
        opening.setAuthorRole("CUSTOMER");
        opening.setBody(request.getDescription());
        opening.setInternalNote(false);
        opening.setCreatedAt(now);
        opening.setUpdatedAt(now);
        supportMessageRepository.saveAndFlush(opening);

        return toView(saved, userId);
    }

    @Transactional(readOnly = true)
    public List<SupportTicketView> listTickets(Long userId) {
        return supportTicketRepository.findAllByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(ticket -> toView(ticket, userId))
                .toList();
    }

    @Transactional(readOnly = true)
    public SupportTicketView getTicket(Long ticketId, Long userId) {
        SupportTicket ticket = supportTicketRepository.findByIdAndUserId(ticketId, userId)
                .orElseThrow(SupportTicketAccessDeniedException::new);

        return toView(ticket, userId);
    }

    @Transactional
    public SupportTicketView reopenTicket(Long ticketId, Long userId) {
        SupportTicket ticket = supportTicketRepository.findByIdAndUserId(ticketId, userId)
                .orElseThrow(SupportTicketAccessDeniedException::new);

        if (!SupportStatus.RESOLVED.equals(ticket.getStatus())) {
            throw new com.srh.cinepass.exception.SupportTicketOperationException(
                    "Only a resolved ticket can be reopened");
        }

        ticket.setStatus(SupportStatus.OPEN);
        ticket.setResolvedAt(null);
        ticket.setUpdatedAt(LocalDateTime.now(clock));

        SupportTicket saved = supportTicketRepository.saveAndFlush(ticket);

        return toView(saved, userId);
    }

    @Transactional(readOnly = true)
    public List<SupportMessageView> listMessages(Long ticketId, Long userId) {
        SupportTicket ticket = supportTicketRepository.findByIdAndUserId(ticketId, userId)
                .orElseThrow(SupportTicketAccessDeniedException::new);

        return supportMessageRepository.findAllByTicketIdOrderByCreatedAtAsc(ticket.getId())
                .stream()
                .filter(message -> !message.isInternalNote())
                .map(SupportMessageView::from)
                .toList();
    }

    @Transactional
    public SupportMessageView addCustomerMessage(Long ticketId, Long userId, SupportMessageRequest request) {
        SupportTicket ticket = supportTicketRepository.findById(ticketId)
                .orElseThrow(SupportTicketNotFoundException::new);

        if (!ticket.getUserId().equals(userId)) {
            throw new SupportTicketAccessDeniedException();
        }

        if (SupportStatus.RESOLVED.equals(ticket.getStatus())) {
            ticket.setStatus(SupportStatus.OPEN);
            ticket.setResolvedAt(null);
            ticket.setUpdatedAt(LocalDateTime.now(clock));
        }

        User author = userRepository.findById(userId).orElse(null);

        SupportMessage message = new SupportMessage();
        message.setTicket(ticket);
        message.setAuthor(author);
        message.setAuthorRole("CUSTOMER");
        message.setBody(request.getBody());
        message.setInternalNote(false);
        message.setCreatedAt(LocalDateTime.now(clock));
        message.setUpdatedAt(LocalDateTime.now(clock));
        SupportMessage saved = supportMessageRepository.saveAndFlush(message);

        if (SupportStatus.WAITING_FOR_CUSTOMER.equals(ticket.getStatus())) {
            ticket.setStatus(SupportStatus.IN_PROGRESS);
            ticket.setUpdatedAt(LocalDateTime.now(clock));
        }

        return SupportMessageView.from(saved);
    }

    private SupportTicketView toView(SupportTicket ticket, Long userId) {
        String customerName = userRepository.findById(userId).map(User::getName).orElse(null);

        return SupportTicketView.from(ticket, customerName);
    }
}
