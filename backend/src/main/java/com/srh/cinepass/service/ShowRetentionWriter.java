package com.srh.cinepass.service;

import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.Location;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.RetainedBookingSnapshot;
import com.srh.cinepass.entity.RetainedShowSnapshot;
import com.srh.cinepass.entity.RetainedTicketSnapshot;
import com.srh.cinepass.entity.Seat;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.Theatre;
import com.srh.cinepass.entity.Ticket;
import com.srh.cinepass.repository.BookingRepository;
import com.srh.cinepass.repository.RetainedBookingSnapshotRepository;
import com.srh.cinepass.repository.RetainedShowSnapshotRepository;
import com.srh.cinepass.repository.RetainedTicketSnapshotRepository;
import com.srh.cinepass.repository.SeatRepository;
import com.srh.cinepass.repository.ShowRepository;
import com.srh.cinepass.repository.TicketAdmissionRepository;
import com.srh.cinepass.repository.TicketRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Writes the immutable history of a show before the live catalogue row is
 * removed.
 *
 * <p>Every method here runs inside the caller's transaction. If writing a
 * snapshot fails, the show deletion is rolled back as well, so a show can never
 * disappear without its history.</p>
 */
@Service
public class ShowRetentionWriter {

    private static final Logger log =
            LoggerFactory.getLogger(ShowRetentionWriter.class);

    private final ShowRepository showRepository;
    private final BookingRepository bookingRepository;
    private final SeatRepository seatRepository;
    private final TicketRepository ticketRepository;
    private final TicketAdmissionRepository admissionRepository;
    private final RetainedShowSnapshotRepository showSnapshotRepository;
    private final RetainedBookingSnapshotRepository bookingSnapshotRepository;
    private final RetainedTicketSnapshotRepository ticketSnapshotRepository;
    private final ShowEndTimeCalculator endTimeCalculator;

    public ShowRetentionWriter(
            ShowRepository showRepository,
            BookingRepository bookingRepository,
            SeatRepository seatRepository,
            TicketRepository ticketRepository,
            TicketAdmissionRepository admissionRepository,
            RetainedShowSnapshotRepository showSnapshotRepository,
            RetainedBookingSnapshotRepository bookingSnapshotRepository,
            RetainedTicketSnapshotRepository ticketSnapshotRepository,
            ShowEndTimeCalculator endTimeCalculator) {

        this.showRepository = showRepository;
        this.bookingRepository = bookingRepository;
        this.seatRepository = seatRepository;
        this.ticketRepository = ticketRepository;
        this.admissionRepository = admissionRepository;
        this.showSnapshotRepository = showSnapshotRepository;
        this.bookingSnapshotRepository = bookingSnapshotRepository;
        this.ticketSnapshotRepository = ticketSnapshotRepository;
        this.endTimeCalculator = endTimeCalculator;
    }

