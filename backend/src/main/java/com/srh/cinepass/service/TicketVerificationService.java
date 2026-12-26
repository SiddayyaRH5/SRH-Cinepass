package com.srh.cinepass.service;

import com.srh.cinepass.dto.SeatAdmissionView;
import com.srh.cinepass.dto.TicketVerificationResponse;
import com.srh.cinepass.dto.VerificationResult;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.BookingCancellationUnit;
import com.srh.cinepass.entity.Ticket;
import com.srh.cinepass.entity.TicketAdmission;
import com.srh.cinepass.entity.TicketStatus;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.exception.TicketAccessDeniedException;
import com.srh.cinepass.repository.BookingCancellationUnitRepository;
import com.srh.cinepass.repository.BookingRepository;
import com.srh.cinepass.repository.TicketAdmissionRepository;
import com.srh.cinepass.repository.TicketRepository;
import com.srh.cinepass.util.SeatLabels;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Seat-aware ticket admission.
 *
 * <p>The QR payload is only an opaque booking-level token. Scanning it is a
 * read-only inspection; admission always requires an explicit seat and is
 * recorded once per seat with database uniqueness as the final authority.</p>
 *
 * <p>Lock order matches cancellation: booking row → ticket row → cancellation
 * units (id ascending) → admission rows.</p>
 */
@Service
public class TicketVerificationService {

    private final TicketRepository ticketRepository;
    private final BookingRepository bookingRepository;
    private final BookingCancellationUnitRepository unitRepository;
    private final TicketAdmissionRepository admissionRepository;
    private final TicketService ticketService;
    private final SecureTicketTokenService tokenService;
    private final Clock clock;
    private final int admissionOpensMinutesBefore;
    private final int admissionClosesMinutesAfter;

    public TicketVerificationService(
            TicketRepository ticketRepository,
            BookingRepository bookingRepository,
            BookingCancellationUnitRepository unitRepository,
            TicketAdmissionRepository admissionRepository,
            TicketService ticketService,
            SecureTicketTokenService tokenService,
            Clock clock,
            @Value("${app.tickets.admission-opens-minutes-before:120}") int admissionOpensMinutesBefore,
            @Value("${app.tickets.admission-closes-minutes-after:30}") int admissionClosesMinutesAfter) {

        this.ticketRepository = ticketRepository;
        this.bookingRepository = bookingRepository;
        this.unitRepository = unitRepository;
        this.admissionRepository = admissionRepository;
        this.ticketService = ticketService;
        this.tokenService = tokenService;
        this.clock = clock;
        this.admissionOpensMinutesBefore = Math.max(0, admissionOpensMinutesBefore);
        this.admissionClosesMinutesAfter = Math.max(0, admissionClosesMinutesAfter);
    }

    /** Read-only inspection of the QR and its current seat states. */
    @Transactional
    public TicketVerificationResponse verify(String rawToken, User staff) {
        if (staff == null) {
            throw new TicketAccessDeniedException();
        }

        String token = rawToken == null ? "" : rawToken.trim();
        if (!tokenService.isWellFormedToken(token)) {
            return invalid();
        }

        Ticket ticket = ticketRepository.findByVerificationToken(token).orElse(null);
        if (ticket == null || ticket.getBooking() == null) {
            return invalid();
        }

        Booking booking = ticket.getBooking();
        LocalDateTime now = LocalDateTime.now(clock);

        if (ticket.getStatus() == TicketStatus.USED) {
            return response(ticket, VerificationResult.ALREADY_USED, "Ticket Already Used",
                    true, ticket.getVerifiedAt(),
                    ticket.getVerifiedBy() != null ? ticket.getVerifiedBy().getName() : null);
        }
        if (ticket.getStatus() == TicketStatus.CANCELLED
                || (booking != null && "CANCELLED".equalsIgnoreCase(booking.getStatus()))) {
            return response(ticket, VerificationResult.CANCELLED, "Booking Cancelled",
                    false, null, null);
        }
        if (ticket.getStatus() == TicketStatus.EXPIRED) {
            return response(ticket, VerificationResult.EXPIRED, "Ticket Expired", false, null, null);
        }
        if (!"CONFIRMED".equalsIgnoreCase(booking.getStatus())
                || !"PAID".equalsIgnoreCase(booking.getPaymentStatus())) {
            return response(ticket, VerificationResult.NOT_CONFIRMED, "Booking Not Confirmed",
                    false, null, null);
        }

        LocalDateTime showStart = ticketService.showStartTime(booking);
        if (showStart == null) {
            return invalid();
        }
        if (now.isBefore(showStart.minusMinutes(admissionOpensMinutesBefore))) {
            return response(ticket, VerificationResult.NOT_YET_VALID, "Ticket Is Not Valid Yet",
                    false, null, null);
        }
        if (now.isAfter(showStart.plusMinutes(admissionClosesMinutesAfter))) {
            // State correction only — never an admission.
            ticket.setStatus(TicketStatus.EXPIRED);
            ticketRepository.saveAndFlush(ticket);
            return response(ticket, VerificationResult.EXPIRED, "Ticket Expired", false, null, null);
        }

        return response(ticket, VerificationResult.VALID, "Ticket Verified Successfully",
                true, null, null);
    }

