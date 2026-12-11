package com.srh.cinepass.service;

import com.srh.cinepass.dto.RecommendedSeat;
import com.srh.cinepass.dto.SeatRecommendationRequest;
import com.srh.cinepass.dto.SeatRecommendationResponse;
import com.srh.cinepass.dto.UserSeatPreferenceRequest;
import com.srh.cinepass.dto.UserSeatPreferenceView;
import com.srh.cinepass.entity.Seat;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.entity.UserSeatPreference;
import com.srh.cinepass.repository.SeatRepository;
import com.srh.cinepass.repository.ShowRepository;
import com.srh.cinepass.repository.UserSeatPreferenceRepository;
import com.srh.cinepass.util.BusinessTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Deterministic, explainable seat recommendation engine.
 *
 * <p>Recommendations are advisory only. They never reserve, lock, or book
 * seats. Actual booking always flows through the existing
 * {@link com.srh.cinepass.service.BookingService} with its full locking and
 * concurrency controls.</p>
 *
 * <p>All scoring uses only data already available in the system:
 * seat numbers, row/column derived from the existing 10-column estimate,
 * seat availability, ticket price, and user preferences. No acoustic,
 * legroom, recliner, or accessibility quality is claimed without reliable
 * source metadata.</p>
 *
 * <p>The seat layout (10 columns per row) is an estimate derived from the
 * existing frontend {@code seatLabels.js} mapping. It may not match the
 * physical auditorium exactly.</p>
 */
@Service
public class SmartSeatRecommendationService {

    private static final Logger log =
            LoggerFactory.getLogger(SmartSeatRecommendationService.class);

    // Maximum seats per booking, matching BookingService limit.
    private static final int MAX_SEATS_PER_BOOKING = 5;

    // Scoring weights (sum to 1.0).
    private static final double W_HORIZONTAL = 0.30;
    private static final double W_DISTANCE = 0.25;
    private static final double W_GROUP = 0.20;
    private static final double W_BUDGET = 0.15;
    private static final double W_AVAILABILITY = 0.10;

    private final SeatRepository seatRepository;
    private final ShowRepository showRepository;
    private final UserSeatPreferenceRepository preferenceRepository;
    private final Clock clock;

    public SmartSeatRecommendationService(
            SeatRepository seatRepository,
            ShowRepository showRepository,
            UserSeatPreferenceRepository preferenceRepository,
            Clock clock) {

        this.seatRepository = seatRepository;
        this.showRepository = showRepository;
        this.preferenceRepository = preferenceRepository;
        this.clock = clock;
    }

    // ====================================================================
    // Recommendation
    // ====================================================================

