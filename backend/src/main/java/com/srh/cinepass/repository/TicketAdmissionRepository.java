package com.srh.cinepass.repository;

import com.srh.cinepass.entity.TicketAdmission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TicketAdmissionRepository extends JpaRepository<TicketAdmission, Long> {

    Optional<TicketAdmission> findByAdmissionKey(String admissionKey);

    Optional<TicketAdmission> findByRequestId(String requestId);

    Optional<TicketAdmission> findByBookingIdAndSeatNumber(Long bookingId, String seatNumber);

    List<TicketAdmission> findAllByBookingIdOrderByIdAsc(Long bookingId);

    @Query("""
            SELECT a
            FROM TicketAdmission a, Ticket t
            WHERE a.bookingId IN :bookingIds
              AND t.id = a.ticketId
              AND t.booking.id = a.bookingId
            """)
    List<TicketAdmission> findAllWithTicketMatchingBookingIds(
            @Param("bookingIds") List<Long> bookingIds);

    boolean existsByBookingIdAndSeatNumber(Long bookingId, String seatNumber);

    /** Guards physical deletion: admission history must never be orphaned. */
    boolean existsByShowId(Long showId);

    List<TicketAdmission> findAllByShowId(Long showId);

    /**
     * Keeps the admission row and its audit fields, but replaces the live show
     * reference with the immutable snapshot before the show is deleted.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE TicketAdmission a
            SET a.showId = null,
                a.showSnapshotId = :snapshotId
            WHERE a.showId = :showId
            """)
    int detachFromShow(
            @Param("showId") Long showId,
            @Param("snapshotId") Long snapshotId);
}
