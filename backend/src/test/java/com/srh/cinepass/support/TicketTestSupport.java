package com.srh.cinepass.support;

import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.Location;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.MovieSource;
import com.srh.cinepass.entity.MovieStatus;
import com.srh.cinepass.entity.RazorpayWebhookEvent;
import com.srh.cinepass.entity.Seat;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.Theatre;
import com.srh.cinepass.entity.TheatreVerification;
import com.srh.cinepass.entity.Ticket;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.repository.BookingRepository;
import com.srh.cinepass.repository.EmailOtpChallengeRepository;
import com.srh.cinepass.repository.LocationRepository;
import com.srh.cinepass.repository.MovieInteractionRepository;
import com.srh.cinepass.repository.MovieRepository;
import com.srh.cinepass.repository.ReferralRepository;
import com.srh.cinepass.repository.RewardAccountRepository;
import com.srh.cinepass.repository.RewardCouponRepository;
import com.srh.cinepass.repository.RewardRedemptionRepository;
import com.srh.cinepass.repository.RewardTransactionRepository;
import com.srh.cinepass.repository.RazorpayWebhookEventRepository;
import com.srh.cinepass.repository.SeatRepository;
import com.srh.cinepass.repository.ShowRepository;
import com.srh.cinepass.repository.TheatreRepository;
import com.srh.cinepass.repository.TheatreVerificationRepository;
import com.srh.cinepass.repository.TicketRepository;
import com.srh.cinepass.repository.UserPreferenceRepository;
import com.srh.cinepass.repository.UserRepository;
import com.srh.cinepass.service.JwtService;
import com.srh.cinepass.service.TicketService;

import org.junit.jupiter.api.BeforeEach;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shared integration-test fixture. The full Spring context is used so that
 * security rules, JWT authentication, JPA locking and the real transaction
 * boundaries are exercised rather than mocked.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestClockConfig.class, TestTransactionManagerConfig.class})
public abstract class TicketTestSupport {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    @Autowired
    protected CacheManager cacheManager;

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JwtService jwtService;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    @Autowired
    protected TicketService ticketService;

    @Autowired
    protected TicketRepository ticketRepository;

    @Autowired
    protected BookingRepository bookingRepository;

    @Autowired
    protected ShowRepository showRepository;

    @Autowired
    protected SeatRepository seatRepository;

    @Autowired
    protected TheatreRepository theatreRepository;

    @Autowired
    protected LocationRepository locationRepository;

    @Autowired
    protected MovieRepository movieRepository;

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected EmailOtpChallengeRepository emailOtpChallengeRepository;

    @Autowired
    protected MovieInteractionRepository movieInteractionRepository;

    @Autowired
    protected UserPreferenceRepository userPreferenceRepository;

    @Autowired
    protected RewardAccountRepository rewardAccountRepository;

    @Autowired
    protected RewardTransactionRepository rewardTransactionRepository;

    @Autowired
    protected RewardCouponRepository rewardCouponRepository;

    @Autowired
    protected RewardRedemptionRepository rewardRedemptionRepository;

    @Autowired
    protected ReferralRepository referralRepository;

    @Autowired
    protected TheatreVerificationRepository theatreVerificationRepository;

    @Autowired
    protected RazorpayWebhookEventRepository webhookEventRepository;

    @Autowired
    protected com.srh.cinepass.repository.UnmatchedRefundEventRepository
            unmatchedRefundEventRepository;

    @Autowired
    protected com.srh.cinepass.repository.TicketAdmissionRepository ticketAdmissionRepository;

    @Autowired
    protected com.srh.cinepass.repository.ShowGenerationLeaseRepository
            showGenerationLeaseRepository;

    @Autowired
    protected com.srh.cinepass.repository.AutomationRunRepository
            automationRunRepository;

    @Autowired
    protected com.srh.cinepass.repository.SupportMessageRepository supportMessageRepository;

    @Autowired
    protected com.srh.cinepass.repository.SupportNotificationRepository supportNotificationRepository;

    @Autowired
    protected com.srh.cinepass.repository.SupportTicketRepository supportTicketRepository;

    @Autowired
    protected com.srh.cinepass.repository.AiChatMessageRepository aiChatMessageRepository;

    @Autowired
    protected com.srh.cinepass.repository.AiConversationRepository aiConversationRepository;

    @Autowired
    protected com.srh.cinepass.repository.BookingCancellationRepository bookingCancellationRepository;

    @Autowired
    protected com.srh.cinepass.repository.BookingRefundRepository bookingRefundRepository;

    @Autowired
    protected com.srh.cinepass.repository.BookingCancellationUnitRepository bookingCancellationUnitRepository;

    @Autowired
    protected com.srh.cinepass.repository.RetainedShowSnapshotRepository
            retainedShowSnapshotRepository;

    @Autowired
    protected com.srh.cinepass.repository.RetainedMovieSnapshotRepository
            retainedMovieSnapshotRepository;

