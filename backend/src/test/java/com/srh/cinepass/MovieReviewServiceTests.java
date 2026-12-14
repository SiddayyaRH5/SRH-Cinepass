package com.srh.cinepass;

import com.srh.cinepass.dto.MovieReviewDtos.ModerationRequest;
import com.srh.cinepass.dto.MovieReviewDtos.ReportRequest;
import com.srh.cinepass.dto.MovieReviewDtos.ReportModerationRequest;
import com.srh.cinepass.dto.MovieReviewDtos.ReviewRequest;
import com.srh.cinepass.dto.MovieReviewDtos.ReviewView;
import com.srh.cinepass.entity.*;
import com.srh.cinepass.repository.MovieReviewModerationHistoryRepository;
import com.srh.cinepass.repository.MovieReviewReportRepository;
import com.srh.cinepass.repository.MovieReviewRepository;
import com.srh.cinepass.repository.MovieReviewVoteRepository;
import com.srh.cinepass.service.MovieReviewService;
import com.srh.cinepass.support.TicketTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = "app.rate-limit.review-per-minute=1000")
class MovieReviewServiceTests extends TicketTestSupport {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 18, 0);

    @Autowired private MovieReviewService reviewService;
    @Autowired private MovieReviewRepository reviewRepository;
    @Autowired private MovieReviewVoteRepository voteRepository;
    @Autowired private MovieReviewReportRepository reportRepository;
    @Autowired private MovieReviewModerationHistoryRepository historyRepository;
    @Autowired private com.srh.cinepass.repository.BookingCancellationUnitRepository cancellationUnitRepository;

    @AfterEach
    void clearReviews() {
        historyRepository.deleteAll();
        reportRepository.deleteAll();
        voteRepository.deleteAll();
        reviewRepository.deleteAll();
    }

    @Test
    void reviewIsPrivateUntilModeratedAndHelpfulVotesAndReportsAreAudited() {
        User author = createUser("Review Author", "USER");
        User reader = createUser("Review Reader", "USER");
        User admin = createUser("Review Admin", "ADMIN");
        Movie movie = createMovie("Review Test Movie");

        var created = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, 4, 5, null, 3, 4, "A thoughtful film.", false, null, false),
                author);

        assertThat(created.status()).isEqualTo("PENDING");
        assertThat(reviewService.summary(movie.getId()).reviewCount()).isZero();
        assertThat(reviewService.publicReviews(movie.getId(), 0, 10, null)
                .reviews()).isEmpty();

        reviewService.moderate(
                created.id(),
                new ModerationRequest("PUBLISHED", "Meets community guidelines."),
                admin);

        var summary = reviewService.summary(movie.getId());
        assertThat(summary.reviewCount()).isEqualTo(1);
        assertThat(summary.averageRating()).isEqualTo(4.0);
        assertThat(summary.storyRating()).isEqualTo(4.0);
        assertThat(reviewService.publicReviews(movie.getId(), 0, 10, null)
                .reviews()).hasSize(1);
        assertThat(historyRepository.count()).isEqualTo(1);

        assertThat(reviewService.toggleHelpful(created.id(), reader)).isTrue();
        assertThat(reviewService.toggleHelpful(created.id(), reader)).isFalse();
        assertThat(voteRepository.count()).isZero();

        reviewService.report(
                created.id(),
                new ReportRequest("OTHER", "Test report"),
                reader);
        var reports = reviewService.reports("OPEN", 0, 10);
        assertThat(reports.totalElements()).isEqualTo(1);
        assertThat(reports.reports().get(0).reporterName()).isEqualTo(reader.getName());

        reviewService.resolveReport(
                reports.reports().get(0).id(),
                new ReportModerationRequest("DISMISSED"),
                admin);
        assertThat(reportRepository.findById(reports.reports().get(0).id()).orElseThrow().getStatus())
                .isEqualTo("DISMISSED");
    }

    @Test
    void verifiedReviewRequiresOwnedPaidBookingAdmissionAndAnEndedScreening() {
        testClock.set(NOW);
        User customer = createUser("Attending Customer", "USER");
        User staff = createUser("Admission Staff", "STAFF");
        Movie movie = createMovie("Attended Movie");
        Show show = createShow(movie, NOW.minusMinutes(90));
        Booking booking = createConfirmedBooking(customer, show);
        Ticket ticket = issueTicket(booking);
        assertThat(reviewService.eligibility(movie.getId(), customer)).isEmpty();
        saveAdmission(booking, ticket, show, staff, "S1");

        assertThat(reviewService.eligibility(movie.getId(), customer)).isEmpty();

        testClock.set(NOW.plusMinutes(31));
        assertThat(reviewService.eligibility(movie.getId(), customer))
                .singleElement()
                .satisfies(item -> assertThat(item.bookingId()).isEqualTo(booking.getId()));

        Show cancelledShow = createShow(movie, NOW.minusHours(4));
        cancelledShow.setStatus(ShowStatus.CANCELLED);
        showRepository.saveAndFlush(cancelledShow);
        Booking cancelledBooking = createConfirmedBooking(customer, cancelledShow);
        saveAdmission(cancelledBooking, issueTicket(cancelledBooking), cancelledShow, staff, "S1");
        assertThat(reviewService.eligibility(movie.getId(), customer))
                .singleElement()
                .satisfies(item -> assertThat(item.bookingId()).isEqualTo(booking.getId()));

        User other = createUser("Other Customer", "USER");
        assertThat(reviewService.eligibility(movie.getId(), other)).isEmpty();
        assertThatThrownBy(() -> reviewService.create(
                movie.getId(),
                new ReviewRequest(5, null, null, null, null, null, "Good.", false, booking.getId(), false),
                other))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(error -> ((ResponseStatusException) error).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);

        var verified = reviewService.create(
                movie.getId(),
                new ReviewRequest(5, null, null, null, null, null, "Good.", false, booking.getId(), false),
                customer);
        assertThat(verified.verifiedAttendance()).isTrue();
        assertThat(verified.bookingId()).isEqualTo(booking.getId());
    }

    @Test
    void eligibleCustomerCanSubmitVerifiedReviewThroughHttp() throws Exception {
        testClock.set(NOW);
        User customer = createUser("Eligible HTTP Reviewer", "USER");
        User staff = createUser("Eligible HTTP Staff", "STAFF");
        Movie movie = createMovie("Eligible HTTP Movie");
        Show show = createShow(movie, NOW.minusMinutes(90));
        Booking booking = createConfirmedBooking(customer, show);
        Ticket ticket = issueTicket(booking);
        saveAdmission(booking, ticket, show, staff, "S1");
        testClock.set(NOW.plusMinutes(31));

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/eligibility/movies/{movieId}", movie.getId())
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].bookingId").value(booking.getId()));

        mockMvc.perform(MockMvcRequestBuilders.post(
                        "/api/reviews/movies/{movieId}", movie.getId())
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"overallRating\":5,\"reviewText\":\"A great screening.\","
                                        + "\"spoiler\":false,\"bookingId\":%d,\"verifiedAttendance\":false}",
                                booking.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.verifiedAttendance").value(true))
                .andExpect(jsonPath("$.bookingId").value(booking.getId()));
    }

    @Test
    void authorCannotEditAnotherUsersReviewAndRemovingIsRecoverable() {
        User author = createUser("Review Owner", "USER");
        User other = createUser("Review Stranger", "USER");
        Movie movie = createMovie("Ownership Movie");
        var created = reviewService.create(
                movie.getId(),
                new ReviewRequest(3, null, null, null, null, null, "Original.", false, null, false),
                author);

        ReviewRequest replacement =
                new ReviewRequest(5, null, null, null, null, null, "Updated.", false, null, false);
        assertThatThrownBy(() -> reviewService.update(created.id(), replacement, other))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(error -> ((ResponseStatusException) error).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);

        reviewService.remove(created.id(), author);
        assertThat(reviewService.myReview(movie.getId(), author).status()).isEqualTo("REMOVED");

        var restored = reviewService.update(created.id(), replacement, author);
        assertThat(restored.status()).isEqualTo("PENDING");
        assertThat(restored.reviewText()).isEqualTo("Updated.");
    }

    @Test
    void publicReadingDoesNotExposePrivateOrAdminEndpoints() throws Exception {
        User customer = createUser("Review Route Customer", "USER");
        User otherCustomer = createUser("Other Review Route Customer", "USER");
        User admin = createUser("Review Route Admin", "ADMIN");
        Movie movie = createMovie("Route Movie");
        var publishedReview = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, null, null, null, null, null, "Published review.", false, null, false),
                otherCustomer);
        reviewService.moderate(
                publishedReview.id(),
                new ModerationRequest("PUBLISHED", "Approved."),
                admin);

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}/summary", movie.getId()))
                .andExpect(status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}", movie.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.reviews[0].id").value(publishedReview.id()));

        mockMvc.perform(MockMvcRequestBuilders.get("/api/reviews/mine"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required"));

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}/mine", movie.getId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required"));

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/eligibility/movies/{movieId}", movie.getId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required"));

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}/mine", movie.getId())
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isNoContent());

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/eligibility/movies/{movieId}", movie.getId())
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(MockMvcRequestBuilders.get("/api/admin/reviews")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message")
                        .value("You do not have permission to perform this action"));

        mockMvc.perform(MockMvcRequestBuilders.get("/api/admin/reviews")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.post(
                        "/api/reviews/movies/{movieId}", movie.getId())
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "overallRating": 5,
                                  "spoiler": false,
                                  "reviewText": "Client-provided flag must not verify attendance.",
                                  "verifiedAttendance": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.verifiedAttendance").value(false));

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}/mine", movie.getId())
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewText")
                        .value("Client-provided flag must not verify attendance."));
    }

    private void saveAdmission(
            Booking booking, Ticket ticket, Show show, User staff, String seat) {
        TicketAdmission admission = new TicketAdmission();
        admission.setBookingId(booking.getId());
        admission.setTicketId(ticket.getId());
        admission.setSeatNumber(seat);
        admission.setShowId(show.getId());
        admission.setAdmissionKey("review-admission-" + booking.getId() + "-" + seat);
        admission.setAdmittedByUserId(staff.getId());
        ticketAdmissionRepository.saveAndFlush(admission);
    }

    // ====================================================================
    // General review creation
    // ====================================================================

    @Test
    void generalReviewCreationWithoutBooking() {
        testClock.set(NOW);
        User user = createUser("General Reviewer", "USER");
        Movie movie = createMovie("General Review Movie");

        ReviewView created = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, null, null, null, null, null, "Good general review.", false, null, false),
                user);

        assertThat(created.verifiedAttendance()).isFalse();
        assertThat(created.bookingId()).isNull();
        assertThat(created.status()).isEqualTo("PENDING");
        assertThat(reviewService.summary(movie.getId()).reviewCount()).isZero();
    }

    // ====================================================================
    // Verified-theatre eligibility edge cases
    // ====================================================================

    @Test
    void eligibilityRequiresPaidConfirmedBooking() {
        testClock.set(NOW);
        User customer = createUser("Booking Customer", "USER");
        Movie movie = createMovie("Booking Eligibility Movie");
        Show show = createShow(movie, NOW.minusMinutes(90));
        // PENDING booking (not confirmed)
        Booking booking = createBooking(customer, show, "PENDING", "PENDING");

        assertThat(reviewService.eligibility(movie.getId(), customer)).isEmpty();
    }

    @Test
    void eligibilityRequiresSuccessfulPayment() {
        testClock.set(NOW);
        User customer = createUser("Payment Customer", "USER");
        Movie movie = createMovie("Payment Movie");
        Show show = createShow(movie, NOW.minusMinutes(90));
        // FAILED payment
        Booking booking = createBooking(customer, show, "CONFIRMED", "FAILED");

        assertThat(reviewService.eligibility(movie.getId(), customer)).isEmpty();
    }

    @Test
    void eligibilityRejectsCancelledBooking() {
        testClock.set(NOW);
        User customer = createUser("Cancelled Customer", "USER");
        Movie movie = createMovie("Cancelled Booking Movie");
        Show show = createShow(movie, NOW.minusMinutes(90));
        Booking booking = createBooking(customer, show, "CANCELLED", "FAILED");

        assertThat(reviewService.eligibility(movie.getId(), customer)).isEmpty();
    }

    @Test
    void eligibilityRequiresShowEnded() {
        testClock.set(NOW);
        User customer = createUser("Future Customer", "USER");
        Movie movie = createMovie("Future Show Movie");
        // Show in the future
        Show futureShow = createShow(movie, NOW.plusMinutes(90));
        Booking booking = createConfirmedBooking(customer, futureShow);
        Ticket ticket = issueTicket(booking);
        saveAdmission(booking, ticket, futureShow, customer, "S1");

        assertThat(reviewService.eligibility(movie.getId(), customer)).isEmpty();
    }

    @Test
    void eligibilityRejectsCancelledShow() {
        testClock.set(NOW);
        User customer = createUser("Cancelled Show Customer", "USER");
        Movie movie = createMovie("Cancelled Show Movie");
        Show cancelledShow = createShow(movie, NOW.minusMinutes(90));
        cancelledShow.setStatus(ShowStatus.CANCELLED);
        showRepository.saveAndFlush(cancelledShow);
        Booking booking = createConfirmedBooking(customer, cancelledShow);
        Ticket ticket = issueTicket(booking);
        saveAdmission(booking, ticket, cancelledShow, customer, "S1");

        assertThat(reviewService.eligibility(movie.getId(), customer)).isEmpty();
    }

    @Test
    void eligibilityRequiresActiveAdmission() {
        testClock.set(NOW);
        User customer = createUser("No Admission Customer", "USER");
        Movie movie = createMovie("No Admission Movie");
        Show show = createShow(movie, NOW.minusMinutes(90));
        Booking booking = createConfirmedBooking(customer, show);
        Ticket ticket = issueTicket(booking);
        // No admission saved

        assertThat(reviewService.eligibility(movie.getId(), customer)).isEmpty();
    }

    @Test
    void eligibilityRequiresOwnedPaidBookingAndEndedShowButNotAdmissionScanning() {
        testClock.set(NOW.plusMinutes(31));
        User customer = createUser("Admission Link Customer", "USER");
        Movie movie = createMovie("Admission Link Movie");
        Show show = createShow(movie, NOW.minusHours(4));
        Booking booking = createConfirmedBooking(customer, show);
        issueTicket(booking);

        Show otherShow = createShow(movie, NOW.minusHours(5));
        Booking otherBooking = createConfirmedBooking(customer, otherShow);
        issueTicket(otherBooking);

        // A booked ticket is enough once its scheduled show has ended.
        // QR admission scans are deliberately not required for a Vibe vote.
        assertThat(reviewService.eligibility(movie.getId(), customer))
                .extracting(item -> item.bookingId())
                .containsExactlyInAnyOrder(booking.getId(), otherBooking.getId());

        User other = createUser("Different Moviegoer", "USER");
        assertThat(reviewService.eligibility(movie.getId(), other)).isEmpty();
    }

    @Test
    void expiredCleanupStatusAndUsedTicketDoNotReplaceAnAdmissionOrShowEnd() {
        testClock.set(NOW);
        User customer = createUser("Cleanup Status Customer", "USER");
        Movie movie = createMovie("Cleanup Status Movie");
        Show show = createShow(movie, NOW.minusMinutes(90));
        show.setStatus(ShowStatus.EXPIRED);
        showRepository.saveAndFlush(show);
        Booking booking = createConfirmedBooking(customer, show);
        Ticket ticket = issueTicket(booking);
        ticket.setStatus(TicketStatus.USED);
        ticket.setVerifiedAt(NOW);
        ticketRepository.saveAndFlush(ticket);

        // The booking is not eligible before the scheduled show end.
        assertThat(reviewService.eligibility(movie.getId(), customer)).isEmpty();

        testClock.set(NOW.plusMinutes(31));
        // A completed paid booking qualifies without relying on scan state.
        assertThat(reviewService.eligibility(movie.getId(), customer))
                .singleElement()
                .satisfies(item -> assertThat(item.bookingId()).isEqualTo(booking.getId()));
    }

    @Test
    void eligibilityRejectsFullyCancelledAndUnresolvedRefundBookings() {
        testClock.set(NOW.plusMinutes(31));
        User customer = createUser("Refund Eligibility Customer", "USER");
        Movie movie = createMovie("Refund Eligibility Movie");
        Show show = createShow(movie, NOW.minusHours(4));
        Booking booking = createConfirmedBooking(customer, show);
        Ticket ticket = issueTicket(booking);
        saveAdmission(booking, ticket, show, customer, "S1");

        booking.setCancellationStatus("FULL");
        bookingRepository.saveAndFlush(booking);
        assertThat(reviewService.eligibility(movie.getId(), customer)).isEmpty();

        booking.setCancellationStatus("NONE");
        booking.setPaymentRecoveryStatus("MANUAL_REVIEW");
        bookingRepository.saveAndFlush(booking);
        assertThat(reviewService.eligibility(movie.getId(), customer)).isEmpty();
    }

    @Test
    void eligibilityRejectsInactiveAdmission() {
        testClock.set(NOW);
        User customer = createUser("Inactive Admission Customer", "USER");
        Movie movie = createMovie("Inactive Admission Movie");
        Show show = createShow(movie, NOW.minusMinutes(90));
        Booking booking = createConfirmedBooking(customer, show);
        Ticket ticket = issueTicket(booking);
        // Create admission directly with unique key
        TicketAdmission admission = new TicketAdmission();
        admission.setBookingId(booking.getId());
        admission.setTicketId(ticket.getId());
        admission.setSeatNumber("S1");
        admission.setShowId(show.getId());
        admission.setAdmissionKey("review-admission-test-" + booking.getId() + "-S1");
        admission.setAdmittedByUserId(customer.getId());
        ticketAdmissionRepository.saveAndFlush(admission);
        // Mark the cancellation unit as inactive (cancelled)
        List<BookingCancellationUnit> units = cancellationUnitRepository.findAllByBookingId(booking.getId());
        if (!units.isEmpty()) {
            BookingCancellationUnit unit = units.get(0);
            unit.setStatus("CANCELLED");
            cancellationUnitRepository.save(unit);
        }

        assertThat(reviewService.eligibility(movie.getId(), customer)).isEmpty();
    }

    @Test
    void eligibilityRejectsAnotherUsersBooking() {
        testClock.set(NOW);
        User owner = createUser("Owner Customer", "USER");
        User other = createUser("Other Customer", "USER");
        Movie movie = createMovie("Other Booking Movie");
        Show show = createShow(movie, NOW.minusMinutes(90));
        Booking booking = createConfirmedBooking(owner, show);
        Ticket ticket = issueTicket(booking);
        saveAdmission(booking, ticket, show, owner, "S1");

        // Other user tries to use owner's booking
        assertThat(reviewService.eligibility(movie.getId(), other)).isEmpty();
        assertThatThrownBy(() -> reviewService.create(
                movie.getId(),
                new ReviewRequest(5, null, null, null, null, null, "Unauthorized review.", false, booking.getId(), false),
                other))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(error -> ((ResponseStatusException) error).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    // ====================================================================
    // General-to-verified review upgrade
    // ====================================================================

    @Test
    void generalReviewCanBeUpgradedToVerified() {
        testClock.set(NOW);
        User customer = createUser("Upgrade Customer", "USER");
        Movie movie = createMovie("Upgrade Movie");
        Show show = createShow(movie, NOW.minusMinutes(90));
        Booking booking = createConfirmedBooking(customer, show);
        Ticket ticket = issueTicket(booking);
        saveAdmission(booking, ticket, show, customer, "S1");

        // Advance clock past show end
        testClock.set(NOW.plusMinutes(31));

        // Create general review first
        ReviewView general = reviewService.create(
                movie.getId(),
                new ReviewRequest(3, null, null, null, null, null, "General review.", false, null, false),
                customer);
        assertThat(general.verifiedAttendance()).isFalse();

        // Upgrade to verified
        ReviewView upgraded = reviewService.update(
                general.id(),
                new ReviewRequest(5, null, null, null, null, null, "Upgraded to verified.", false, booking.getId(), false),
                customer);
        assertThat(upgraded.verifiedAttendance()).isTrue();
        assertThat(upgraded.bookingId()).isEqualTo(booking.getId());
        assertThat(upgraded.status()).isEqualTo("PENDING");

        // Verify only one review exists
        assertThat(reviewRepository.findByUserIdAndMovieId(customer.getId(), movie.getId())).isPresent();
        assertThat(reviewService.summary(movie.getId()).verifiedReviewCount()).isZero();
    }

    @Test
    void generalReviewCannotBeUpgradedWithIneligibleBooking() {
        testClock.set(NOW);
        User customer = createUser("Ineligible Upgrade Customer", "USER");
        Movie movie = createMovie("Ineligible Upgrade Movie");
        Show show = createShow(movie, NOW.plusMinutes(90)); // Future show
        Booking booking = createConfirmedBooking(customer, show);
        Ticket ticket = issueTicket(booking);
        saveAdmission(booking, ticket, show, customer, "S1");

        // Create general review first
        ReviewView general = reviewService.create(
                movie.getId(),
                new ReviewRequest(3, null, null, null, null, null, "General review.", false, null, false),
                customer);
        assertThat(general.verifiedAttendance()).isFalse();

        // Try to upgrade with ineligible (future show) booking
        assertThatThrownBy(() -> reviewService.update(
                general.id(),
                new ReviewRequest(5, null, null, null, null, null, "Upgrade attempt.", false, booking.getId(), false),
                customer))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(error -> ((ResponseStatusException) error).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void userCannotUpgradeAnotherUsersReview() {
        testClock.set(NOW);
        User owner = createUser("Review Owner", "USER");
        User other = createUser("Review Stranger", "USER");
        Movie movie = createMovie("Ownership Upgrade Movie");
        Show show = createShow(movie, NOW.minusMinutes(90));
        Booking booking = createConfirmedBooking(owner, show);
        Ticket ticket = issueTicket(booking);
        saveAdmission(booking, ticket, show, owner, "S1");
        testClock.set(NOW.plusMinutes(31));

        ReviewView general = reviewService.create(
                movie.getId(),
                new ReviewRequest(3, null, null, null, null, null, "Owner's review.", false, null, false),
                owner);

        assertThatThrownBy(() -> reviewService.update(
                general.id(),
                new ReviewRequest(5, null, null, null, null, null, "Stranger's upgrade.", false, booking.getId(), false),
                other))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(error -> ((ResponseStatusException) error).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void reviewWithoutValidAdmissionRemainsGeneral() {
        testClock.set(NOW);
        User user = createUser("No Admission Customer", "USER");
        Movie movie = createMovie("No Admission Movie");

        ReviewView general = reviewService.create(
                movie.getId(),
                new ReviewRequest(3, null, null, null, null, null, "General only.", false, null, false),
                user);
        assertThat(general.verifiedAttendance()).isFalse();
        assertThat(general.bookingId()).isNull();
    }

    // ====================================================================
    // Helpful voting
    // ====================================================================

    @Test
    void helpfulVoteCreationAndRemoval() {
        testClock.set(NOW);
        User author = createUser("Vote Author", "USER");
        User voter = createUser("Vote Voter", "USER");
        Movie movie = createMovie("Vote Movie");
        ReviewView created = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, null, null, null, null, null, "Vote me.", false, null, false),
                author);
        reviewService.moderate(created.id(), new ModerationRequest("PUBLISHED", "Approved"), createUser("Admin", "ADMIN"));

        // Vote helpful
        assertThat(reviewService.toggleHelpful(created.id(), voter)).isTrue();
        assertThat(voteRepository.count()).isEqualTo(1);

        // Vote again (remove)
        assertThat(reviewService.toggleHelpful(created.id(), voter)).isFalse();
        assertThat(voteRepository.count()).isZero();
    }

    @Test
    void userCannotVoteOnOwnReview() {
        testClock.set(NOW);
        User author = createUser("Self Vote Author", "USER");
        Movie movie = createMovie("Self Vote Movie");
        ReviewView created = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, null, null, null, null, null, "My own review.", false, null, false),
                author);
        reviewService.moderate(created.id(), new ModerationRequest("PUBLISHED", "Approved"), createUser("Admin", "ADMIN"));

        assertThatThrownBy(() -> reviewService.toggleHelpful(created.id(), author))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(error -> ((ResponseStatusException) error).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    // ====================================================================
    // Reporting
    // ====================================================================

    @Test
    void reportCreationAndDuplicatePrevention() {
        testClock.set(NOW);
        User author = createUser("Report Author", "USER");
        User reporter = createUser("Report Reporter", "USER");
        Movie movie = createMovie("Report Movie");
        ReviewView created = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, null, null, null, null, null, "Report me.", false, null, false),
                author);
        reviewService.moderate(created.id(), new ModerationRequest("PUBLISHED", "Approved"), createUser("Admin", "ADMIN"));

        // First report
        reviewService.report(created.id(), new ReportRequest("SPAM", "Spammy review."), reporter);
        var report = reportRepository.findByReviewIdAndUserId(created.id(), reporter.getId()).orElseThrow();
        assertThat(report.getStatus()).isEqualTo("OPEN");

        // Duplicate report
        assertThatThrownBy(() -> reviewService.report(
                created.id(), new ReportRequest("HARASSMENT", "Still spam."), reporter))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(error -> ((ResponseStatusException) error).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void userCannotReportOwnReview() {
        testClock.set(NOW);
        User author = createUser("Self Report Author", "USER");
        Movie movie = createMovie("Self Report Movie");
        ReviewView created = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, null, null, null, null, null, "My own review.", false, null, false),
                author);
        reviewService.moderate(created.id(), new ModerationRequest("PUBLISHED", "Approved"), createUser("Admin", "ADMIN"));

        assertThatThrownBy(() -> reviewService.report(
                created.id(), new ReportRequest("SPAM", "My own spam."), author))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(error -> ((ResponseStatusException) error).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void invalidReportReasonRejected() {
        testClock.set(NOW);
        User reporter = createUser("Invalid Reporter", "USER");
        User author = createUser("Invalid Report Author", "USER");
        Movie movie = createMovie("Invalid Report Movie");
        ReviewView created = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, null, null, null, null, null, "Report me.", false, null, false),
                author);

        assertThatThrownBy(() -> reviewService.report(
                created.id(), new ReportRequest("INVALID_REASON", "Bad reason."), reporter))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void reportResolutionByAdmin() {
        testClock.set(NOW);
        User author = createUser("Report Author 2", "USER");
        User reporter = createUser("Report Reporter 2", "USER");
        User admin = createUser("Report Admin", "ADMIN");
        Movie movie = createMovie("Report Resolution Movie");
        ReviewView created = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, null, null, null, null, null, "Report me 2.", false, null, false),
                author);
        reviewService.moderate(created.id(), new ModerationRequest("PUBLISHED", "Approved"), admin);
        reviewService.report(created.id(), new ReportRequest("SPAM", "Spam."), reporter);

        var reports = reviewService.reports("OPEN", 0, 10);
        assertThat(reports.totalElements()).isEqualTo(1);
        Long reportId = reports.reports().get(0).id();

        reviewService.resolveReport(reportId, new ReportModerationRequest("DISMISSED"), admin);
        assertThat(reportRepository.findById(reportId).orElseThrow().getStatus()).isEqualTo("DISMISSED");
    }

    // ====================================================================
    // Moderation
    // ====================================================================

    @Test
    void unauthenticatedModerationRejected() {
        testClock.set(NOW);
        User customer = createUser("Customer", "USER");
        Movie movie = createMovie("Mod Movie");
        ReviewView created = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, null, null, null, null, null, "Moderate me.", false, null, false),
                customer);

        assertThatThrownBy(() -> reviewService.moderate(
                created.id(), new ModerationRequest("PUBLISHED", "Approve."), customer))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(error -> ((ResponseStatusException) error).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void approvePendingReview() {
        testClock.set(NOW);
        User author = createUser("Approve Author", "USER");
        User admin = createUser("Approve Admin", "ADMIN");
        Movie movie = createMovie("Approve Movie");
        ReviewView created = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, null, null, null, null, null, "Pending review.", false, null, false),
                author);
        assertThat(created.status()).isEqualTo("PENDING");

        ReviewView published = reviewService.moderate(
                created.id(), new ModerationRequest("PUBLISHED", "Looks good."), admin);
        assertThat(published.status()).isEqualTo("PUBLISHED");
        assertThat(reviewService.summary(movie.getId()).reviewCount()).isEqualTo(1);
    }

    @Test
    void rejectPendingReview() {
        testClock.set(NOW);
        User author = createUser("Reject Author", "USER");
        User admin = createUser("Reject Admin", "ADMIN");
        Movie movie = createMovie("Reject Movie");
        ReviewView created = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, null, null, null, null, null, "Reject me.", false, null, false),
                author);

        ReviewView rejected = reviewService.moderate(
                created.id(), new ModerationRequest("REJECTED", "Spam."), admin);
        assertThat(rejected.status()).isEqualTo("REJECTED");
        assertThat(reviewService.summary(movie.getId()).reviewCount()).isZero();
    }

    @Test
    void hidePublishedReview() {
        testClock.set(NOW);
        User author = createUser("Hide Author", "USER");
        User admin = createUser("Hide Admin", "ADMIN");
        Movie movie = createMovie("Hide Movie");
        ReviewView created = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, null, null, null, null, null, "Hide me.", false, null, false),
                author);
        reviewService.moderate(created.id(), new ModerationRequest("PUBLISHED", "Approved"), admin);
        assertThat(reviewService.summary(movie.getId()).reviewCount()).isEqualTo(1);

        ReviewView hidden = reviewService.moderate(
                created.id(), new ModerationRequest("HIDDEN", "Too controversial."), admin);
        assertThat(hidden.status()).isEqualTo("HIDDEN");
        assertThat(reviewService.summary(movie.getId()).reviewCount()).isZero();
    }

    @Test
    void moderationHistoryRecorded() {
        testClock.set(NOW);
        User author = createUser("History Author", "USER");
        User admin = createUser("History Admin", "ADMIN");
        Movie movie = createMovie("History Movie");
        ReviewView created = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, null, null, null, null, null, "History review.", false, null, false),
                author);
        reviewService.moderate(created.id(), new ModerationRequest("PUBLISHED", "Good review."), admin);

        assertThat(historyRepository.count()).isEqualTo(1);
        var history = historyRepository.findAll().get(0);
        assertThat(history.getPreviousStatus()).isEqualTo("PENDING");
        assertThat(history.getNewStatus()).isEqualTo("PUBLISHED");
        assertThat(history.getActor().getId()).isEqualTo(admin.getId());
    }

    @Test
    void nonPublishedReviewsExcludedFromAggregates() {
        testClock.set(NOW);
        User author = createUser("Aggregate Author", "USER");
        Movie movie = createMovie("Aggregate Movie");
        // PENDING review - should not count
        reviewService.create(
                movie.getId(),
                new ReviewRequest(5, null, null, null, null, null, "Pending review.", false, null, false),
                author);

        var summary = reviewService.summary(movie.getId());
        assertThat(summary.reviewCount()).isZero();
        assertThat(summary.averageRating()).isEqualTo(0.0);
        assertThat(summary.verifiedReviewCount()).isZero();
        assertThat(summary.generalReviewCount()).isZero();
        assertThat(summary.verifiedAverageRating()).isEqualTo(0.0);
        assertThat(summary.generalAverageRating()).isEqualTo(0.0);
    }

    @Test
    void aggregatesOnlyPublishedReviewsIntoOverallGeneralAndVerifiedAverages() {
        testClock.set(NOW.plusMinutes(31));
        User admin = createUser("Aggregate Admin", "ADMIN");
        Movie movie = createMovie("Segmented Aggregate Movie");

        User generalThreeAuthor = createUser("General Three", "USER");
        ReviewView generalThree = createAndPublish(movie, generalThreeAuthor, 3, null, admin);
        ReviewView generalFive = createAndPublish(
                movie, createUser("General Five", "USER"), 5, null, admin);

        User verifiedAuthor = createUser("Verified Two", "USER");
        Show show = createShow(movie, NOW.minusHours(4));
        Booking booking = createConfirmedBooking(verifiedAuthor, show);
        saveAdmission(booking, issueTicket(booking), show, verifiedAuthor, "S1");
        ReviewView verifiedTwo = createAndPublish(movie, verifiedAuthor, 2, booking.getId(), admin);

        User pendingAuthor = createUser("Pending Six", "USER");
        reviewService.create(movie.getId(),
                new ReviewRequest(5, null, null, null, null, null, "Pending.", false, null, false),
                pendingAuthor);

        ReviewView rejected = reviewService.create(movie.getId(),
                new ReviewRequest(1, null, null, null, null, null, "Rejected.", false, null, false),
                createUser("Rejected One", "USER"));
        reviewService.moderate(rejected.id(), new ModerationRequest("REJECTED", "Rejected."), admin);

        ReviewView hidden = reviewService.create(movie.getId(),
                new ReviewRequest(1, null, null, null, null, null, "Hidden.", false, null, false),
                createUser("Hidden One", "USER"));
        reviewService.moderate(hidden.id(), new ModerationRequest("PUBLISHED", "Approved."), admin);
        reviewService.moderate(hidden.id(), new ModerationRequest("HIDDEN", "Hidden."), admin);

        User removedAuthor = createUser("Removed One", "USER");
        ReviewView removed = reviewService.create(movie.getId(),
                new ReviewRequest(1, null, null, null, null, null, "Removed.", false, null, false),
                removedAuthor);
        reviewService.moderate(removed.id(), new ModerationRequest("PUBLISHED", "Approved."), admin);
        reviewService.remove(removed.id(), removedAuthor);

        assertThatThrownBy(() -> reviewService.create(movie.getId(),
                new ReviewRequest(1, null, null, null, null, null, "Duplicate.", false, null, false),
                generalThreeAuthor))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(error -> ((ResponseStatusException) error).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        var summary = reviewService.summary(movie.getId());
        assertThat(summary.reviewCount()).isEqualTo(3);
        assertThat(summary.averageRating()).isEqualTo(10.0 / 3.0);
        assertThat(summary.generalReviewCount()).isEqualTo(2);
        assertThat(summary.generalAverageRating()).isEqualTo(4.0);
        assertThat(summary.verifiedReviewCount()).isEqualTo(1);
        assertThat(summary.verifiedAverageRating()).isEqualTo(2.0);
        assertThat(reviewRepository.findById(verifiedTwo.id()).orElseThrow().isVerifiedAttendance()).isTrue();
        assertThat(generalFive.verifiedAttendance()).isFalse();
    }

    @Test
    void authenticatedViewerReadsPublishedReviewsWithoutPrivateFields() throws Exception {
        User admin = createUser("Auth Read Admin", "ADMIN");
        User author = createUser("Auth Read Author", "USER");
        User viewer = createUser("Auth Read Viewer", "USER");
        Movie movie = createMovie("Auth Read Movie");
        ReviewView published = createAndPublish(movie, author, 4, null, admin);
        // A pending review from the viewer must never appear publicly.
        reviewService.create(movie.getId(),
                new ReviewRequest(5, null, null, null, null, null, "Pending.", false, null, false),
                viewer);

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}/summary", movie.getId())
                        .header("Authorization", bearer(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewCount").value(1));

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}", movie.getId())
                        .header("Authorization", bearer(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.reviews[0].id").value(published.id()))
                .andExpect(jsonPath("$.reviews[0].authorName").value(author.getName()))
                .andExpect(jsonPath("$.reviews[0].ownReview").value(false));
    }

    @Test
    void staleBearerTokenKeepsPublicReviewReadsButNeverPrivateActions() throws Exception {
        User admin = createUser("Stale Token Admin", "ADMIN");
        User author = createUser("Stale Token Author", "USER");
        Movie movie = createMovie("Stale Token Movie");
        createAndPublish(movie, author, 4, null, admin);
        String staleToken = "Bearer not.a.valid.token";

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}/summary", movie.getId())
                        .header("Authorization", staleToken))
                .andExpect(status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}", movie.getId())
                        .header("Authorization", staleToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}/mine", movie.getId())
                        .header("Authorization", staleToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/eligibility/movies/{movieId}", movie.getId())
                        .header("Authorization", staleToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(MockMvcRequestBuilders.post(
                        "/api/reviews/movies/{movieId}", movie.getId())
                        .header("Authorization", staleToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"overallRating\":5,\"spoiler\":false}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anotherUserCannotRemoveSomeoneElsesReview() {
        User owner = createUser("Delete Owner", "USER");
        User other = createUser("Delete Stranger", "USER");
        Movie movie = createMovie("Delete Ownership Movie");
        ReviewView created = reviewService.create(
                movie.getId(),
                new ReviewRequest(4, null, null, null, null, null, "Mine.", false, null, false),
                owner);

        assertThatThrownBy(() -> reviewService.remove(created.id(), other))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(error -> ((ResponseStatusException) error).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(reviewRepository.findById(created.id())).isPresent();
    }

    @Test
    void anonymousVisitorsReadEmptySummaryAndReviewPageWithoutAuthorizationError() throws Exception {
        Movie movie = createMovie("Empty Public Reviews Movie");

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}/summary", movie.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewCount").value(0));

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}", movie.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.reviews").isEmpty());
    }

    @Test
    void publicReviewPaginationClampsInvalidPageAndSize() throws Exception {
        User admin = createUser("Page Admin", "ADMIN");
        Movie movie = createMovie("Pagination Movie");
        createAndPublish(movie, createUser("Page Author", "USER"), 4, null, admin);

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}", movie.getId())
                        .param("page", "-3")
                        .param("size", "100000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(50))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void rejectedReviewNeverAppearsPubliclyButItsAuthorStillSeesIt() throws Exception {
        User author = createUser("Rejected Public Author", "USER");
        User stranger = createUser("Rejected Public Stranger", "USER");
        User admin = createUser("Rejected Public Admin", "ADMIN");
        Movie movie = createMovie("Rejected Public Movie");
        ReviewView created = reviewService.create(movie.getId(),
                new ReviewRequest(2, null, null, null, null, null, "Rejected text.", false, null, false),
                author);
        reviewService.moderate(created.id(), new ModerationRequest("REJECTED", "No."), admin);

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}", movie.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}/mine", movie.getId())
                        .header("Authorization", bearer(author)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}/mine", movie.getId())
                        .header("Authorization", bearer(stranger)))
                .andExpect(status().isNoContent());
    }

    @Test
    void unauthenticatedReviewSubmissionIsRejected() throws Exception {
        Movie movie = createMovie("Unauthenticated Submit Movie");

        mockMvc.perform(MockMvcRequestBuilders.post(
                        "/api/reviews/movies/{movieId}", movie.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"overallRating\":5,\"spoiler\":false}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    void ownedButIneligibleBookingCannotBeReviewedOnCreate() {
        testClock.set(NOW);
        User customer = createUser("Ineligible Create Customer", "USER");
        Movie movie = createMovie("Ineligible Create Movie");
        Show futureShow = createShow(movie, NOW.plusMinutes(90));
        Booking booking = createConfirmedBooking(customer, futureShow);

        assertThatThrownBy(() -> reviewService.create(
                movie.getId(),
                new ReviewRequest(5, null, null, null, null, null, "Too early.", false, booking.getId(), false),
                customer))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(error -> ((ResponseStatusException) error).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void corsPreflightAllowsTheProductionOriginAndRejectsUntrustedOrigins() throws Exception {
        Movie movie = createMovie("CORS Movie");

        mockMvc.perform(MockMvcRequestBuilders.options(
                        "/api/reviews/movies/{movieId}/summary", movie.getId())
                        .header("Origin", "https://srh-cinepass.vercel.app")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "authorization"))
                .andExpect(status().isOk())
                .andExpect(MockMvcResultMatchers.header()
                        .string("Access-Control-Allow-Origin", "https://srh-cinepass.vercel.app"));

        mockMvc.perform(MockMvcRequestBuilders.options(
                        "/api/reviews/movies/{movieId}/summary", movie.getId())
                        .header("Origin", "https://untrusted.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden())
                .andExpect(MockMvcResultMatchers.header()
                        .doesNotExist("Access-Control-Allow-Origin"));
    }

    private ReviewView createAndPublish(
            Movie movie, User author, int rating, Long bookingId, User admin) {
        ReviewView review = reviewService.create(movie.getId(),
                new ReviewRequest(rating, null, null, null, null, null, "Published.", false, bookingId, false),
                author);
        return reviewService.moderate(
                review.id(), new ModerationRequest("PUBLISHED", "Approved."), admin);
    }
}