    /** Atomically admits exactly one selected seat. */
    @Transactional(
            isolation = Isolation.REPEATABLE_READ,
            timeout = 10,
            rollbackFor = Exception.class)
    public TicketVerificationResponse admitSeat(
            String rawToken, String seatNumber, String requestId, User staff) {

        if (staff == null) {
            throw new TicketAccessDeniedException();
        }
        String token = rawToken == null ? "" : rawToken.trim();
        if (!tokenService.isWellFormedToken(token)) {
            return invalid();
        }
        String selectedSeat = seatNumber == null ? "" : seatNumber.trim();
        if (selectedSeat.isEmpty()) {
            return invalid();
        }

        Ticket found = ticketRepository.findByVerificationToken(token).orElse(null);
        if (found == null || found.getBooking() == null) {
            return invalid();
        }
        Long bookingId = found.getBooking().getId();

        // 1. Booking lock (same first lock as cancellation).
        Booking booking = bookingRepository.findByIdForUpdate(bookingId).orElse(null);
        if (booking == null) {
            return invalid();
        }

        // 2. Ticket row lock and re-check of the scanned credential inside the transaction.
        Ticket ticket = ticketRepository.findByIdForUpdate(found.getId()).orElse(null);
        if (ticket == null || !token.equals(ticket.getVerificationToken())) {
            return invalid();
        }

        // 3. Units locked in id order; stable seat identity.
        List<BookingCancellationUnit> units =
                unitRepository.findAllByBookingIdForUpdate(bookingId);
        BookingCancellationUnit unit = units.stream()
                .filter(candidate -> selectedSeat.equalsIgnoreCase(candidate.getSeatNumber()))
                .findFirst().orElse(null);

        List<SeatAdmissionView> seats = seatViews(booking, ticket);
        boolean seatKnown = unit != null
                || booking.getSeatNumbers() != null
                && booking.getSeatNumbers().stream().anyMatch(selectedSeat::equalsIgnoreCase);
        if (!seatKnown) {
            return response(ticket, VerificationResult.INVALID,
                    "Seat does not belong to this ticket", false, null, null, seats, selectedSeat);
        }
        if (unit != null && !"ACTIVE".equalsIgnoreCase(unit.getStatus())) {
            VerificationResult result = "CANCELLED".equalsIgnoreCase(unit.getStatus())
                    ? VerificationResult.CANCELLED : VerificationResult.ALREADY_USED;
            String message = result == VerificationResult.CANCELLED
                    ? "Seat has been cancelled" : "Seat is no longer active";
            return response(ticket, result, message, false, null, null, seats, selectedSeat);
        }

        // 4. Booking/payment/show validation must hold at admission time.
        // A cancelled booking always wins over a previously admitted seat.
        LocalDateTime now = LocalDateTime.now(clock);
        if (ticket.getStatus() == TicketStatus.CANCELLED
                || ticket.getStatus() == TicketStatus.EXPIRED
                || "CANCELLED".equalsIgnoreCase(booking.getStatus())
                || !"CONFIRMED".equalsIgnoreCase(booking.getStatus())
                || !"PAID".equalsIgnoreCase(booking.getPaymentStatus())) {
            VerificationResult result = "CANCELLED".equalsIgnoreCase(booking.getStatus())
                    || ticket.getStatus() == TicketStatus.CANCELLED
                    ? VerificationResult.CANCELLED : VerificationResult.NOT_CONFIRMED;
            return response(ticket, result, "Ticket is not valid for admission", false,
                    null, null, seats, selectedSeat);
        }

        // 5. Idempotent retry protection before and after insert.
        String admissionKey = "ADM-" + bookingId + "-SEAT-" + selectedSeat;
        Optional<TicketAdmission> existing = admissionRepository.findByAdmissionKey(admissionKey);
        if (existing.isPresent()) {
            return admittedAgain(ticket, seats, selectedSeat, existing.get());
        }
        if (requestId != null && !requestId.isBlank()) {
            Optional<TicketAdmission> byRequest = admissionRepository.findByRequestId(requestId.trim());
            if (byRequest.isPresent()) {
                return admittedAgain(ticket, seats, byRequest.get().getSeatNumber(), byRequest.get());
            }
        }

        LocalDateTime showStart = ticketService.showStartTime(booking);
        if (showStart == null
                || now.isBefore(showStart.minusMinutes(admissionOpensMinutesBefore))) {
            return response(ticket, VerificationResult.NOT_YET_VALID,
                    "Ticket is not valid at this time", false, null, null, seats, selectedSeat);
        }
        if (now.isAfter(showStart.plusMinutes(admissionClosesMinutesAfter))) {
            return response(ticket, VerificationResult.EXPIRED,
                    "Ticket is expired", false, null, null, seats, selectedSeat);
        }

        TicketAdmission admission = new TicketAdmission();
        admission.setBookingId(bookingId);
        admission.setTicketId(ticket.getId());
        admission.setCancellationUnitId(unit == null ? null : unit.getId());
        admission.setSeatNumber(selectedSeat);
        admission.setShowId(booking.getShow() == null ? null : booking.getShow().getId());
        admission.setShowSnapshotId(booking.getShowSnapshot() == null
                ? null : booking.getShowSnapshot().getId());
        admission.setAdmissionKey(admissionKey);
        admission.setRequestId(requestId == null || requestId.isBlank() ? null : requestId.trim());
        admission.setAdmittedAt(now);
        admission.setAdmittedByUserId(staff.getId());

        try {
            admissionRepository.saveAndFlush(admission);
        } catch (DataIntegrityViolationException duplicate) {
            // A concurrent delivery won the unique-key race; treat as a replay.
            TicketAdmission winner = admissionRepository.findByAdmissionKey(admissionKey)
                    .orElseGet(() -> requestId == null ? null
                            : admissionRepository.findByRequestId(requestId.trim()).orElse(null));
            return admittedAgain(ticket, seats, selectedSeat, winner);
        }

        // Aggregate state changes only when every remaining active seat is admitted.
        List<SeatAdmissionView> refreshed = seatViews(booking, ticket);
        // Admissible seats are ACTIVE or already ADMITTED; only CANCELLED seats
        // are excluded from the aggregate condition.
        List<SeatAdmissionView> admissible = refreshed.stream()
                .filter(view -> !"CANCELLED".equalsIgnoreCase(view.status()))
                .toList();
        boolean allAdmitted = !admissible.isEmpty() && admissible.stream()
                .allMatch(view -> admissionRepository.existsByBookingIdAndSeatNumber(
                        bookingId, view.seatNumber()));
        if (allAdmitted) {
            ticket.setStatus(TicketStatus.USED);
            ticket.setVerifiedAt(now);
            ticket.setVerifiedBy(staff);
            ticketRepository.saveAndFlush(ticket);
        }

        return response(ticket, VerificationResult.ADMITTED, "Seat admitted successfully",
                false, now, staff.getName(), refreshed, selectedSeat);
    }