    @Autowired
    protected com.srh.cinepass.repository.RetainedBookingSnapshotRepository
            retainedBookingSnapshotRepository;

    @Autowired
    protected com.srh.cinepass.repository.RetainedTicketSnapshotRepository
            retainedTicketSnapshotRepository;

    @Autowired
    protected com.srh.cinepass.repository.RetiredMovieRepository
            retiredMovieRepository;

    @Autowired
    protected com.srh.cinepass.repository.MovieVibeVoteRepository movieVibeVoteRepository;

    @Autowired
    protected com.srh.cinepass.repository.MovieReviewRepository movieReviewRepository;
    @Autowired
    protected com.srh.cinepass.repository.MovieReviewVoteRepository movieReviewVoteRepository;

    @Autowired
    protected com.srh.cinepass.repository.MovieReviewReportRepository movieReviewReportRepository;

    @Autowired
    protected com.srh.cinepass.repository.MovieReviewModerationHistoryRepository
            movieReviewModerationHistoryRepository;

    @Autowired
    protected com.srh.cinepass.repository.UserNotificationRepository userNotificationRepository;

    @Autowired
    protected com.srh.cinepass.repository.NotificationPreferenceRepository
            notificationPreferenceRepository;

    @Autowired
    protected MutableClock testClock;

    @BeforeEach
    void resetDatabase() {
        testClock.setInstant(Instant.now());

        // Vibe votes reference users, movies and bookings, so clear them before those parents.
        movieVibeVoteRepository.deleteAll();
        // Reviews reference users, movies and bookings, so they are cleared
        // first; otherwise a review left by another test breaks this reset.
        movieReviewModerationHistoryRepository.deleteAll();
        movieReviewReportRepository.deleteAll();
        movieReviewVoteRepository.deleteAll();
        movieReviewRepository.deleteAll();
        // Notifications reference users; clear them before users are deleted.
        userNotificationRepository.deleteAll();
        notificationPreferenceRepository.deleteAll();

        movieInteractionRepository.deleteAll();
        userPreferenceRepository.deleteAll();
        aiChatMessageRepository.deleteAll();
        aiConversationRepository.deleteAll();
        supportMessageRepository.deleteAll();
        supportNotificationRepository.deleteAll();
        supportTicketRepository.deleteAll();
        ticketAdmissionRepository.deleteAll();
        bookingRefundRepository.deleteAll();
        bookingCancellationRepository.deleteAll();
        bookingCancellationUnitRepository.deleteAll();
        rewardRedemptionRepository.deleteAll();
        rewardTransactionRepository.deleteAll();
        rewardAccountRepository.deleteAll();
        referralRepository.deleteAll();
        rewardCouponRepository.deleteAll();
        webhookEventRepository.deleteAll();
        unmatchedRefundEventRepository.deleteAll();
        theatreVerificationRepository.deleteAll();
        ticketRepository.deleteAll();
        bookingRepository.deleteAll();
        retainedTicketSnapshotRepository.deleteAll();
        retainedBookingSnapshotRepository.deleteAll();
        seatRepository.deleteAll();
        showRepository.deleteAll();
        retainedShowSnapshotRepository.deleteAll();
        theatreRepository.deleteAll();
        locationRepository.deleteAll();
        retainedMovieSnapshotRepository.deleteAll();
        retiredMovieRepository.deleteAll();
        movieRepository.deleteAll();
        emailOtpChallengeRepository.deleteAll();
        userRepository.deleteAll();

        // Clear all caches to ensure test isolation
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());

        /*
         * The generation lease is a singleton row that carries an expiry
         * timestamp. Tests move the clock freely, so the row is reset here
         * to stop one test from inheriting a lease from the previous one.
         */
        showGenerationLeaseRepository.deleteAll();

