package com.srh.cinepass.service;

import com.srh.cinepass.dto.CancelBookingRequest;
import com.srh.cinepass.dto.CancellationPreviewView;
import com.srh.cinepass.dto.CancellationTicketView;
import com.srh.cinepass.dto.RefundView;
import com.srh.cinepass.dto.TicketRefundView;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.BookingCancellation;
import com.srh.cinepass.entity.BookingCancellationUnit;
import com.srh.cinepass.entity.BookingRefund;
import com.srh.cinepass.entity.CancellationStatus;
import com.srh.cinepass.entity.RefundStatus;
import com.srh.cinepass.entity.Seat;
import com.srh.cinepass.entity.TicketStatus;
import com.srh.cinepass.exception.CancellationException;
import com.srh.cinepass.repository.BookingCancellationRepository;
import com.srh.cinepass.repository.BookingCancellationUnitRepository;
import com.srh.cinepass.repository.BookingRefundRepository;
import com.srh.cinepass.repository.BookingRepository;
import com.srh.cinepass.repository.SeatRepository;
import com.srh.cinepass.repository.TicketAdmissionRepository;
import com.srh.cinepass.repository.TicketRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Customer seat-level ticket cancellation and refund orchestration. */
@Service
public class CancellationService {

    public static final int CUTOFF_HOURS = 2;
    private static final int CANCELLATION_TIMEOUT_SECONDS = 15;

    private final BookingRepository bookingRepository;
    private final TicketRepository ticketRepository;
    private final TicketAdmissionRepository admissionRepository;
    private final BookingCancellationUnitRepository unitRepository;
    private final SeatRepository seatRepository;
    private final BookingCancellationRepository cancellationRepository;
    private final BookingRefundRepository refundRepository;
    private final RefundCalculator calculator;
    private final RewardService rewardService;
    private final Clock clock;

    public CancellationService(
            BookingRepository bookingRepository,
            TicketRepository ticketRepository,
            TicketAdmissionRepository admissionRepository,
            BookingCancellationUnitRepository unitRepository,
            SeatRepository seatRepository,
            BookingCancellationRepository cancellationRepository,
            BookingRefundRepository refundRepository,
            RefundCalculator calculator,
            RewardService rewardService,
            Clock clock) {

        this.bookingRepository = bookingRepository;
        this.ticketRepository = ticketRepository;
        this.admissionRepository = admissionRepository;
        this.unitRepository = unitRepository;
        this.seatRepository = seatRepository;
        this.cancellationRepository = cancellationRepository;
        this.refundRepository = refundRepository;
        this.calculator = calculator;
        this.rewardService = rewardService;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CancellationPreviewView preview(Long bookingId, String userId, List<Long> selectedIds) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new CancellationException("Booking not found"));

        requireOwner(booking, userId);
        requireConfirmedPaid(booking);

        List<BookingCancellationUnit> units = unitRepository.findAllByBookingId(bookingId);
        if (units.isEmpty()) {
            return unsupported(
                    booking,
                    "Original per-ticket payment allocation is unavailable; manual review required");
        }

        LocalDateTime showStart = showStart(booking);
        LocalDateTime cutoff = showStart.minusHours(CUTOFF_HOURS);
        LocalDateTime now = LocalDateTime.now(clock);
        long available = availableAmountPaise(booking, bookingId);

        Set<Long> selected;
        try {
            selected = requestedUnitIds(selectedIds, units);
        } catch (CancellationException invalidSelection) {
            return new CancellationPreviewView(
                    bookingId, "CINEPASS-" + bookingId, false, invalidSelection.getMessage(),
                    "INR", captured(booking), policyText(), List.of(), 0, 0, 0,
                    "Original payment method");
        }

        List<CancellationTicketView> rows = new ArrayList<>();
        long selectedEligible = 0;

