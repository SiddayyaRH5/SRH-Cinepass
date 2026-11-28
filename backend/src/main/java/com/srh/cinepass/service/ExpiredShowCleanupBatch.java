package com.srh.cinepass.service;

import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.ShowStatus;
import com.srh.cinepass.repository.BookingRepository;
import com.srh.cinepass.repository.SeatRepository;
import com.srh.cinepass.repository.ShowRepository;
import com.srh.cinepass.repository.TicketAdmissionRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Processes one bounded batch of retention candidates.
 *
 * <p>Each batch runs in its own transaction. A failure can therefore roll back
 * only that batch; previously completed batches and unrelated shows stay
 * intact. No cascade delete is used and no booking, ticket, payment, refund,
 * reward or admission row is ever removed.</p>
 */
@Service
public class ExpiredShowCleanupBatch {

    private static final Logger log =
            LoggerFactory.getLogger(ExpiredShowCleanupBatch.class);

    private final ShowRepository showRepository;
    private final BookingRepository bookingRepository;
    private final SeatRepository seatRepository;
    private final TicketAdmissionRepository admissionRepository;

    public ExpiredShowCleanupBatch(
            ShowRepository showRepository,
            BookingRepository bookingRepository,
            SeatRepository seatRepository,
            TicketAdmissionRepository admissionRepository) {

        this.showRepository = showRepository;
        this.bookingRepository = bookingRepository;
        this.seatRepository = seatRepository;
        this.admissionRepository = admissionRepository;
    }

    public record BatchResult(int deleted, int archived, int skipped) {
        public BatchResult add(BatchResult other) {
            return new BatchResult(
                    deleted + other.deleted,
                    archived + other.archived,
                    skipped + other.skipped);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public BatchResult process(List<Long> showIds,
                               LocalDateTime threshold,
                               LocalDateTime now) {

        int deleted = 0;
        int archived = 0;
        int skipped = 0;

        for (Long showId : showIds) {
            Show show = showRepository.findById(showId).orElse(null);
            if (show == null) {
                skipped++;
                continue;
            }

            // Re-check inside the write transaction: the show may have been
            // edited or archived since the candidate page was read.
            if (show.getShowDateTime() == null
                    || !show.getShowDateTime().isBefore(threshold)
                    || show.getStatus() == ShowStatus.ARCHIVED) {
                skipped++;
                continue;
            }

            boolean hasHistory =
                    bookingRepository.existsByShowId(showId)
                    || admissionRepository.existsByShowId(showId)
                    || seatRepository.countActiveReservationsByShowId(
                            showId, now) > 0;

            if (hasHistory) {
                // Historical record must survive: archive instead of delete.
                show.setStatus(ShowStatus.ARCHIVED);
                showRepository.save(show);
                archived++;
                continue;
            }

            // Truly orphaned show: generated seats and the show row can be
            // removed. No financial or customer record references them.
            seatRepository.deleteByShowId(showId);
            showRepository.delete(show);
            deleted++;
        }

        if (deleted > 0 || archived > 0) {
            log.info("Show retention batch: deleted={}, archived={}, skipped={}",
                    deleted, archived, skipped);
        }

        return new BatchResult(deleted, archived, skipped);
    }
}