    /**
     * Generate seat recommendations for a show.
     *
     * <p>All candidate combinations are scored deterministically. The top
     * recommendation is returned with a match score and explanation.</p>
     *
     * @param showId the show for which to recommend seats
     * @param request user preferences (may be null for automatic defaults)
     * @param userId the authenticated user id, or null for anonymous users
     * @return a seat recommendation response, or null if no seats are available
     */
    @Transactional(readOnly = true)
    public SeatRecommendationResponse recommendSeats(
            Long showId,
            SeatRecommendationRequest request,
            Long userId) {

        if (showId == null) {
            throw new IllegalArgumentException("Show ID is required");
        }

        Show show = showRepository.findById(showId)
                .orElseThrow(() -> new IllegalArgumentException("Show not found"));

        List<Seat> allSeats = seatRepository.findByShowIdOrderByIdAsc(showId);

        if (allSeats.isEmpty()) {
            return null;
        }

        LocalDateTime now = BusinessTime.now();

        // Filter to available seats only.
        List<Seat> availableSeats = new ArrayList<>();
        for (Seat seat : allSeats) {
            if (!seat.isBookedAt(now)) {
                availableSeats.add(seat);
            }
        }

        if (availableSeats.isEmpty()) {
            return null;
        }

        // Resolve preferences.
        int numberOfSeats = resolveNumberOfSeats(request);
        String experienceType = resolveExperienceType(request);
        Double maxBudget = resolveMaxBudget(request, show, userId);
        String preferredViewingArea = resolvePreferredViewingArea(request, userId);
        String preferredSeatCategory = resolvePreferredSeatCategory(request, userId);
        Boolean accessibilityNeeded = resolveAccessibilityNeeded(request, userId);
        Boolean allowAdjacent = resolveAllowAdjacent(request);
        Boolean allowSameRow = resolveAllowSameRow(request);
        Boolean allowNearby = resolveAllowNearby(request);

        // Generate candidate combinations.
        List<Candidate> candidates = generateCandidates(
                availableSeats, numberOfSeats, experienceType,
                allowAdjacent, allowSameRow, allowNearby,
                maxBudget, show.getTicketPrice());

        if (candidates.isEmpty()) {
            return null;
        }

        // Score and rank candidates.
        List<ScoredCandidate> scored = new ArrayList<>();
        for (Candidate candidate : candidates) {
            double score = scoreCandidate(
                    candidate, show, experienceType, preferredViewingArea,
                    preferredSeatCategory, accessibilityNeeded,
                    allowAdjacent, allowSameRow, allowNearby,
                    maxBudget);
            scored.add(new ScoredCandidate(candidate, score));
        }

        scored.sort(Comparator.comparingDouble((ScoredCandidate s) -> s.score).reversed()
                .thenComparingDouble(s -> s.candidate.totalPrice));

        ScoredCandidate best = scored.get(0);

        // Build explanation.
        String explanation = buildExplanation(
                best, experienceType, preferredViewingArea,
                preferredSeatCategory, accessibilityNeeded,
                allowAdjacent, allowSameRow, allowNearby, maxBudget);

        // Collect matching preferences.
        List<String> matchingPreferences = new ArrayList<>();
        if (maxBudget != null) {
            matchingPreferences.add("Budget constraint: " + maxBudget);
        }

        // Limitations.
        List<String> limitations = new ArrayList<>();
        limitations.add("Seat layout is estimated (10 columns per row); may not match physical auditorium");
        limitations.add("No acoustic, legroom, or comfort data available");
        limitations.add("Recommendation is advisory; seat availability revalidated before booking");
        if (preferredViewingArea != null) {
            limitations.add("Viewing-area preference was not applied because auditorium geometry is estimated");
        }
        if (preferredSeatCategory != null) {
            limitations.add("Seat-category preference was not applied because this auditorium has no category metadata");
        }
        if (Boolean.TRUE.equals(accessibilityNeeded)) {
            limitations.add("Accessibility preference was not applied because this auditorium has no accessibility-seat metadata");
        }

        // Availability version (seat count + show id as a simple freshness indicator).
        String availabilityVersion = showId + ":" + availableSeats.size();

        List<RecommendedSeat> recommendedSeats = new ArrayList<>();
        for (Seat seat : best.candidate.seats) {
            SeatPosition pos = parseSeatPosition(seat.getSeatNumber());
            recommendedSeats.add(new RecommendedSeat(
                    seat.getId(),
                    seat.getSeatNumber(),
                    pos.label(),
                    pos.rowLabel(),
                    pos.columnNumber(),
                    show.getTicketPrice(),
                    "STANDARD"
            ));
        }

        return new SeatRecommendationResponse(
                experienceType,
                best.score,
                recommendedSeats,
                best.candidate.totalPrice,
                "INR",
                explanation,
                matchingPreferences,
                limitations,
                availabilityVersion
        );
    }

    // ====================================================================
    // Preference resolution
    // ====================================================================

    private int resolveNumberOfSeats(SeatRecommendationRequest request) {
        if (request != null && request.getNumberOfSeats() != null
                && request.getNumberOfSeats() > 0) {
            if (request.getNumberOfSeats() > MAX_SEATS_PER_BOOKING) {
                throw new IllegalArgumentException("A maximum of 5 seats can be recommended");
            }
            return request.getNumberOfSeats();
        }
        return 2; // sensible default
    }

