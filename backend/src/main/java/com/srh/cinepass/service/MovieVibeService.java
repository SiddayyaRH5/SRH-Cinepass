package com.srh.cinepass.service;

import com.srh.cinepass.dto.MovieVibeDtos.*;
import com.srh.cinepass.entity.*;
import com.srh.cinepass.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class MovieVibeService {
    private static final List<String> VERDICTS = List.of("SKIP", "TIMEPASS", "GO_FOR_IT", "PERFECTION");
    private final MovieVibeVoteRepository voteRepository;
    private final MovieRepository movieRepository;
    private final MovieReviewService reviewService;
    private final ActionRateLimiter rateLimiter;

    public MovieVibeService(MovieVibeVoteRepository voteRepository, MovieRepository movieRepository,
            MovieReviewService reviewService, ActionRateLimiter rateLimiter) {
        this.voteRepository = voteRepository;
        this.movieRepository = movieRepository;
        this.reviewService = reviewService;
        this.rateLimiter = rateLimiter;
    }

    @Transactional(readOnly = true)
    public VibeSummary summary(Long movieId, User viewer) {
        requireMovie(movieId);
        List<VibeBreakdown> counts = VERDICTS.stream()
                .map(verdict -> new VibeBreakdown(verdict,
                        voteRepository.countByMovieIdAndVerdict(movieId, verdict), 0))
                .toList();
        long total = counts.stream().mapToLong(VibeBreakdown::votes).sum();
        List<VibeBreakdown> breakdown = counts.stream()
                .map(item -> new VibeBreakdown(item.verdict(), item.votes(),
                        total == 0 ? 0 : Math.round(item.votes() * 1000.0 / total) / 10.0))
                .toList();
        String mine = viewer == null || viewer.getId() == null ? null
                : voteRepository.findByMovieIdAndUserId(movieId, viewer.getId())
                    .map(MovieVibeVote::getVerdict).orElse(null);
        return new VibeSummary(movieId, total, breakdown, mine);
    }

    @Transactional
    public VibeSummary vote(Long movieId, VibeVoteRequest request, User user) {
        if (user == null || user.getId() == null)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to share your CinePass Vibe.");
        requireMovie(movieId);
        if (request == null || request.verdict() == null || request.verdict().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a CinePass Vibe verdict.");
        }
        String verdict = request.verdict().trim().toUpperCase(Locale.ROOT);
        if (!VERDICTS.contains(verdict))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid CinePass Vibe.");
        Booking booking = reviewService.requireEligibleBookingForVibe(movieId, request.bookingId(), user);
        // Only eligible, valid submissions consume the review-action rate limit.
        rateLimiter.checkReview(user.getId());
        Optional<MovieVibeVote> existing = voteRepository.findByMovieAndUserForUpdate(movieId, user.getId());
        MovieVibeVote vote = existing.orElseGet(MovieVibeVote::new);
        vote.setMovieId(movieId);
        vote.setUser(user);
        vote.setBooking(booking);
        vote.setVerdict(verdict);
        vote.setReviewText(request.reviewText() == null ? "" : request.reviewText().trim());
        try {
            voteRepository.saveAndFlush(vote);
        } catch (org.springframework.dao.DataIntegrityViolationException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Your CinePass Vibe was submitted from another session. Refresh and try again.");
        }
        return summary(movieId, user);
    }


    @Transactional(readOnly = true)
    public List<MyVibeReview> myReviews(User user) {
        if (user == null || user.getId() == null)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to view your reviews.");
        return voteRepository.findAllByUserIdOrderByUpdatedAtDesc(user.getId()).stream()
                .filter(vote -> vote.getReviewText() != null && !vote.getReviewText().isBlank())
                .map(vote -> new MyVibeReview(vote.getId(), vote.getMovieId(), vote.getVerdict(),
                        vote.getReviewText(), vote.getCreatedAt(), vote.getUpdatedAt()))
                .toList();
    }

    private void requireMovie(Long movieId) {
        if (movieId == null || !movieRepository.existsById(movieId))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Movie not found.");
    }
}