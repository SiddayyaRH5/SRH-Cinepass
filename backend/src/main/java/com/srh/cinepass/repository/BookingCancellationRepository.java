package com.srh.cinepass.repository;

import com.srh.cinepass.entity.BookingCancellation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BookingCancellationRepository extends JpaRepository<BookingCancellation, Long> {

    Optional<BookingCancellation> findByIdempotencyKey(String idempotencyKey);

    List<BookingCancellation> findAllByBookingIdOrderByIdDesc(Long bookingId);
}