    private String resolveExperienceType(SeatRecommendationRequest request) {
        if (request != null && request.getExperienceType() != null
                && !request.getExperienceType().isBlank()) {
            return request.getExperienceType().trim().toUpperCase();
        }
        return "BEST_OVERVIEW";
    }

    private Double resolveMaxBudget(
            SeatRecommendationRequest request, Show show, Long userId) {

        if (request != null && request.getMaxBudget() != null) {
            return request.getMaxBudget();
        }

        // Fall back to saved user preference.
        if (userId != null) {
            Optional<UserSeatPreference> stored =
                    preferenceRepository.findByUserId(userId);
            if (stored.isPresent() && stored.get().getBudgetPreference() != null) {
                return stored.get().getBudgetPreference();
            }
        }

        return null; // no budget constraint
    }

    private String resolvePreferredViewingArea(
            SeatRecommendationRequest request, Long userId) {

        if (request != null && request.getPreferredViewingArea() != null
                && !request.getPreferredViewingArea().isBlank()) {
            return request.getPreferredViewingArea().trim().toUpperCase();
        }

        if (userId != null) {
            Optional<UserSeatPreference> stored =
                    preferenceRepository.findByUserId(userId);
            if (stored.isPresent() && stored.get().getPreferredViewingArea() != null) {
                return stored.get().getPreferredViewingArea();
            }
        }

        return null;
    }

    private String resolvePreferredSeatCategory(
            SeatRecommendationRequest request, Long userId) {

        if (request != null && request.getPreferredSeatCategory() != null
                && !request.getPreferredSeatCategory().isBlank()) {
            return request.getPreferredSeatCategory().trim().toUpperCase();
        }

        if (userId != null) {
            Optional<UserSeatPreference> stored =
                    preferenceRepository.findByUserId(userId);
            if (stored.isPresent() && stored.get().getPreferredSeatCategory() != null) {
                return stored.get().getPreferredSeatCategory();
            }
        }

        return null;
    }

    private Boolean resolveAccessibilityNeeded(
            SeatRecommendationRequest request, Long userId) {

        if (request != null && request.getAccessibilityNeeded() != null) {
            return request.getAccessibilityNeeded();
        }

        if (userId != null) {
            Optional<UserSeatPreference> stored =
                    preferenceRepository.findByUserId(userId);
            if (stored.isPresent() && stored.get().getAccessibilityNeeded() != null) {
                return stored.get().getAccessibilityNeeded();
            }
        }

        return false;
    }

    private Boolean resolveAllowAdjacent(SeatRecommendationRequest request) {
        // Group requests default to adjacent seating when the option is
        // unspecified. An explicit false value remains respected.
        return request == null || request.getAllowAdjacent() == null
                || request.getAllowAdjacent();
    }

    private Boolean resolveAllowSameRow(SeatRecommendationRequest request) {
        return request != null && request.getAllowSameRow() != null
                && request.getAllowSameRow();
    }

    private Boolean resolveAllowNearby(SeatRecommendationRequest request) {
        return request != null && request.getAllowNearby() != null
                && request.getAllowNearby();
    }

    // ====================================================================
    // Candidate generation
    // ====================================================================