        for (BookingCancellationUnit unit : units) {
            String reason = unitEligibilityIssue(unit, now, cutoff, showStart);
            boolean eligible = reason == null;
            long allocation = unit.getAllocatedAmountPaise();
            long refund = 0;
            long deduction = 0;

            if (eligible && selected.contains(unit.getId())) {
                if (allocation <= 0 || allocation > available) {
                    eligible = false;
                    reason = "Allocation is unavailable or exceeds the remaining captured amount";
                } else {
                    refund = unit.getRefundableAmountPaise();
                    deduction = allocation - refund;
                    selectedEligible += allocation;
                    available -= allocation;
                }
            }

            rows.add(new CancellationTicketView(
                    unit.getId(),
                    "SEAT-" + unit.getSeatNumber(),
                    unit.getSeatNumber(),
                    unit.getStatus(),
                    eligible,
                    reason,
                    allocation,
                    refund,
                    deduction));
        }

        rows.sort(Comparator.comparing(CancellationTicketView::ticketId));

        boolean eligible = rows.stream()
                .anyMatch(row -> row.eligible() && selected.contains(row.ticketId()));

        if (!eligible) {
            return new CancellationPreviewView(
                    bookingId,
                    "CINEPASS-" + bookingId,
                    false,
                    "No eligible ticket was selected",
                    "INR",
                    captured(booking),
                    policyText(),
                    rows,
                    0,
                    0,
                    0,
                    "Original payment method");
        }

        long totalRefund = rows.stream()
                .filter(row -> row.eligible() && selected.contains(row.ticketId()))
                .mapToLong(CancellationTicketView::refundAmountPaise)
                .sum();
        long totalDeduction = rows.stream()
                .filter(row -> row.eligible() && selected.contains(row.ticketId()))
                .mapToLong(CancellationTicketView::deductionAmountPaise)
                .sum();

