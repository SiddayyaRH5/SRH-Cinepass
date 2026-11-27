package com.srh.cinepass.repository;

import com.srh.cinepass.entity.SupportCategory;
import com.srh.cinepass.entity.SupportPriority;
import com.srh.cinepass.entity.SupportStatus;
import com.srh.cinepass.entity.SupportTicket;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SupportTicketRepository extends JpaRepository<SupportTicket, Long> {

    List<SupportTicket> findAllByUserIdOrderByCreatedAtDesc(Long userId);

    Optional<SupportTicket> findByTicketReference(String ticketReference);

    Optional<SupportTicket> findByIdAndUserId(Long ticketId, Long userId);

    List<SupportTicket> findAllByStatusOrderByCreatedAtDesc(SupportStatus status);

    List<SupportTicket> findAllByStatusAndPriorityOrderByCreatedAtDesc(
            SupportStatus status, SupportPriority priority);

    public List<SupportTicket> findAllByStatusAndCategoryOrderByCreatedAtDesc(
            SupportStatus status, SupportCategory category);

    List<SupportTicket> findAllByOrderByCreatedAtDesc();

    List<SupportTicket> findAllByOrderByPriorityAscCreatedAtDesc();
}