    private List<Candidate> generateCandidates(
            List<Seat> availableSeats,
            int numberOfSeats,
            String experienceType,
            boolean allowAdjacent,
            boolean allowSameRow,
            boolean allowNearby,
            Double maxBudget,
            Double ticketPrice) {

        List<Candidate> candidates = new ArrayList<>();

        // Group seats by row for adjacency generation.
        Map<String, List<Seat>> seatsByRow = new TreeMap<>();
        for (Seat seat : availableSeats) {
            SeatPosition pos = parseSeatPosition(seat.getSeatNumber());
            seatsByRow.computeIfAbsent(pos.rowLabel(), k -> new ArrayList<>()).add(seat);
        }

        // Sort seats within each row by column number.
        for (List<Seat> rowSeats : seatsByRow.values()) {
            rowSeats.sort(Comparator.comparingInt(
                    s -> parseSeatPosition(s.getSeatNumber()).columnNumber()));
        }

        // Generate candidates based on experience type and preferences.
        if (allowAdjacent) {
            // Row-based candidates: adjacent seats in the same row.
            for (Map.Entry<String, List<Seat>> entry : seatsByRow.entrySet()) {
                List<Seat> rowSeats = entry.getValue();
                for (int i = 0; i <= rowSeats.size() - numberOfSeats; i++) {
                    List<Seat> combo = rowSeats.subList(i, i + numberOfSeats);
                    // Verify all seats are adjacent (consecutive column numbers).
                    boolean adjacent = true;
                    for (int j = 1; j < combo.size(); j++) {
                        int prevCol = parseSeatPosition(combo.get(j - 1).getSeatNumber()).columnNumber();
                        int currCol = parseSeatPosition(combo.get(j).getSeatNumber()).columnNumber();
                        if (currCol != prevCol + 1) {
                            adjacent = false;
                            break;
                        }
                    }
                    if (adjacent) {
                        double totalPrice = ticketPrice * numberOfSeats;
                        if (maxBudget == null || totalPrice <= maxBudget) {
                            candidates.add(new Candidate(combo, totalPrice));
                        }
                    }
                }
            }
        }

        // Same-row candidates may contain gaps, but never span rows.
        if (!allowAdjacent && allowSameRow) {
            for (List<Seat> rowSeats : seatsByRow.values()) {
                if (rowSeats.size() >= numberOfSeats) {
                    List<Seat> combo = rowSeats.subList(0, numberOfSeats);
                    double totalPrice = ticketPrice * numberOfSeats;
                    if (maxBudget == null || totalPrice <= maxBudget) {
                        candidates.add(new Candidate(combo, totalPrice));
                    }
                }
            }
        }

        // Nearby means one row with a span no greater than group size plus two seats.
        if (!allowAdjacent && !allowSameRow && allowNearby && candidates.size() < 10) {
            for (Map.Entry<String, List<Seat>> entry : seatsByRow.entrySet()) {
                List<Seat> rowSeats = entry.getValue();
                if (rowSeats.size() >= numberOfSeats) {
                    List<Seat> combo = rowSeats.subList(0, numberOfSeats);
                    int span = parseSeatPosition(combo.get(combo.size() - 1).getSeatNumber()).columnNumber()
                            - parseSeatPosition(combo.get(0).getSeatNumber()).columnNumber() + 1;
                    if (span > numberOfSeats + 2) continue;
                    double totalPrice = ticketPrice * numberOfSeats;
                    if (maxBudget == null || totalPrice <= maxBudget) {
                        // Avoid duplicates with adjacent candidates.
                        if (!candidatesContainsSeats(candidates, combo)) {
                            candidates.add(new Candidate(combo, totalPrice));
                        }
                    }
                }
            }
        }

        // Fallback: any available seats (best available mode).
        if (candidates.isEmpty() && !allowAdjacent && !allowSameRow && !allowNearby
                && availableSeats.size() >= numberOfSeats) {
            List<Seat> combo = availableSeats.subList(0, numberOfSeats);
            double totalPrice = ticketPrice * numberOfSeats;
            if (maxBudget == null || totalPrice <= maxBudget) {
                candidates.add(new Candidate(combo, totalPrice));
            }
        }

        // Limit candidate count for performance.
        if (candidates.size() > 100) {
            candidates = candidates.subList(0, 100);
        }

        return candidates;
    }

    private boolean candidatesContainsSeats(List<Candidate> candidates, List<Seat> combo) {
        Set<Long> comboIds = new HashSet<>();
        for (Seat seat : combo) {
            comboIds.add(seat.getId());
        }
        for (Candidate candidate : candidates) {
            Set<Long> candIds = new HashSet<>();
            for (Seat seat : candidate.seats) {
                candIds.add(seat.getId());
            }
            if (candIds.equals(comboIds)) {
                return true;
            }
        }
        return false;
    }