        return new CancellationPreviewView(
                bookingId,
                "CINEPASS-" + bookingId,
                true,
                null,
                "INR",
                captured(booking),
                policyText(),
                rows,
                selectedEligible,
                totalDeduction,
                totalRefund,
                "Original payment method");
    }

    /**
     * Atomically reserves the selected seats and creates their refund records.
     *
     * <p>Lock order is deliberately fixed: booking row → cancellation-unit rows
     * (id ascending) → seat rows (id ascending). Preview is advisory only; all
     * eligibility decisions are made here from locked database state.</p>
     */
    @Transactional(
            isolation = Isolation.REPEATABLE_READ,
            timeout = CANCELLATION_TIMEOUT_SECONDS,
            rollbackFor = Exception.class)
    public CancellationResult cancel(
            Long bookingId,
            String userId,
            CancelBookingRequest request,
            String idempotencyKey) {

        String key = idempotencyKey == null || idempotencyKey.isBlank()
                ? UUID.randomUUID().toString()
                : idempotencyKey.trim();
        String effectiveKey = "CANCEL:BOOKING:" + bookingId + ":" + key;

        Optional<BookingCancellation> replay = cancellationRepository.findByIdempotencyKey(effectiveKey);
        if (replay.isPresent()) {
            BookingCancellation existing = replay.get();
            return new CancellationResult(
                    existing.getId(),
                    refundRepository.findAllByCancellationIdOrderByIdDesc(existing.getId())
                            .stream().map(BookingRefund::getId)
                            .toList(),
                    true);
        }

        // 1. Booking row lock first.
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new CancellationException("Booking not found"));
        requireOwner(booking, userId);
        requireConfirmedPaid(booking);

        // 2. Locked, deterministic reload of units.
        List<BookingCancellationUnit> units = unitRepository.findAllByBookingIdForUpdate(bookingId);
        if (units.isEmpty()) {
            throw new CancellationException(
                    "Original per-ticket payment allocation is unavailable; manual review required");
        }

        // 3. Strict request validation (duplicates, unknown and foreign IDs are rejected).
        Set<Long> requestedIds = requestedUnitIds(request == null ? null : request.getTicketIds(), units);

        // 4. Revalidate eligibility from locked state.
        LocalDateTime showStart = showStart(booking);
        LocalDateTime cutoff = showStart.minusHours(CUTOFF_HOURS);
        LocalDateTime now = LocalDateTime.now(clock);
        long available = availableAmountPaise(booking, bookingId);

        List<BookingCancellationUnit> targets = new ArrayList<>();
        for (BookingCancellationUnit unit : units) {
            if (!requestedIds.contains(unit.getId())) continue;

            String issue = unitEligibilityIssue(unit, now, cutoff, showStart, bookingId);
            if (issue == null && unit.getAllocatedAmountPaise() > available) {
                issue = "Allocation exceeds the remaining captured amount";
            }
            if (issue != null) {
                throw new CancellationException(
                        "Ticket " + unit.getId() + " is not eligible: " + issue);
            }
            available -= unit.getAllocatedAmountPaise();
            targets.add(unit);
        }

        if (targets.isEmpty()) {
            throw new CancellationException("No eligible ticket was selected");
        }

        // 5. Create the cancellation and one immutable refund reservation per seat.
        BookingCancellation cancellation = new BookingCancellation();
        cancellation.setBookingId(bookingId);
        cancellation.setUserId(userId);
        cancellation.setReason(request == null ? null : request.getReason());
        cancellation.setStatus(CancellationStatus.PROCESSING.name());
        cancellation.setIdempotencyKey(effectiveKey);
        cancellation.setCancelledTicketCount(targets.size());
        cancellation.setEligibleAmountPaise(targets.stream()
                .mapToLong(BookingCancellationUnit::getAllocatedAmountPaise).sum());
        cancellation.setRefundAmountPaise(targets.stream()
                .mapToLong(BookingCancellationUnit::getRefundableAmountPaise).sum());
        cancellation.setDeductionAmountPaise(cancellation.getEligibleAmountPaise()
                - cancellation.getRefundAmountPaise());
        BookingCancellation savedCancellation = cancellationRepository.saveAndFlush(cancellation);

        List<Long> refundIds = new ArrayList<>();
        for (BookingCancellationUnit unit : targets) {
            String allocationKey = allocationKey(bookingId, unit.getId());

            // Unique allocation key is the final DB-level guard against double refunds.
            if (refundRepository.findByAllocationKey(allocationKey).isPresent()) {
                throw new CancellationException(
                        "A refund is already reserved for ticket " + unit.getId());
            }

            BookingRefund refund = new BookingRefund();
            refund.setBookingId(bookingId);
            refund.setCancellationId(savedCancellation.getId());
            refund.setCancellationUnitId(unit.getId());
            refund.setAmountPaise(unit.getAllocatedAmountPaise());
            refund.setRefundAmountPaise(unit.getRefundableAmountPaise());
            refund.setDeductionAmountPaise(
                    unit.getAllocatedAmountPaise() - unit.getRefundableAmountPaise());
            refund.setRazorpayPaymentId(booking.getRazorpayPaymentId());
            refund.setStatus(RefundStatus.REQUESTED.name());
            refund.setIdempotencyKey(
                    "REFUND:CANCEL:" + savedCancellation.getId() + ":UNIT:" + unit.getId());
            refund.setAllocationKey(allocationKey);
            BookingRefund savedRefund = refundRepository.saveAndFlush(refund);
            refundIds.add(savedRefund.getId());

            unit.setStatus("CANCELLED");
            unit.setCancellationId(savedCancellation.getId());
        }
        unitRepository.saveAllAndFlush(targets);

        // Seats are locked in id order for a consistent lock acquisition order.
        releaseSeats(targets, booking);

        long remainingActive = units.stream()
                .filter(unit -> "ACTIVE".equalsIgnoreCase(unit.getStatus()))
                .filter(unit -> !admissionRepository.existsByBookingIdAndSeatNumber(
                        bookingId, unit.getSeatNumber()))
                .count();
        int cancelledUnits = (int) units.stream()
                .filter(unit -> "CANCELLED".equalsIgnoreCase(unit.getStatus()))
                .count();
        String suffix = "CANCEL:" + savedCancellation.getId();

        // Cumulative cancelled count gives order-independent point targets.
        rewardService.reverseEarnedPointsForTickets(bookingId, cancelledUnits, units.size(), suffix);
        rewardService.restoreRedeemedPointsForTickets(bookingId, cancelledUnits, units.size(), suffix);
        if (remainingActive == 0) {
            rewardService.restoreCouponForFullCancellation(bookingId, suffix);
        }

        if (remainingActive == 0) {
            ticketRepository.findAllByBookingId(bookingId).forEach(ticket -> {
                ticket.setStatus(TicketStatus.CANCELLED);
                ticket.setCancelledAt(now);
            });
            ticketRepository.saveAll(ticketRepository.findAllByBookingId(bookingId));

            booking.setStatus("CANCELLED");
            booking.setCancellationStatus(CancellationStatus.FULL.name());
        } else {
            booking.setCancellationStatus(CancellationStatus.PARTIAL.name());
        }
        bookingRepository.saveAndFlush(booking);

        savedCancellation.setStatus(CancellationStatus.PENDING.name());
        cancellationRepository.saveAndFlush(savedCancellation);

        return new CancellationResult(savedCancellation.getId(), refundIds, false);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public RefundView refundView(Long bookingId, String userId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new CancellationException("Booking not found"));
        requireOwner(booking, userId);

        List<BookingRefund> refunds = refundRepository.findAllByBookingIdOrderByIdDesc(bookingId);
        BookingCancellation cancellation = refunds.isEmpty() ? null
                : cancellationRepository.findById(refunds.get(0).getCancellationId()).orElse(null);

        List<TicketRefundView> ticketViews = refunds.stream()
                .map(refund -> new TicketRefundView(
                        refund.getCancellationUnitId(),
                        "SEAT-" + unitSeat(refund.getCancellationUnitId()),
                        unitStatus(refund.getCancellationUnitId()),
                        refund.getRefundAmountPaise()))
                .toList();

        return new RefundView(
                cancellation == null ? null : cancellation.getId(),
                bookingId,
                cancellation == null ? "NONE" : cancellation.getStatus(),
                "INR",
                refunds.stream().mapToLong(BookingRefund::getAmountPaise).sum(),
                refunds.stream().mapToLong(BookingRefund::getDeductionAmountPaise).sum(),
                refunds.stream().mapToLong(BookingRefund::getRefundAmountPaise).sum(),
                refunds.isEmpty() ? null : refunds.get(0).getRazorpayRefundId(),
                refunds.isEmpty() ? "NONE" : refunds.get(0).getStatus(),
                refunds.isEmpty() ? null : refunds.get(0).getFailureReason(),
                refunds.isEmpty() ? null : refunds.get(0).getRequestedAt(),
                refunds.isEmpty() ? null : refunds.get(0).getProcessedAt(),
                ticketViews);
    }

    /** Stable provider receipt / idempotency identity for one seat allocation. */
    public static String allocationKey(Long bookingId, Long unitId) {
        return "CPREF-" + bookingId + "-UNIT-" + unitId;
    }

    private String unitSeat(Long unitId) {
        if (unitId == null) return "UNKNOWN";
        return unitRepository.findById(unitId)
                .map(BookingCancellationUnit::getSeatNumber).orElse("UNKNOWN");
    }

    private String unitStatus(Long unitId) {
        if (unitId == null) return "UNKNOWN";
        return unitRepository.findById(unitId)
                .map(BookingCancellationUnit::getStatus).orElse("UNKNOWN");
    }

    private void releaseSeats(List<BookingCancellationUnit> units, Booking booking) {
        if (booking == null || booking.getShow() == null) return;

        List<String> seatNumbers = new ArrayList<>();
        for (BookingCancellationUnit unit : units) {
            if (unit.getSeatNumber() != null && !unit.getSeatNumber().isBlank()) {
                seatNumbers.add(unit.getSeatNumber());
            }
        }
        if (seatNumbers.isEmpty()) return;

        List<Long> seatIds = seatRepository.findSeatIdsByShowIdAndSeatNumbersOrderByIdAsc(
                booking.getShow().getId(), seatNumbers);
        if (seatIds.isEmpty()) return;

        List<Seat> lockedSeats = seatRepository.findAllByIdInOrderByIdAscForUpdate(seatIds);
        for (Seat seat : lockedSeats) {
            // Never steal or release a seat currently reserved by another booking.
            if (seat.getReservedByBookingId() != null
                    && !booking.getId().equals(seat.getReservedByBookingId())) {
                continue;
            }
            seat.setBooked(false);
            seat.setReservedByBookingId(null);
            seat.setReservedUntil(null);
            seatRepository.save(seat);
        }
    }

    private long availableAmountPaise(Booking booking, Long bookingId) {
        long captured = captured(booking);
        return captured - refundRepository.findAllByBookingIdOrderByIdDesc(bookingId)
                .stream()
                .filter(refund -> !RefundStatus.FAILED.name().equals(refund.getStatus()))
                .mapToLong(BookingRefund::getAmountPaise)
                .sum();
    }

    private long captured(Booking booking) {
        return booking.getCapturedAmountPaise() == null ? 0 : booking.getCapturedAmountPaise();
    }

    private String unitEligibilityIssue(
            BookingCancellationUnit unit,
            LocalDateTime now,
            LocalDateTime cutoff,
            LocalDateTime showStart) {
        return unitEligibilityIssue(unit, now, cutoff, showStart, unit.getBookingId());
    }

    private String unitEligibilityIssue(
            BookingCancellationUnit unit,
            LocalDateTime now,
            LocalDateTime cutoff,
            LocalDateTime showStart,
            Long bookingId) {

        if (!"ACTIVE".equalsIgnoreCase(unit.getStatus())) {
            return "Ticket has already been cancelled";
        }
        if (now.isAfter(cutoff) || !now.isBefore(showStart)) {
            return "Cancellation cutoff has passed";
        }
        if (unit.getAllocatedAmountPaise() <= 0 || unit.getRefundableAmountPaise() <= 0) {
            return "Original payment allocation is unavailable; manual review required";
        }
        if (refundRepository.findByAllocationKey(allocationKey(bookingId, unit.getId())).isPresent()) {
            return "A refund is already reserved for this ticket";
        }
        if (admissionRepository.existsByBookingIdAndSeatNumber(bookingId, unit.getSeatNumber())) {
            return "Seat has already been admitted";
        }
        return null;
    }

    /**
     * null/empty means "all seats" (kept for the existing preview contract).
     * Explicit selections must be unique, known and belong to this booking.
     */
    private Set<Long> requestedUnitIds(List<Long> selectedIds, List<BookingCancellationUnit> units) {
        if (selectedIds == null || selectedIds.isEmpty()) {
            Set<Long> all = new HashSet<>();
            units.forEach(unit -> all.add(unit.getId()));
            return all;
        }

        Set<Long> known = new HashSet<>();
        units.forEach(unit -> known.add(unit.getId()));
        Set<Long> requested = new HashSet<>();

        for (Long id : selectedIds) {
            if (id == null) {
                throw new CancellationException("Ticket identifiers must not contain null");
            }
            if (!requested.add(id)) {
                throw new CancellationException("Duplicate ticket identifier: " + id);
            }
            if (!known.contains(id)) {
                throw new CancellationException(
                        "Ticket " + id + " is unknown or does not belong to this booking");
            }
        }
        return requested;
    }

    private CancellationPreviewView unsupported(Booking booking, String reason) {
        return new CancellationPreviewView(
                booking.getId(),
                "CINEPASS-" + booking.getId(),
                false,
                reason,
                "INR",
                captured(booking),
                policyText(),
                List.of(),
                0,
                0,
                0,
                "Original payment method");
    }

    private void requireOwner(Booking booking, String userId) {
        if (!String.valueOf(userId).equals(booking.getUserId())) {
            throw new CancellationException("You cannot cancel another customer's booking");
        }
    }

    private void requireConfirmedPaid(Booking booking) {
        if (!"CONFIRMED".equalsIgnoreCase(booking.getStatus())
                || !"PAID".equalsIgnoreCase(booking.getPaymentStatus())
                || booking.getRazorpayPaymentId() == null) {
            throw new CancellationException("Only confirmed and paid bookings can be cancelled");
        }
    }

    private LocalDateTime showStart(Booking booking) {
        if (booking.getShow() == null
                || booking.getShow().getShowDate() == null
                || booking.getShow().getShowTime() == null) {
            throw new CancellationException("Show time is unavailable; manual review required");
        }
        return LocalDateTime.of(booking.getShow().getShowDate(), booking.getShow().getShowTime());
    }

    private String policyText() {
        return "Cancellation is available until 2 hours before showtime. "
                + "A 10% deduction is applied to the eligible ticket amount and 90% is refunded "
                + "to the original payment method.";
    }

    public record CancellationResult(
            Long cancellationId,
            List<Long> refundIds,
            boolean replay) { }
}
