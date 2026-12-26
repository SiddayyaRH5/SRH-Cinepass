
package com.srh.cinepass.repository;

import com.srh.cinepass.entity.Seat;


import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SeatRepository extends JpaRepository<Seat, Long> {

    // Get all seats belonging to a show.
    List<Seat> findByShowId(Long showId);

    Optional<Seat> findByShowIdAndSeatNumber(Long showId, String seatNumber);

    // Get seats in a consistent order for the seat layout.
    List<Seat> findByShowIdOrderByIdAsc(Long showId);

    // Scalar ID lookup so unlocked Seat entities do not pollute Hibernate's L1 cache before locking.
    @Query("""
            SELECT s.id FROM Seat s
            WHERE s.show.id = :showId
              AND s.seatNumber IN :seatNumbers
            ORDER BY s.id ASC
            """)
    List<Long> findSeatIdsByShowIdAndSeatNumbersOrderByIdAsc(
            @Param("showId") Long showId,
            @Param("seatNumbers") Collection<String> seatNumbers);

    // Lock a single seat row while a booking/cancellation transaction is in progress.
    @Query(value = "SELECT * FROM seats WHERE id = :seatId FOR UPDATE", nativeQuery = true)
    Optional<Seat> findByIdForUpdate(@Param("seatId") Long seatId);

    // Lock all target seat rows atomically in strict ascending ID order (TiDB/MySQL/H2 compatible).
    @Query(
            value = "SELECT * FROM seats WHERE id IN (:seatIds) ORDER BY id ASC FOR UPDATE",
            nativeQuery = true)
    List<Seat> findAllByIdInOrderByIdAscForUpdate(@Param("seatIds") Collection<Long> seatIds);

    // Atomic conditional reservation guard; returns count of seats actually reserved.
    @Modifying(flushAutomatically = true)
    @Query(
            value = """
                    UPDATE seats
                    SET reserved_by_booking_id = :bookingId,
                        reserved_until = :reservedUntil
                    WHERE id IN (:seatIds)
                      AND booked = false
                      AND (reserved_until IS NULL OR reserved_until <= :now)
                    """,
            nativeQuery = true)
    int reserveSeatsAtomically(
            @Param("seatIds") Collection<Long> seatIds,
            @Param("bookingId") Long bookingId,
            @Param("reservedUntil") LocalDateTime reservedUntil,
            @Param("now") LocalDateTime now);

    // Atomic conditional confirmation guard; never overwrites a booked seat or another active hold.
    @Modifying(flushAutomatically = true)
    @Query(
            value = """
                    UPDATE seats
                    SET booked = true,
                        reserved_by_booking_id = NULL,
                        reserved_until = NULL
                    WHERE id IN (:seatIds)
                      AND booked = false
                      AND (reserved_by_booking_id = :bookingId
                           OR reserved_until IS NULL
                           OR reserved_until <= :now)
                    """,
            nativeQuery = true)
    int confirmSeatsAtomically(
            @Param("seatIds") Collection<Long> seatIds,
            @Param("bookingId") Long bookingId,
            @Param("now") LocalDateTime now);

    // Get already-booked seats for a show.
    List<Seat> findByShowIdAndBookedTrue(Long showId);

    // Used to guarantee seat generation never runs twice for the same show.
    long countByShowId(Long showId);

    /*
     * Availability aggregate for a page of shows. One row per show:
     * [showId, totalSeats, unavailableSeats]. A seat counts as unavailable
     * when it is permanently booked or has an active temporary reservation.
     */
    @Query("""
            SELECT s.show.id,
                   COUNT(s),
                   SUM(CASE WHEN s.booked = true
                             OR (s.reservedUntil IS NOT NULL AND s.reservedUntil > :now)
                        THEN 1 ELSE 0 END)
            FROM Seat s
            WHERE s.show.id IN :showIds
            GROUP BY s.show.id
            """)
    List<Object[]> countAvailability(
            @Param("showIds") List<Long> showIds,
            @Param("now") LocalDateTime now);

    /**
     * Seats that still represent customer activity. A show with any such seat
     * is retained for history even if its booking row is missing.
     */
    @Query("""
            SELECT COUNT(s) FROM Seat s
            WHERE s.show.id = :showId
              AND (s.booked = true
                   OR (s.reservedUntil IS NOT NULL AND s.reservedUntil > :now))
            """)
    long countActiveReservationsByShowId(
            @Param("showId") Long showId,
            @Param("now") LocalDateTime now);

    // Delete seats belonging to a show.
    void deleteByShowId(Long showId);
}