    // ====================================================================
    // Scoring
    // ====================================================================

    private double scoreCandidate(
            Candidate candidate,
            Show show,
            String experienceType,
            String preferredViewingArea,
            String preferredSeatCategory,
            Boolean accessibilityNeeded,
            boolean allowAdjacent,
            boolean allowSameRow,
            boolean allowNearby,
            Double maxBudget) {

        List<Seat> seats = candidate.seats;
        int seatCount = seats.size();

        // Horizontal position score (0.0-1.0): center-preference.
        double horizontalScore = scoreHorizontal(seats);

        // Screen distance score (0.0-1.0): middle-row preference.
        double distanceScore = scoreDistance(seats);

        // Group adjacency score (0.0-1.0).
        double groupScore = scoreGroup(seats);

        // Budget fit score (0.0-1.0): hard filter applied in generation.
        double budgetScore = 1.0;

        // Availability score: all seats are available (filtered earlier).
        double availabilityScore = 1.0;

        // Apply experience-type weighting adjustments.
        double hWeight = W_HORIZONTAL;
        double dWeight = W_DISTANCE;
        double gWeight = W_GROUP;

        switch (experienceType) {
            case "BEST_VIEWING_ANGLE" -> {
                hWeight = 0.50;
                dWeight = 0.20;
                gWeight = 0.10;
            }
            case "BEST_BUDGET" -> {
                hWeight = 0.20;
                dWeight = 0.15;
                gWeight = 0.15;
            }
            case "BEST_COMFORT" -> {
                hWeight = 0.25;
                dWeight = 0.30;
                gWeight = 0.15;
            }
            case "BEST_FOR_GROUPS" -> {
                hWeight = 0.20;
                dWeight = 0.20;
                gWeight = 0.40;
            }
            case "BEST_AVAILABLE" -> {
                hWeight = 0.10;
                dWeight = 0.10;
                gWeight = 0.10;
            }
            default -> {
                // BEST_OVERVIEW uses default weights.
            }
        }

        // Normalize weights so they sum to 1.0 (availability is always 1.0).
        double totalWeight = hWeight + dWeight + gWeight + W_BUDGET + W_AVAILABILITY;
        hWeight /= totalWeight;
        dWeight /= totalWeight;
        gWeight /= totalWeight;

        double score = (hWeight * horizontalScore)
                + (dWeight * distanceScore)
                + (gWeight * groupScore)
                + (W_BUDGET / totalWeight * budgetScore)
                + (W_AVAILABILITY / totalWeight * availabilityScore);

        return Math.min(100.0, Math.max(0.0, score * 100.0));
    }

    private double scoreHorizontal(List<Seat> seats) {
        if (seats.isEmpty()) {
            return 0.0;
        }

        // Calculate average column position relative to row center.
        double totalCenteredness = 0.0;
        for (Seat seat : seats) {
            SeatPosition pos = parseSeatPosition(seat.getSeatNumber());
            // Column position relative to center (column 5.5 for 10-column layout).
            double distanceFromCenter = Math.abs(pos.columnNumber() - 5.5);
            // Centeredness: 1.0 at center, 0.0 at edges.
            double centeredness = 1.0 - (distanceFromCenter / 4.5);
            totalCenteredness += Math.max(0.0, centeredness);
        }

        return totalCenteredness / seats.size();
    }

