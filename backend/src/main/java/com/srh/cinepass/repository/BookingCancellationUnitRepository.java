package com.srh.cinepass.repository;

import com.srh.cinepass.entity.BookingCancellationUnit;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BookingCancellationUnitRepository extends JpaRepository<BookingCancellationUnit, Long> {

    List<BookingCancellationUnit> findAllByBookingId(Long bookingId);

    List<BookingCancellationUnit> findAllByBookingIdIn(List<Long> bookingIds);

    /** Locked, id-ordered read so overlapping cancellations serialise deterministically. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM BookingCancellationUnit u WHERE u.bookingId = :bookingId ORDER BY u.id ASC")
    List<BookingCancellationUnit> findAllByBookingIdForUpdate(@Param("bookingId") Long bookingId);

    List<BookingCancellationUnit> findAllByCancellationId(Long cancellationId);
}