        // The automation audit rows are per-run records.
        automationRunRepository.deleteAll();
    }

    protected User createUser(String name, String role) {
        String email = name.toLowerCase().replace(" ", ".") + "."
                + SEQUENCE.incrementAndGet() + "@example.test";

        User user = new User(
                name,
                email,
                passwordEncoder.encode("Password123!"),
                role);

        return userRepository.saveAndFlush(user);
    }

    protected String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user.getEmail());
    }

    protected Movie createMovie(String title) {
        Movie movie = new Movie();
        movie.setTitle(title);
        movie.setPosterUrl("https://example.test/" + SEQUENCE.incrementAndGet() + ".jpg");
        movie.setDuration(120);
        return movieRepository.saveAndFlush(movie);
    }

    /**
     * A TMDB-managed movie with a confirmed Indian theatrical release date.
     */
    protected Movie createTmdbMovie(String title, Long tmdbId, LocalDate indiaDate) {
        Movie movie = new Movie();
        movie.setTitle(title);
        movie.setTmdbId(tmdbId);
        movie.setSource(MovieSource.TMDB);
        movie.setStatus(MovieStatus.ACTIVE);
        movie.setIndiaTheatricalReleaseDate(indiaDate);
        movie.setReleaseDate(indiaDate);
        movie.setPosterUrl("https://example.test/" + SEQUENCE.incrementAndGet() + ".jpg");
        movie.setDuration(120);
        return movieRepository.saveAndFlush(movie);
    }

    protected Location createLocation(String city) {
        Location location = new Location(
                city + " " + SEQUENCE.incrementAndGet(),
                "Test State",
                "India");

        return locationRepository.saveAndFlush(location);
    }

    protected Theatre createTheatre(User owner, String name) {
        Theatre theatre = new Theatre(name, 100, createLocation("Theatre City"));
        theatre.setOwner(owner);
        return theatreRepository.saveAndFlush(theatre);
    }

    /**
     * A theatre without an owner. Admin-created theatres are always eligible
     * for automatic show generation.
     */
    protected Theatre createAdminTheatre(String name, int totalSeats) {
        Location location = createLocation("Theatre City");
        Theatre theatre = new Theatre(name, totalSeats, location);
        return theatreRepository.saveAndFlush(theatre);
    }

    protected Show createShow(Movie movie, LocalDateTime showDateTime) {
        Location location = new Location(
                "Test City " + SEQUENCE.incrementAndGet(),
                "Test State",
                "India");

        locationRepository.saveAndFlush(location);

        Theatre theatre = new Theatre(
                "Test Theatre " + SEQUENCE.incrementAndGet(),
                100,
                location);

        theatreRepository.saveAndFlush(theatre);

        Show show = new Show();
        show.setMovie(movie);
        show.setTheatre(theatre);
        show.setShowTime(showDateTime);
        show.setTicketPrice(250.0);

        return showRepository.saveAndFlush(show);
    }

    protected Booking createBooking(
            User customer,
            Show show,
            String status,
            String paymentStatus) {

        Booking booking = new Booking();
        booking.setUserId(String.valueOf(customer.getId()));
        booking.setUserEmail(customer.getEmail());
        booking.setShow(show);
        booking.setSeatNumbers(new ArrayList<>(List.of("S1", "S2")));
        booking.setNumberOfSeats(2);
        booking.setTotalAmount(500.0);
        booking.setStatus(status);
        booking.setPaymentStatus(paymentStatus);
        booking.setBookingDate(LocalDateTime.now(testClock).minusMinutes(5));
        booking.setReservationExpiresAt(null);

        return bookingRepository.saveAndFlush(booking);
    }

    protected Booking createConfirmedBooking(User customer, Show show) {
        return createBooking(customer, show, "CONFIRMED", "PAID");
    }

    protected Ticket issueTicket(Booking booking) {
        return ticketService.issueForConfirmedBooking(booking);
    }

    /**
     * Recreates the temporary seat reservation that the real payment flow
     * leaves behind so the paid-confirmation path can be exercised end to end.
     */
    protected Booking reserveSeatsForPayment(Booking booking) {
        LocalDateTime expiresAt = LocalDateTime.now(testClock).plusMinutes(10);

        booking.setReservationExpiresAt(expiresAt);
        Booking saved = bookingRepository.saveAndFlush(booking);

        for (String seatNumber : saved.getSeatNumbers()) {
            Seat seat = new Seat();
            seat.setSeatNumber(seatNumber);
            seat.setShow(saved.getShow());
            seat.setReservedByBookingId(saved.getId());
            seat.setReservedUntil(expiresAt);
            seatRepository.saveAndFlush(seat);
        }

        return saved;
    }

    protected TheatreVerification createTheatreVerification(User owner, String status) {
        Location location = new Location(
                "Verification City " + SEQUENCE.incrementAndGet(),
                "Test State",
                "India");

        locationRepository.saveAndFlush(location);

        TheatreVerification verification = new TheatreVerification();
        verification.setUser(owner);
        verification.setTheatreName("Verification Theatre " + SEQUENCE.incrementAndGet());
        verification.setOwnerName(owner.getName());
        verification.setGstin("29ABCDE1234F1Z5");
        verification.setPanNumber("ABCDE1234F");
        verification.setRegistrationNumber("REG-12345");
        verification.setMobileNumber("9876543210");
        verification.setAddress("1 Test Road");
        verification.setCity("Test City");
        verification.setState("Test State");
        verification.setPincode("560001");
        verification.setNumberOfScreens(3);
        verification.setTotalSeats(300);
        verification.setTheatreType("MULTIPLEX");
        verification.setLocationId(location.getId());
        verification.setStatus(status);

        return theatreVerificationRepository.saveAndFlush(verification);
    }

    protected LocalDateTime showTimeWithinAdmissionWindow() {
        return LocalDateTime.now(testClock).plusMinutes(30).withSecond(0).withNano(0);
    }

    protected LocalDateTime showTimeNotYetValid() {
        return LocalDateTime.now(testClock).plusHours(5).withSecond(0).withNano(0);
    }

    protected LocalDateTime showTimeExpired() {
        return LocalDateTime.now(testClock).minusHours(3).withSecond(0).withNano(0);
    }
}