    private double scoreDistance(List<Seat> seats) {
        if (seats.isEmpty()) {
            return 0.0;
        }

        // Middle rows are preferred (not too close, not too far).
        // Row labels A-J map to row indices 0-9. Middle rows are D-E (indices 3-4).
        double totalDistanceScore = 0.0;
        for (Seat seat : seats) {
            SeatPosition pos = parseSeatPosition(seat.getSeatNumber());
            int rowIndex = pos.rowLabel().charAt(0) - 'A';
            // Distance from middle rows (3.5 for 10-row layout).
            double distanceFromMiddle = Math.abs(rowIndex - 3.5);
            double distanceScore = 1.0 - (distanceFromMiddle / 4.5);
            totalDistanceScore += Math.max(0.0, distanceScore);
        }

        return totalDistanceScore / seats.size();
    }

    private double scoreGroup(List<Seat> seats) {
        if (seats.size() <= 1) {
            return 1.0;
        }

        // Check if all seats are adjacent in the same row.
        List<SeatPosition> positions = new ArrayList<>();
        for (Seat seat : seats) {
            positions.add(parseSeatPosition(seat.getSeatNumber()));
        }

        positions.sort(Comparator.comparing(SeatPosition::rowLabel)
                .thenComparingInt(SeatPosition::columnNumber));

        boolean sameRow = true;
        boolean adjacent = true;
        String firstRow = positions.get(0).rowLabel();
        for (int i = 1; i < positions.size(); i++) {
            if (!positions.get(i).rowLabel().equals(firstRow)) {
                sameRow = false;
            }
            int prevCol = positions.get(i - 1).columnNumber();
            int currCol = positions.get(i).columnNumber();
            if (currCol != prevCol + 1) {
                adjacent = false;
            }
        }

        if (adjacent && sameRow) {
            return 1.0;
        }

        if (sameRow) {
            // Same row but not adjacent - partial credit.
            int totalSpan = positions.get(positions.size() - 1).columnNumber()
                    - positions.get(0).columnNumber() + 1;
            int gapCount = totalSpan - positions.size();
            return Math.max(0.0, 1.0 - (gapCount * 0.2));
        }

        // Different rows - lower credit.
        return 0.3;
    }

    // ====================================================================
    // Explanation
    // ====================================================================

    private String buildExplanation(
            ScoredCandidate best,
            String experienceType,
            String preferredViewingArea,
            String preferredSeatCategory,
            Boolean accessibilityNeeded,
            boolean allowAdjacent,
            boolean allowSameRow,
            boolean allowNearby,
            Double maxBudget) {

        List<Seat> seats = best.candidate.seats;
        int seatCount = seats.size();
        double totalPrice = best.candidate.totalPrice;

        StringBuilder sb = new StringBuilder();

        switch (experienceType) {
            case "BEST_VIEWING_ANGLE" ->
                    sb.append("These seats offer a favorable horizontal viewing angle relative to the screen center. ");
            case "BEST_BUDGET" ->
                    sb.append("These seats fit within your specified budget of ").append(maxBudget).append(". ");
            case "BEST_COMFORT" ->
                    sb.append("No comfort metadata is available; these seats are ranked by layout estimate only. ");
            case "BEST_FOR_GROUPS" ->
                    sb.append("These seats keep your group together. ");
            case "BEST_AVAILABLE" ->
                    sb.append("These are the best available seats for your group size. ");
            default ->
                    sb.append("These seats provide a balanced viewing experience. ");
        }

        sb.append("Total price: ").append(totalPrice).append(" INR for ")
                .append(seatCount).append(" seat").append(seatCount != 1 ? "s" : "").append(". ");

        // Adjacency detail.
        List<SeatPosition> positions = new ArrayList<>();
        for (Seat seat : seats) {
            positions.add(parseSeatPosition(seat.getSeatNumber()));
        }
        positions.sort(Comparator.comparing(SeatPosition::rowLabel)
                .thenComparingInt(SeatPosition::columnNumber));

        boolean sameRow = true;
        String firstRow = positions.get(0).rowLabel();
        for (int i = 1; i < positions.size(); i++) {
            if (!positions.get(i).rowLabel().equals(firstRow)) {
                sameRow = false;
                break;
            }
        }

        if (sameRow && seats.size() > 1) {
            int firstCol = positions.get(0).columnNumber();
            int lastCol = positions.get(positions.size() - 1).columnNumber();
            sb.append("All seats are in row ").append(firstRow)
                    .append(", columns ").append(firstCol).append(" to ").append(lastCol).append(". ");
        } else if (seats.size() > 1) {
            sb.append("Seats are spread across multiple rows. ");
        }

        // Limitation disclosure.
        sb.append("Note: Seat layout is estimated (10 columns per row) and may not match the physical auditorium.");

        return sb.toString();
    }