    /** Auditable seat history for authorized staff; no customer/payment data. */
    @Transactional(readOnly = true)
    public List<SeatAdmissionView> admissionHistory(String rawToken, User staff) {
        if (staff == null) {
            throw new TicketAccessDeniedException();
        }
        String token = rawToken == null ? "" : rawToken.trim();
        if (!tokenService.isWellFormedToken(token)) {
            return List.of();
        }
        Ticket ticket = ticketRepository.findByVerificationToken(token).orElse(null);
        if (ticket == null || ticket.getBooking() == null) {
            return List.of();
        }
        return seatViews(ticket.getBooking(), ticket);
    }

    public static String admissionKey(Long bookingId, String seatNumber) {
        return "ADM-" + bookingId + "-SEAT-" + seatNumber;
    }

    private TicketVerificationResponse admittedAgain(
            Ticket ticket, List<SeatAdmissionView> seats, String selectedSeat,
            TicketAdmission admission) {
        return response(ticket,
                VerificationResult.ALREADY_USED,
                admission == null ? "Seat already admitted" : "Seat already admitted at "
                        + admission.getAdmittedAt(),
                false,
                admission == null ? null : admission.getAdmittedAt(),
                null,
                seats,
                selectedSeat);
    }

    private List<SeatAdmissionView> seatViews(Booking booking, Ticket ticket) {
        List<BookingCancellationUnit> units =
                unitRepository.findAllByBookingId(booking.getId());
        List<TicketAdmission> admissions =
                admissionRepository.findAllByBookingIdOrderByIdAsc(booking.getId());

        if (!units.isEmpty()) {
            List<SeatAdmissionView> views = new ArrayList<>();
            for (BookingCancellationUnit unit : units) {
                views.add(view(unit.getSeatNumber(), unit.getStatus(), admissions));
            }
            return views;
        }

        // Historical tickets: no seat-level cancellation data existed.
        Set<String> legacySeats = new LinkedHashSet<>();
        if (booking.getSeatNumbers() != null) {
            legacySeats.addAll(booking.getSeatNumbers());
        }
        List<SeatAdmissionView> views = new ArrayList<>();
        for (String seat : legacySeats) {
            views.add(view(seat, "ACTIVE", admissions));
        }
        return views;
    }

