package com.srh.cinepass.service;

import com.srh.cinepass.cache.CacheInvalidationService;
import com.srh.cinepass.dto.MovieReviewDtos.*;
import com.srh.cinepass.entity.*;
import com.srh.cinepass.repository.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class MovieReviewService {

    private static final String PENDING = "PENDING";
    private static final String PUBLISHED = "PUBLISHED";

    private final MovieReviewRepository reviewRepository;
    private final MovieReviewVoteRepository voteRepository;
    private final MovieReviewReportRepository reportRepository;
    private final MovieReviewModerationHistoryRepository historyRepository;
    private final MovieRepository movieRepository;
    private final BookingRepository bookingRepository;
    private final TicketAdmissionRepository admissionRepository;
    private final BookingCancellationUnitRepository cancellationUnitRepository;
    private final UserRepository userRepository;
    private final ShowEndTimeCalculator endTimeCalculator;
    private final ActionRateLimiter rateLimiter;
    private final Clock clock;
    private final CacheInvalidationService cacheInvalidationService;

    public MovieReviewService(
            MovieReviewRepository reviewRepository,
            MovieReviewVoteRepository voteRepository,
            MovieReviewReportRepository reportRepository,
            MovieReviewModerationHistoryRepository historyRepository,
            MovieRepository movieRepository,
            BookingRepository bookingRepository,
            TicketAdmissionRepository admissionRepository,
            BookingCancellationUnitRepository cancellationUnitRepository,
            UserRepository userRepository,
            ShowEndTimeCalculator endTimeCalculator,
            ActionRateLimiter rateLimiter,
            Clock clock) {
        this(reviewRepository, voteRepository, reportRepository, historyRepository,
                movieRepository, bookingRepository, admissionRepository, cancellationUnitRepository,
                userRepository, endTimeCalculator, rateLimiter, clock, null);
    }

    @Autowired
    public MovieReviewService(
            MovieReviewRepository reviewRepository,
            MovieReviewVoteRepository voteRepository,
            MovieReviewReportRepository reportRepository,
            MovieReviewModerationHistoryRepository historyRepository,
            MovieRepository movieRepository,
            BookingRepository bookingRepository,
            TicketAdmissionRepository admissionRepository,
            BookingCancellationUnitRepository cancellationUnitRepository,
            UserRepository userRepository,
            ShowEndTimeCalculator endTimeCalculator,
            ActionRateLimiter rateLimiter,
            Clock clock,
            ObjectProvider<CacheInvalidationService> cacheInvalidationServiceProvider) {
        this.reviewRepository = reviewRepository;
        this.voteRepository = voteRepository;
        this.reportRepository = reportRepository;
        this.historyRepository = historyRepository;
        this.movieRepository = movieRepository;
        this.bookingRepository = bookingRepository;
        this.admissionRepository = admissionRepository;
        this.cancellationUnitRepository = cancellationUnitRepository;
        this.userRepository = userRepository;
        this.endTimeCalculator = endTimeCalculator;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
        this.cacheInvalidationService = cacheInvalidationServiceProvider == null
                ? null : cacheInvalidationServiceProvider.getIfAvailable();
    }

    @Transactional(readOnly = true)
    @Cacheable(value = "reviews", key = "'summary:' + #movieId", unless = "#result == null")
    public ReviewSummary summary(Long movieId) {
        requireMovie(movieId);
        MovieReviewSummaryProjection overall = reviewRepository.summarizePublished(movieId);
        MovieReviewSummaryProjection verified = reviewRepository.summarizePublishedVerified(movieId);
        MovieReviewSummaryProjection general = reviewRepository.summarizePublishedGeneral(movieId);
        long totalCount = overall.getReviewCount() == null ? 0 : overall.getReviewCount();
        long verifiedCount = verified.getReviewCount() == null ? 0 : verified.getReviewCount();
        long generalCount = general.getReviewCount() == null ? 0 : general.getReviewCount();
        return new ReviewSummary(
                totalCount,
                overall.getAverageRating() == null ? 0 : overall.getAverageRating(),
                overall.getStoryRating(),
                overall.getActingRating(),
                overall.getDirectionRating(),
                overall.getVisualsRating(),
                overall.getMusicRating(),
                verifiedCount,
                generalCount,
                verified.getAverageRating() == null ? 0 : verified.getAverageRating(),
                general.getAverageRating() == null ? 0 : general.getAverageRating());
    }

    @Transactional(readOnly = true)
    public ReviewPage publicReviews(Long movieId, int page, int size, User viewer) {
        requireMovie(movieId);
        Page<MovieReview> result = reviewRepository.findAllByMovieIdAndStatus(
                movieId, PUBLISHED, pageRequest(page, size));
        return toPage(result, viewer == null ? null : viewer.getId(), false);
    }

    @Transactional(readOnly = true)
    public ReviewPage myReviews(User user, int page, int size) {
        requireUser(user);
        Page<MovieReview> reviews = reviewRepository.findAllByUserId(
                user.getId(),
                PageRequest.of(Math.max(0, page), boundedSize(size),
                        Sort.by(Sort.Direction.DESC, "updatedAt")));
        return toPage(reviews, user.getId(), false);
    }

    @Transactional(readOnly = true)
    public ReviewView myReview(Long movieId, User user) {
        requireUser(user);
        requireMovie(movieId);
        return reviewRepository.findByUserIdAndMovieId(user.getId(), movieId)
                .map(review -> toViews(List.of(review), user.getId(), false).get(0))
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public List<ReviewEligibility> eligibility(Long movieId, User user) {
        requireUser(user);
        requireMovie(movieId);

        // A paid, confirmed ticket is sufficient. QR scanning or admission
        // verification is not required; voting opens after the scheduled show
        // end time has passed.
        LocalDateTime now = LocalDateTime.now(clock);
        return bookingRepository.findPaidConfirmedBookingsForReview(
                        String.valueOf(user.getId()), movieId).stream()
                .filter(this::bookingMayBeReviewed)
                .map(booking -> eligibilityView(booking, now))
                .filter(Objects::nonNull)
                .toList();
    }

    @Transactional
    public ReviewView create(Long movieId, ReviewRequest request, User user) {
        requireUser(user);
        requireMovie(movieId);
        rateLimiter.checkReview(user.getId());
        validateRequest(request);

        if (reviewRepository.existsByMovieIdAndUserId(movieId, user.getId())) {
            throw conflict("You have already reviewed this movie.");
        }

        Booking booking = requestedEligibleBooking(movieId, request.bookingId(), user);
        MovieReview review = new MovieReview();
        review.setMovieId(movieId);
        review.setUser(user);
        review.setBooking(booking);
        // Verified attendance is determined server-side from eligible booking;
        // client-provided values are ignored.
        review.setVerifiedAttendance(booking != null);
        applyRequest(review, request);
        review.setStatus(PENDING);
        try {
            reviewRepository.saveAndFlush(review);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            if (isConstraintViolation(ex, "uk_movie_review_user_movie")) {
                throw conflict("You have already reviewed this movie.");
            }
            throw ex;
        }
        return toViews(List.of(review), user.getId(), false).get(0);
    }

    @Transactional
    public ReviewView update(Long reviewId, ReviewRequest request, User user) {
        requireUser(user);
        rateLimiter.checkReview(user.getId());
        validateRequest(request);
        MovieReview review = reviewRepository.findByIdForUpdate(reviewId)
                .orElseThrow(() -> notFound("Review not found."));
        requireOwner(review, user);
        Booking requestedBooking = requestedEligibleBooking(
                review.getMovieId(), request.bookingId(), user);
        review.setBooking(requestedBooking);
        review.setVerifiedAttendance(requestedBooking != null);
        applyRequest(review, request);

        String oldStatus = review.getStatus();
        review.setStatus(PENDING);
        MovieReview saved = reviewRepository.save(review);
        if (!oldStatus.equals(saved.getStatus())) {
            recordModeration(saved, user, oldStatus, saved.getStatus(), "Author edited review");
        }
        return toViews(List.of(saved), user.getId(), false).get(0);
    }

    @Transactional
    public void remove(Long reviewId, User user) {
        requireUser(user);
        rateLimiter.checkReview(user.getId());
        MovieReview review = reviewRepository.findByIdForUpdate(reviewId)
                .orElseThrow(() -> notFound("Review not found."));
        requireOwner(review, user);
        if ("REMOVED".equals(review.getStatus())) return;
        String previousStatus = review.getStatus();
        review.setReviewText(null);
        review.setStatus("REMOVED");
        reviewRepository.save(review);
        recordModeration(review, user, previousStatus, "REMOVED", "Author removed review");
        if (PUBLISHED.equals(previousStatus)) {
            evictSummaryCache(review.getMovieId());
        }
    }

    @Transactional
    public boolean toggleHelpful(Long reviewId, User user) {
        requireUser(user);
        rateLimiter.checkReview(user.getId());
        MovieReview review = lockPublicReview(reviewId);
        if (review.getUser().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot vote on your own review.");
        }
        Optional<MovieReviewVote> existing = voteRepository.findByReviewIdAndUserId(reviewId, user.getId());
        if (existing.isPresent()) {
            voteRepository.delete(existing.get());
            return false;
        }
        MovieReviewVote vote = new MovieReviewVote();
        vote.setReview(review);
        vote.setUser(user);
        voteRepository.save(vote);
        return true;
    }

    @Transactional
    public void report(Long reviewId, ReportRequest request, User user) {
        requireUser(user);
        rateLimiter.checkReview(user.getId());
        MovieReview review = lockPublicReview(reviewId);
        if (review.getUser().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot report your own review.");
        }
        if (reportRepository.findByReviewIdAndUserId(reviewId, user.getId()).isPresent()) {
            throw conflict("You have already reported this review.");
        }
        MovieReviewReport report = new MovieReviewReport();
        report.setReview(review);
        report.setUser(user);
        report.setReason(request.reason());
        report.setDetails(trimToNull(request.details()));
        reportRepository.save(report);
    }

    @Transactional(readOnly = true)
    public ReviewPage moderationQueue(String status, int page, int size) {
        String normalized = normalizedQueueStatus(status);
        Page<MovieReview> result = reviewRepository.findAllByStatus(
                normalized,
                PageRequest.of(Math.max(0, page), boundedSize(size),
                        Sort.by(Sort.Direction.ASC, "createdAt")));
        return toPage(result, null, true);
    }

    @Transactional
    public ReviewView moderate(Long reviewId, ModerationRequest request, User admin) {
        requireAdmin(admin);
        MovieReview review = reviewRepository.findByIdForUpdate(reviewId)
                .orElseThrow(() -> notFound("Review not found."));
        if ("REMOVED".equals(review.getStatus())) {
            throw conflict("A review removed by its author cannot be restored by moderation.");
        }
        String previousStatus = review.getStatus();
        if (previousStatus.equals(request.status())) {
            return toViews(List.of(review), admin.getId(), true).get(0);
        }
        review.setStatus(request.status());
        MovieReview saved = reviewRepository.save(review);
        recordModeration(saved, admin, previousStatus, request.status(), trimToNull(request.reason()));
        if (PUBLISHED.equals(previousStatus) || PUBLISHED.equals(request.status())) {
            evictSummaryCache(saved.getMovieId());
        }
        return toViews(List.of(saved), admin.getId(), true).get(0);
    }

    private void evictSummaryCache(Long movieId) {
        if (cacheInvalidationService != null && movieId != null) {
            cacheInvalidationService.evictKey("reviews", "summary:" + movieId);
        }
    }

    @Transactional(readOnly = true)
    public ReviewReportPage reports(String status, int page, int size) {
        String normalized = normalizedReportStatus(status);
        Page<MovieReviewReport> result = reportRepository.findAllByStatus(
                normalized,
                PageRequest.of(Math.max(0, page), boundedSize(size),
                        Sort.by(Sort.Direction.ASC, "createdAt")));
        List<ReviewReportView> reports = result.getContent().stream()
                .map(report -> new ReviewReportView(
                        report.getId(),
                        report.getReview().getId(),
                        report.getReview().getMovieId(),
                        report.getReview().getReviewText(),
                        report.getUser().getName(),
                        report.getReason(),
                        report.getDetails(),
                        report.getStatus(),
                        report.getCreatedAt()))
                .toList();
        return new ReviewReportPage(
                reports, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @Transactional
    public void resolveReport(Long reportId, ReportModerationRequest request, User admin) {
        requireAdmin(admin);
        MovieReviewReport report = reportRepository.findById(reportId)
                .orElseThrow(() -> notFound("Review report not found."));
        if (!"OPEN".equals(report.getStatus())) {
            throw conflict("This report has already been resolved.");
        }
        report.setStatus(request.status());
        report.setResolvedAt(LocalDateTime.now(clock));
        report.setResolvedBy(admin);
        reportRepository.save(report);
    }

    private ReviewPage toPage(Page<MovieReview> page, Long viewerId, boolean includeStatus) {
        List<ReviewView> views = toViews(page.getContent(), viewerId, includeStatus);
        return new ReviewPage(
                views,
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages());
    }

    private List<ReviewView> toViews(
            List<MovieReview> reviews, Long viewerId, boolean includeStatus) {
        if (reviews.isEmpty()) return List.of();
        List<Long> reviewIds = reviews.stream().map(MovieReview::getId).toList();
        Map<Long, Long> helpfulCounts = voteRepository.countByReviewIds(reviewIds).stream()
                .collect(Collectors.toMap(
                        row -> ((Number) row[0]).longValue(),
                        row -> ((Number) row[1]).longValue()));
        Set<Long> votedReviewIds = viewerId == null ? Set.of()
                : voteRepository.findAllByUserIdAndReviewIdIn(viewerId, reviewIds).stream()
                        .map(vote -> vote.getReview().getId())
                        .collect(Collectors.toSet());

        return reviews.stream().map(review -> {
            boolean own = viewerId != null && viewerId.equals(review.getUser().getId());
            return new ReviewView(
                    review.getId(),
                    review.getMovieId(),
                    own && review.getBooking() != null ? review.getBooking().getId() : null,
                    review.getUser().getName(),
                    review.getOverallRating(),
                    review.getStoryRating(),
                    review.getActingRating(),
                    review.getDirectionRating(),
                    review.getVisualsRating(),
                    review.getMusicRating(),
                    review.getReviewText(),
                    review.isSpoiler(),
                    review.isVerifiedAttendance(),
                    own || includeStatus ? review.getStatus() : null,
                    helpfulCounts.getOrDefault(review.getId(), 0L),
                    votedReviewIds.contains(review.getId()),
                    own,
                    review.getCreatedAt(),
                    review.getUpdatedAt());
        }).toList();
    }

    private ReviewEligibility eligibilityView(Booking booking, LocalDateTime now) {
        LocalDateTime showStart = null;
        LocalDateTime endTime = null;
        String title = null;
        String theatre = null;
        if (booking.getShow() != null) {
            Show show = booking.getShow();
            showStart = show.getShowDateTime();
            endTime = endTimeCalculator.endTime(show);
            if (show.getMovie() != null) title = show.getMovie().getTitle();
            if (show.getTheatre() != null) theatre = show.getTheatre().getName();
            if (show.getStatus() == ShowStatus.CANCELLED) return null;
        } else if (booking.getShowSnapshot() != null) {
            RetainedShowSnapshot snapshot = booking.getShowSnapshot();
            showStart = snapshot.getShowDateTime();
            endTime = snapshot.getShowEndTime();
            if (endTime == null && showStart != null) {
                int duration = snapshot.getMovieDuration() == null || snapshot.getMovieDuration() <= 0
                        ? endTimeCalculator.getFallbackDurationMinutes()
                        : snapshot.getMovieDuration();
                endTime = showStart.plusMinutes(duration);
            }
            title = snapshot.getMovieTitle();
            theatre = snapshot.getTheatreName();
            if ("CANCELLED".equalsIgnoreCase(snapshot.getShowStatus())) return null;
        }
        if (showStart == null || endTime == null || now.isBefore(endTime)) return null;
        return new ReviewEligibility(booking.getId(), title, theatre, showStart, endTime);
    }

    private boolean hasActiveAdmission(
            Booking booking,
            List<TicketAdmission> admissions,
            List<BookingCancellationUnit> units) {
        if (admissions.isEmpty()) return false;
        if (!"NONE".equalsIgnoreCase(valueOr(booking.getCancellationStatus(), "NONE"))
                && !"PARTIAL".equalsIgnoreCase(booking.getCancellationStatus())) {
            return false;
        }
        Set<String> bookedSeats = booking.getSeatNumbers() == null
                ? Set.of()
                : booking.getSeatNumbers().stream()
                        .map(seat -> seat.toUpperCase(Locale.ROOT))
                        .collect(Collectors.toSet());
        Map<Long, BookingCancellationUnit> unitsById = units.stream()
                .collect(Collectors.toMap(BookingCancellationUnit::getId, unit -> unit));
        Map<String, BookingCancellationUnit> unitsBySeat = units.stream()
                .collect(Collectors.toMap(
                        unit -> unit.getSeatNumber().toUpperCase(Locale.ROOT),
                        unit -> unit,
                        (first, ignored) -> first));
        return admissions.stream().anyMatch(admission -> {
            String seatNumber = admission.getSeatNumber();
            if (seatNumber == null || !bookedSeats.contains(seatNumber.toUpperCase(Locale.ROOT))) {
                return false;
            }
            if (units.isEmpty()) return true;
            BookingCancellationUnit unit = admission.getCancellationUnitId() == null
                    ? unitsBySeat.get(seatNumber.toUpperCase(Locale.ROOT))
                    : unitsById.get(admission.getCancellationUnitId());
            return unit != null
                    && seatNumber.equalsIgnoreCase(unit.getSeatNumber())
                    && "ACTIVE".equalsIgnoreCase(unit.getStatus());
        });
    }

    /** Shared server-side eligibility gate for verified audience verdicts. */
    public Booking requireEligibleBookingForVibe(Long movieId, Long bookingId, User user) {
        requireUser(user);
        requireMovie(movieId);
        if (bookingId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A completed eligible booking is required.");
        }
        return requestedEligibleBooking(movieId, bookingId, user);
    }

    private Booking requestedEligibleBooking(Long movieId, Long bookingId, User user) {
        if (bookingId == null) return null;
        return eligibility(movieId, user).stream()
                .filter(item -> bookingId.equals(item.bookingId()))
                .findFirst()
                .flatMap(item -> bookingRepository.findById(bookingId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN, "This booking does not qualify for a verified-attendance review."));
    }

    private boolean bookingMayBeReviewed(Booking booking) {
        if (!"CONFIRMED".equalsIgnoreCase(booking.getStatus())
                || !"PAID".equalsIgnoreCase(booking.getPaymentStatus())) {
            return false;
        }
        String recovery = booking.getPaymentRecoveryStatus();
        if (recovery != null && !recovery.isBlank() && !"NONE".equalsIgnoreCase(recovery)) {
            return false;
        }
        String cancellation = valueOr(booking.getCancellationStatus(), "NONE");
        return "NONE".equalsIgnoreCase(cancellation) || "PARTIAL".equalsIgnoreCase(cancellation);
    }

    private MovieReview lockPublicReview(Long reviewId) {
        MovieReview review = reviewRepository.findByIdForUpdate(reviewId)
                .orElseThrow(() -> notFound("Review not found."));
        if (!PUBLISHED.equals(review.getStatus())) {
            throw notFound("Review not found.");
        }
        return review;
    }

    private void applyRequest(MovieReview review, ReviewRequest request) {
        review.setOverallRating(request.overallRating());
        review.setStoryRating(request.storyRating());
        review.setActingRating(request.actingRating());
        review.setDirectionRating(request.directionRating());
        review.setVisualsRating(request.visualsRating());
        review.setMusicRating(request.musicRating());
        review.setReviewText(trimToNull(request.reviewText()));
        review.setSpoiler(request.spoiler());
    }

    private void validateRequest(ReviewRequest request) {
        if (request == null || request.overallRating() == null
                || request.overallRating() < 1 || request.overallRating() > 5) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Overall rating must be between 1 and 5.");
        }
        validateOptionalRating(request.storyRating());
        validateOptionalRating(request.actingRating());
        validateOptionalRating(request.directionRating());
        validateOptionalRating(request.visualsRating());
        validateOptionalRating(request.musicRating());
    }

    private void validateOptionalRating(Integer rating) {
        if (rating != null && (rating < 1 || rating > 5)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Category ratings must be between 1 and 5.");
        }
    }

    private void recordModeration(
            MovieReview review, User actor, String previous, String next, String reason) {
        MovieReviewModerationHistory history = new MovieReviewModerationHistory();
        history.setReview(review);
        history.setActor(actor);
        history.setPreviousStatus(previous);
        history.setNewStatus(next);
        history.setReason(reason);
        historyRepository.save(history);
    }

    private void requireOwner(MovieReview review, User user) {
        if (!review.getUser().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You may only manage your own review.");
        }
    }

    private void requireAdmin(User user) {
        requireUser(user);
        if (!"ADMIN".equalsIgnoreCase(user.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access is required.");
        }
    }

    private void requireUser(User user) {
        if (user == null || user.getId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required.");
        }
    }

    private void requireMovie(Long movieId) {
        if (movieId == null || !movieRepository.existsById(movieId)) {
            throw notFound("Movie not found.");
        }
    }

    private PageRequest pageRequest(int page, int size) {
        return PageRequest.of(
                Math.max(0, page),
                boundedSize(size),
                Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    private int boundedSize(int size) {
        return Math.max(1, Math.min(size, 50));
    }

    private String normalizedQueueStatus(String status) {
        String value = status == null || status.isBlank() ? PENDING : status.toUpperCase(Locale.ROOT);
        if (!Set.of("PENDING", "PUBLISHED", "HIDDEN", "REJECTED").contains(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported review status.");
        }
        return value;
    }

    private String normalizedReportStatus(String status) {
        String value = status == null || status.isBlank() ? "OPEN" : status.toUpperCase(Locale.ROOT);
        if (!Set.of("OPEN", "REVIEWED", "DISMISSED").contains(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported report status.");
        }
        return value;
    }

    private String valueOr(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private boolean isConstraintViolation(Throwable error, String constraintName) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                    && constraintName.equalsIgnoreCase(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }
}