    // ====================================================================
    // User preferences
    // ====================================================================

    @Transactional
    public UserSeatPreferenceView savePreferences(Long userId, UserSeatPreferenceRequest request) {
        if (userId == null) {
            throw new IllegalArgumentException("Authentication is required");
        }

        UserSeatPreference stored = preferenceRepository.findByUserId(userId)
                .orElseGet(() -> {
                    UserSeatPreference created = new UserSeatPreference();
                    created.setUserId(userId);
                    created.setCreatedAt(LocalDateTime.now(clock));
                    return created;
                });

        stored.setPreferredViewingArea(request.getPreferredViewingArea());
        stored.setPreferredSeatCategory(request.getPreferredSeatCategory());
        stored.setBudgetPreference(request.getBudgetPreference());
        stored.setGroupSeatingPreference(request.getGroupSeatingPreference() != null
                ? request.getGroupSeatingPreference() : false);
        stored.setAccessibilityNeeded(request.getAccessibilityNeeded() != null
                ? request.getAccessibilityNeeded() : false);
        stored.setUpdatedAt(LocalDateTime.now(clock));

        preferenceRepository.save(stored);

        return toView(stored);
    }

    @Transactional(readOnly = true)
    public UserSeatPreferenceView getPreferences(Long userId) {
        if (userId == null) {
            return new UserSeatPreferenceView(null, null, null, false, false);
        }

        return preferenceRepository.findByUserId(userId)
                .map(this::toView)
                .orElseGet(() -> new UserSeatPreferenceView(null, null, null, false, false));
    }

    private UserSeatPreferenceView toView(UserSeatPreference preference) {
        return new UserSeatPreferenceView(
                preference.getPreferredViewingArea(),
                preference.getPreferredSeatCategory(),
                preference.getBudgetPreference(),
                preference.getGroupSeatingPreference(),
                preference.getAccessibilityNeeded()
        );
    }

    // ====================================================================
    // Helper classes
    // ====================================================================

    private static class Candidate {
        final List<Seat> seats;
        final double totalPrice;

        Candidate(List<Seat> seats, double totalPrice) {
            this.seats = new ArrayList<>(seats);
            this.totalPrice = totalPrice;
        }
    }

    private static class ScoredCandidate {
        final Candidate candidate;
        final double score;

        ScoredCandidate(Candidate candidate, double score) {
            this.candidate = candidate;
            this.score = score;
        }
    }

    /**
     * Parses a seat number like "S77" into row and column position.
     *
     * <p>Uses the same 10-column estimate as the frontend {@code seatLabels.js}:
     * row = (N-1) / 10, column = (N-1) % 10 + 1.</p>
     *
     * <p>This is an estimate and may not match the physical auditorium.</p>
     */
    private static SeatPosition parseSeatPosition(String seatNumber) {
        if (seatNumber == null || seatNumber.isBlank()) {
            return new SeatPosition("?", 0, "?");
        }

        String value = seatNumber.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^[Ss](\\d+)$").matcher(value);

        if (!m.matches()) {
            return new SeatPosition("?", 0, value);
        }

        int number = Integer.parseInt(m.group(1));
        int rowIndex = (number - 1) / 10;
        int column = (number - 1) % 10 + 1;
        String rowLabel = String.valueOf((char) (65 + rowIndex));
        String label = rowLabel + column;

        return new SeatPosition(rowLabel, column, label);
    }

    private record SeatPosition(String rowLabel, int columnNumber, String label) {}
}