    /**
     * Creates (or returns) the immutable show, booking and ticket snapshots.
     * Re-running it is a no-op, which makes the pre-activation backfill safe.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public RetainedShowSnapshot ensureSnapshot(Long showId, LocalDateTime now) {

        Show show = showRepository.findById(showId).orElse(null);

        if (show == null) {
            return null;
        }

        List<Booking> bookings = bookingRepository.findByShowId(showId);

        RetainedShowSnapshot snapshot = showSnapshotRepository.findByShowId(showId)
                .orElseGet(() -> {
                    RetainedShowSnapshot created = new RetainedShowSnapshot();
                    created.setShowId(showId);
                    created.setSnapshotCreatedAt(now);
                    return created;
                });

        applyShow(snapshot, show, bookings.size());
        snapshot = showSnapshotRepository.saveAndFlush(snapshot);

        for (Booking booking : bookings) {
            RetainedBookingSnapshot bookingSnapshot =
                    ensureBookingSnapshot(booking, snapshot.getId(), now);
            ensureTicketSnapshots(booking, bookingSnapshot.getId(), now);
        }

        return snapshot;
    }

    /**
     * Removes the live show after every dependent history row has been
     * snapshotted and detached. No booking, ticket, refund, reward or
     * admission row is deleted.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteShow(Long showId, Long snapshotId) {

        bookingRepository.detachFromShow(showId, showSnapshotRepository.findById(snapshotId)
                .orElseThrow(() -> new IllegalStateException(
                        "Show snapshot disappeared before deletion: " + snapshotId)));

        admissionRepository.detachFromShow(showId, snapshotId);

        seatRepository.deleteByShowId(showId);
        showRepository.deleteById(showId);

        log.info("Permanently removed show {} after snapshot {}", showId, snapshotId);
    }

    private RetainedBookingSnapshot ensureBookingSnapshot(
            Booking booking,
            Long showSnapshotId,
            LocalDateTime now) {

        RetainedBookingSnapshot snapshot = bookingSnapshotRepository
                .findByBookingId(booking.getId())
                .orElseGet(() -> {
                    RetainedBookingSnapshot created = new RetainedBookingSnapshot();
                    created.setBookingId(booking.getId());
                    created.setSnapshotCreatedAt(now);
                    return created;
                });

        snapshot.setShowSnapshotId(showSnapshotId);
        snapshot.setUserId(booking.getUserId());
        snapshot.setUserEmail(booking.getUserEmail());
        snapshot.setStatus(booking.getStatus());
        snapshot.setBookingDate(booking.getBookingDate());
        snapshot.setTotalAmount(booking.getTotalAmount());
        snapshot.setCurrency("INR");
        snapshot.setNumberOfSeats(booking.getNumberOfSeats());
        snapshot.setSeatNumbers(join(booking.getSeatNumbers()));
        snapshot.setPaymentStatus(booking.getPaymentStatus());
        snapshot.setRazorpayOrderId(booking.getRazorpayOrderId());
        snapshot.setRazorpayPaymentId(booking.getRazorpayPaymentId());
        snapshot.setCapturedAmountPaise(booking.getCapturedAmountPaise());
        snapshot.setCancellationStatus(booking.getCancellationStatus());

        return bookingSnapshotRepository.saveAndFlush(snapshot);
    }

    private void ensureTicketSnapshots(
            Booking booking,
            Long bookingSnapshotId,
            LocalDateTime now) {

        for (Ticket ticket : ticketRepository.findAllByBookingId(booking.getId())) {
            RetainedTicketSnapshot snapshot = ticketSnapshotRepository
                    .findByTicketId(ticket.getId())
                    .orElseGet(() -> {
                        RetainedTicketSnapshot created = new RetainedTicketSnapshot();
                        created.setTicketId(ticket.getId());
                        created.setSnapshotCreatedAt(now);
                        return created;
                    });

            snapshot.setBookingId(booking.getId());
            snapshot.setBookingSnapshotId(bookingSnapshotId);
            snapshot.setTicketReference(ticket.getTicketReference());
            snapshot.setStatus(ticket.getStatus() == null ? null : ticket.getStatus().name());
            snapshot.setTicketCreatedAt(ticket.getCreatedAt());
            snapshot.setVerifiedAt(ticket.getVerifiedAt());
            snapshot.setCancelledAt(ticket.getCancelledAt());
            snapshot.setAllocatedAmountPaise(ticket.getAllocatedAmountPaise());
            snapshot.setCancellationId(ticket.getCancellationId());
            snapshot.setSeatNumber(ticket.getSeatNumber());

            ticketSnapshotRepository.saveAndFlush(snapshot);
        }
    }

    private void applyShow(
            RetainedShowSnapshot snapshot,
            Show show,
            int bookingCount) {

        Movie movie = show.getMovie();
        Theatre theatre = show.getTheatre();
        Location location = theatre == null ? null : theatre.getLocation();

        snapshot.setMovieId(movie == null ? null : movie.getId());
        snapshot.setMovieTmdbId(movie == null ? null : movie.getTmdbId());
        snapshot.setMovieTitle(movie == null ? null : movie.getTitle());
        snapshot.setMoviePosterUrl(movie == null ? null : movie.getPosterUrl());
        snapshot.setMovieBackdropUrl(movie == null ? null : movie.getBackdropUrl());
        snapshot.setMovieReleaseDate(movie == null ? null : movie.getReleaseDate());
        snapshot.setMovieLanguage(movie == null ? null : movie.getLanguage());
        snapshot.setMovieGenre(movie == null ? null : movie.getGenre());
        snapshot.setMovieDuration(movie == null ? null : movie.getDuration());

        snapshot.setTheatreId(theatre == null ? null : theatre.getId());
        snapshot.setTheatreName(theatre == null ? null : theatre.getName());
        snapshot.setTheatreCity(location == null ? null : location.getCity());
        snapshot.setTheatreState(location == null ? null : location.getState());

        snapshot.setShowDateTime(show.getShowDateTime());
        snapshot.setShowEndTime(endTimeCalculator.endTime(show));
        snapshot.setTicketPrice(show.getTicketPrice());
        snapshot.setShowStatus(show.getStatus() == null ? null : show.getStatus().name());

        Set<String> seatLabels = new LinkedHashSet<>();
        for (Seat seat : seatRepository.findByShowIdOrderByIdAsc(show.getId())) {
            if (seat.getSeatNumber() != null) {
                seatLabels.add(seat.getSeatNumber());
            }
        }
        snapshot.setSeatLabels(String.join(",", seatLabels));
        snapshot.setBookingCount(bookingCount);
    }

    private static String join(List<String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        return String.join(",", values);
    }
}
