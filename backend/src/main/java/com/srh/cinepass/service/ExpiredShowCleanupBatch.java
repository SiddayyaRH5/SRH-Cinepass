package com.srh.cinepass.service;

import com.srh.cinepass.entity.RetainedShowSnapshot;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.repository.BookingRepository;
import com.srh.cinepass.repository.SeatRepository;
import com.srh.cinepass.repository.ShowRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Processes one bounded batch of permanently expired shows.
 *
 * <p>Each batch runs in its own transaction. Before a show is removed the
 * immutable show/booking/ticket snapshots are written, every booking is
 * detached from the live show, and every admission is re-pointed at the
 * snapshot. A failure rolls the whole batch back; no booking, ticket, payment,
 * refund, reward or admission row is ever deleted.</p>
 *
 * <p>A show with any unresolved dependency (an active seat reservation, a
 * pending booking or an unresolved payment workflow) is skipped, never
 * deleted.</p>
 */
@Service
public class ExpiredShowCleanupBatch {

    private static final Logger log =
            LoggerFactory.getLogger(ExpiredShowCleanupBatch.class);

    private final ShowRepository showRepository;
    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;
    private final ShowRetentionWriter writer;
    private final ShowEndTimeCalculator endTimeCalculator;

    public ExpiredShowCleanupBatch(
            ShowRepository showRepository,
            SeatRepository seatRepository,
            BookingRepository bookingRepository,
            ShowRetentionWriter writer,
            ShowEndTimeCalculator endTimeCalculator) {

        this.showRepository = showRepository;
        this.seatRepository = seatRepository;
        this.bookingRepository = bookingRepository;
        this.writer = writer;
        this.endTimeCalculator = endTimeCalculator;
    }

    public record BatchResult(int deleted, int snapshotted, int skipped) {
        public BatchResult add(BatchResult other) {
            return new BatchResult(
                    deleted + other.deleted,
                    snapshotted + other.snapshotted,
                    skipped + other.skipped);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public BatchResult process(List<Long> showIds,
                               LocalDateTime threshold,
                               LocalDateTime now) {

        int deleted = 0;
        int snapshotted = 0;
        int skipped = 0;

        for (Long showId : showIds) {
            Show show = showRepository.findById(showId).orElse(null);
            if (show == null) {
                skipped++;
                continue;
            }

            LocalDateTime endTime = endTimeCalculator.endTime(show);

            // Re-check inside the write transaction: the show may have been
            // edited since the candidate page was read. Retention is measured
            // from the actual end, never from the start alone.
            if (endTime == null || endTime.isAfter(threshold)) {
                skipped++;
                continue;
            }

            // A live seat reservation is an unresolved dependency. Never
            // remove a show while a customer still holds a seat on it.
            if (seatRepository.countActiveReservationsByShowId(showId, now) > 0) {
                skipped++;
                continue;
            }

            // A pending booking or a payment that still needs a human must be
            // resolved before the show can be permanently removed.
            if (bookingRepository.countUnresolvedForShow(showId) > 0) {
                skipped++;
                continue;
            }

            RetainedShowSnapshot snapshot = writer.ensureSnapshot(showId, now);

            if (snapshot == null) {
                skipped++;
                continue;
            }

            writer.deleteShow(showId, snapshot.getId());
            snapshotted++;
            deleted++;
        }

        if (deleted > 0) {
            log.info("Show retention batch: deleted={}, snapshotted={}, skipped={}",
                    deleted, snapshotted, skipped);
        }

        return new BatchResult(deleted, snapshotted, skipped);
    }
}
