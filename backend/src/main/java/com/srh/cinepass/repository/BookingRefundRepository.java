package com.srh.cinepass.repository;

import com.srh.cinepass.entity.BookingRefund;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface BookingRefundRepository extends JpaRepository<BookingRefund, Long> {

    Optional<BookingRefund> findByIdempotencyKey(String idempotencyKey);

    Optional<BookingRefund> findByAllocationKey(String allocationKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM BookingRefund r WHERE r.id = :id")
    Optional<BookingRefund> findByIdForUpdate(@Param("id") Long id);

    Optional<BookingRefund> findByRazorpayRefundId(String razorpayRefundId);

    List<BookingRefund> findAllByBookingIdOrderByIdDesc(Long bookingId);

    List<BookingRefund> findAllByCancellationIdOrderByIdDesc(Long cancellationId);

    List<BookingRefund> findAllByTicketIdOrderByIdDesc(Long ticketId);

    List<BookingRefund> findAllByCancellationUnitIdOrderByIdDesc(Long unitId);

    List<BookingRefund> findAllByStatus(String status);

    @Query("SELECT r FROM BookingRefund r WHERE r.status IN :statuses ORDER BY r.id ASC")
    List<BookingRefund> findAllByStatuses(@Param("statuses") List<String> statuses);
}