    private SeatAdmissionView view(String seat, String unitStatus, List<TicketAdmission> admissions) {
        TicketAdmission admitted = admissions.stream()
                .filter(row -> seat.equalsIgnoreCase(row.getSeatNumber()))
                .findFirst().orElse(null);
        String status = admitted != null ? "ADMITTED" : unitStatus;
        return new SeatAdmissionView(seat, status, admitted == null ? null : admitted.getAdmittedAt());
    }

    private TicketVerificationResponse invalid() {
        return new TicketVerificationResponse(
                VerificationResult.INVALID.name(), "Invalid Ticket", null, null, null,
                null, null, null, null, null, null, null, null, null, null);
    }

    private TicketVerificationResponse response(
            Ticket ticket,
            VerificationResult result,
            String message,
            boolean includeCustomerName,
            LocalDateTime verifiedAt,
            String verifiedBy) {
        return response(ticket, result, message, includeCustomerName,
                verifiedAt, verifiedBy, List.of(), null);
    }

    private TicketVerificationResponse response(
            Ticket ticket,
            VerificationResult result,
            String message,
            boolean includeCustomerName,
            LocalDateTime verifiedAt,
            String verifiedBy,
            List<SeatAdmissionView> seats,
            String selectedSeat) {

        Booking booking = ticket.getBooking();
        List<String> activeSeats = seats.stream()
                .filter(view -> "ACTIVE".equalsIgnoreCase(view.status()))
                .map(SeatAdmissionView::seatNumber)
                .toList();
        List<String> displaySeats = activeSeats.isEmpty()
                ? (booking != null && booking.getSeatNumbers() != null
                    ? booking.getSeatNumbers().stream().map(SeatLabels::toDisplayLabel).toList()
                    : List.of())
                : activeSeats.stream().map(SeatLabels::toDisplayLabel).toList();

        String movieTitle = null;
        String theatreName = null;
        java.time.LocalDate showDate = null;
        java.time.LocalTime showTime = null;

        if (booking != null && booking.getShow() != null) {
            if (booking.getShow().getMovie() != null) {
                movieTitle = booking.getShow().getMovie().getTitle();
            }
            if (booking.getShow().getTheatre() != null) {
                theatreName = booking.getShow().getTheatre().getName();
            }
            showDate = booking.getShow().getShowDate();
            showTime = booking.getShow().getShowTime();
        } else if (booking != null && booking.getShowSnapshot() != null) {
            movieTitle = booking.getShowSnapshot().getMovieTitle();
            theatreName = booking.getShowSnapshot().getTheatreName();
            showDate = booking.getShowSnapshot().getShowDate();
            showTime = booking.getShowSnapshot().getShowTime();
        }

        return new TicketVerificationResponse(
                result.name(),
                message,
                ticket.getTicketReference(),
                movieTitle,
                theatreName,
                showDate,
                showTime,
                displaySeats,
                booking != null && booking.getNumberOfSeats() != null
                        ? booking.getNumberOfSeats() : displaySeats.size(),
                includeCustomerName ? ticketService.customerName(booking) : null,
                verifiedAt,
                verifiedBy,
                booking != null ? booking.getStatus() : null,
                seats,
                selectedSeat);
    }
}
