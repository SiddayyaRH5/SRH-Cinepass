package com.srh.cinepass.repository;

import com.srh.cinepass.entity.TicketAdmission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TicketAdmissionRepository extends JpaRepository<TicketAdmission, Long> {

    Optional<TicketAdmission> findByAdmissionKey(String admissionKey);

    Optional<TicketAdmission> findByRequestId(String requestId);

    Optional<TicketAdmission> findByBookingIdAndSeatNumber(Long bookingId, String seatNumber);

    List<TicketAdmission> findAllByBookingIdOrderByIdAsc(Long bookingId);

    boolean existsByBookingIdAndSeatNumber(Long bookingId, String seatNumber);

    /** Guards physical deletion: admission history must never be orphaned. */
    boolean existsByShowId(Long showId);
}
