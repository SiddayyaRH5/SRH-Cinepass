
package com.srh.cinepass.repository;

import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.RetainedShowSnapshot;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface BookingRepository
        extends JpaRepository<Booking, Long> {

    List<Booking> findByUserId(String userId);

    @Query("""
        SELECT DISTINCT b
        FROM Booking b
        LEFT JOIN FETCH b.show s
        LEFT JOIN FETCH s.theatre t
        WHERE t.owner.id = :userId
        """)
    List<Booking> findByTheatreOwner(@Param("userId") Long userId);

    /** Confirmed bookings whose show starts inside a reminder window. */
    @Query("""
            SELECT b
            FROM Booking b
            JOIN FETCH b.show s
            WHERE b.status = 'CONFIRMED'
              AND s.showTime BETWEEN :from AND :to
            """)
    List<Booking> findConfirmedBookingsStartingBetween(
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    @Query("""
            SELECT b
            FROM Booking b
            LEFT JOIN FETCH b.show s
            LEFT JOIN FETCH s.movie
            LEFT JOIN FETCH b.showSnapshot ss
            WHERE b.userId = :userId
              AND b.status = 'CONFIRMED'
              AND b.paymentStatus = 'PAID'
              AND (s.movie.id = :movieId OR ss.movieId = :movieId)
            ORDER BY b.bookingDate DESC
            """)
    List<Booking> findPaidConfirmedBookingsForReview(
            @Param("userId") String userId,
            @Param("movieId") Long movieId);

    List<Booking> findByUserEmail(String userEmail);

    List<Booking> findByShowId(Long showId);

    /*
     * Used to decide whether a show may be physically deleted. Any booking
     * (pending, confirmed or cancelled) keeps the show as history.
     */
    boolean existsByShowId(Long showId);

    long countByShowId(Long showId);

    /**
     * A show with a pending booking or an unresolved payment workflow still
     * has an open business obligation and must never be permanently removed.
     */
    @Query("""
            SELECT COUNT(b) FROM Booking b
            WHERE b.show.id = :showId
              AND (b.status = 'PENDING' OR b.paymentRecoveryStatus = 'MANUAL_REVIEW')
            """)
    long countUnresolvedForShow(@Param("showId") Long showId);

    /**
     * Detaches every booking from a show that is about to be permanently
     * removed. The immutable snapshot is attached first, so the customer never
     * loses the movie, theatre, date or time context.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Booking b
            SET b.show = null,
                b.showSnapshot = :snapshot
            WHERE b.show.id = :showId
            """)
    int detachFromShow(
            @Param("showId") Long showId,
            @Param("snapshot") RetainedShowSnapshot snapshot);

    // Find a booking using its Razorpay order ID.
    Optional<Booking> findByRazorpayOrderId(String razorpayOrderId);

    /*
     * Payment confirmation callbacks can be retried. Locking the booking row
     * makes confirmation (and the one-ticket-per-booking insert) serialized.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Booking b WHERE b.razorpayOrderId = :orderId")
    Optional<Booking> findByRazorpayOrderIdForUpdate(
            @Param("orderId") String orderId);

    /*
     * Cancellation and order attachment must serialize with webhook/browser
     * confirmation on the same booking row. Without this lock a stale
     * cancellation can overwrite a captured payment with CANCELLED/FAILED.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Booking b WHERE b.id = :id")
    Optional<Booking> findByIdForUpdate(@Param("id") Long id);

    // Find pending bookings whose temporary reservations have expired.
    List<Booking> findByStatusAndReservationExpiresAtBefore(
            String status,
            LocalDateTime expiryTime);

    // Captured payments that could not be confirmed automatically.
    List<Booking> findByPaymentRecoveryStatusOrderByBookingDateDesc(
            String paymentRecoveryStatus);

    /*
     * ------------------------------------------------------------
     * Movie lifecycle support
     * ------------------------------------------------------------
     *
     * A movie may only be retired when nothing about its bookings is still
     * open. These counts let the lifecycle job decide that without loading
     * any booking into memory.
     */

    /**
     * Bookings of a movie that still have to be fulfilled: pending payment,
     * confirmed, or parked for manual payment review, for a show that has not
     * started yet.
     *
     * <p>A confirmed booking for a show that already happened is fulfilled
     * history. Counting it here would keep every movie that was ever booked in
     * the catalogue forever, so the show start time is part of the predicate.</p>
     */
    @Query("""
            SELECT COUNT(b) FROM Booking b
            WHERE b.show.movie.id = :movieId
              AND b.show.showTime > :now
              AND b.status IN :statuses
            """)
    long countActiveBookingsForMovie(
            @Param("movieId") Long movieId,
            @Param("statuses") List<String> statuses,
            @Param("now") LocalDateTime now);

    /**
     * Bookings of a movie whose payment workflow is still unresolved, for
     * example a captured payment that could not be confirmed automatically.
     */
    @Query("""
            SELECT COUNT(b) FROM Booking b
            WHERE b.show.movie.id = :movieId
              AND b.paymentRecoveryStatus = :recoveryStatus
            """)
    long countUnresolvedPaymentWorkflowsForMovie(
            @Param("movieId") Long movieId,
            @Param("recoveryStatus") String recoveryStatus);

    /*
     * ------------------------------------------------------------
     * Recommendation support
     * ------------------------------------------------------------
     *
     * Booking history is a strong taste signal. Only fulfilled or
     * payment-review bookings count; an abandoned PENDING reservation does
     * not. The result is ordered newest first so "Because you watched" can
     * use the most recent booking without a second query.
     */

    @Query("""
            SELECT b.show.movie.id FROM Booking b
            WHERE b.userId = :userId
              AND b.status IN :statuses
            ORDER BY b.bookingDate DESC
            """)
    List<Long> findEngagedMovieIdsByUserIdOrderByBookingDateDesc(
            @Param("userId") String userId,
            @Param("statuses") List<String> statuses);

    /**
     * Global booking counts per movie, used as a popularity signal.
     */
    @Query("""
            SELECT b.show.movie.id, COUNT(b) FROM Booking b
            WHERE b.status IN :statuses
            GROUP BY b.show.movie.id
            """)
    List<Object[]> countBookingsByMovie(
            @Param("statuses") List<String> statuses);

    /*
     * Existing confirmed bookings (created before this feature) need a ticket
     * too. Backfill is idempotent and only selects bookings without a ticket.
     */
    @Query("""
            SELECT b.id
            FROM Booking b
            WHERE b.status = 'CONFIRMED'
              AND b.paymentStatus = 'PAID'
              AND NOT EXISTS (
                    SELECT t.id FROM Ticket t WHERE t.booking = b
              )
            ORDER BY b.id ASC
            """)
    List<Long> findConfirmedBookingIdsWithoutTicket();
}
