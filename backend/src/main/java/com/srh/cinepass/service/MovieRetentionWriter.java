package com.srh.cinepass.service;

import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.RetainedMovieSnapshot;
import com.srh.cinepass.entity.RetiredMovie;
import com.srh.cinepass.repository.MovieRepository;
import com.srh.cinepass.repository.RetainedMovieSnapshotRepository;
import com.srh.cinepass.repository.RetiredMovieRepository;
import com.srh.cinepass.repository.ShowRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Transactional persistence for permanent movie retention.
 *
 * <p>One movie is handled in its own short transaction. The immutable snapshot
 * and the TMDB tombstone are written <em>before</em> the live row is removed, so a failure leaves the catalogue untouched and a deleted movie can never be recreated by the next catalogue sync.</p>
 *
 * <p>The writer refuses to delete a movie while any live show still references it. Bookings, tickets, payments, refunds, rewards and admission history are never touched.</p>
 */
@Service
public class MovieRetentionWriter {

    private static final Logger log =
            LoggerFactory.getLogger(MovieRetentionWriter.class);

    private final MovieRepository movieRepository;
    private final ShowRepository showRepository;
    private final RetainedMovieSnapshotRepository snapshotRepository;
    private final RetiredMovieRepository retiredMovieRepository;

    public MovieRetentionWriter(
            MovieRepository movieRepository,
            ShowRepository showRepository,
            RetainedMovieSnapshotRepository snapshotRepository,
            RetiredMovieRepository retiredMovieRepository) {

        this.movieRepository = movieRepository;
        this.showRepository = showRepository;
        this.snapshotRepository = snapshotRepository;
        this.retiredMovieRepository = retiredMovieRepository;
    }

    /**
     * Snapshots the movie for permanent retention, writing its TMDB tombstone
     * before the live row is removed. Idempotent: returns existing snapshot
     * if one already exists for this movie.
     *
     * @param movieId the movie to snapshot
     * @param finishedAt the retention window end time
     * @return the retained movie snapshot, or null if one already existed
     */
    @Transactional
    public RetainedMovieSnapshot ensureSnapshot(Long movieId, LocalDateTime finishedAt) {
        Optional<RetainedMovieSnapshot> existing = snapshotRepository.findByMovieId(movieId);
        if (existing.isPresent()) {
            return existing.get();
        }
        Movie movie = movieRepository.findById(movieId).orElse(null);
        if (movie == null) {
            return null;
        }
        RetainedMovieSnapshot snapshot = new RetainedMovieSnapshot();
        snapshot.setMovieId(movieId);
        snapshot.setTmdbId(movie.getTmdbId());
        snapshot.setSnapshotCreatedAt(finishedAt);
        snapshot.setTitle(movie.getTitle());
        snapshot.setDescription(movie.getDescription());
        snapshot.setPosterUrl(movie.getPosterUrl());
        snapshot.setBackdropUrl(movie.getBackdropUrl());
        snapshot.setReleaseDate(movie.getReleaseDate());
        snapshot.setIndiaTheatricalReleaseDate(movie.getIndiaTheatricalReleaseDate());
        snapshot.setRating(movie.getRating());
        snapshot.setDuration(movie.getDuration());
        snapshot.setLanguage(movie.getLanguage());
        snapshot.setGenre(movie.getGenre());
        snapshot.setTrailerKey(movie.getTrailerKey());
        snapshot.setCastJson(movie.getCastJson());
        snapshot.setArchivedAt(movie.getArchivedAt());
        return snapshotRepository.saveAndFlush(snapshot);
    }

    /**
     * Snapshots the movie, writes its permanent TMDB tombstone and deletes the
     * live catalogue row.
     *
     * @return {@code true} when the movie was removed, {@code false} when it
     *         no longer exists or still has live shows
     */
    @Transactional
    @CacheEvict(value = {"movies", "movie-details", "showtimes"}, allEntries = true)
    public boolean snapshotAndDelete(Long movieId, LocalDateTime now) {

        Movie movie = movieRepository.findById(movieId).orElse(null);

        if (movie == null) {
            return false;
        }

        // Defence in depth: never remove a movie that is still on a screen.
        if (showRepository.existsByMovieId(movieId)) {
            log.info("Movie retention skipped {}: live show still exists", movieId);
            return false;
        }

        RetainedMovieSnapshot snapshot = snapshotRepository.findByMovieId(movieId)
                .orElseGet(() -> {
                    RetainedMovieSnapshot created = new RetainedMovieSnapshot();
                    created.setMovieId(movieId);
                    created.setSnapshotCreatedAt(now);
                    return created;
                });

        snapshot.setTmdbId(movie.getTmdbId());
        snapshot.setTitle(movie.getTitle());
        snapshot.setDescription(movie.getDescription());
        snapshot.setPosterUrl(movie.getPosterUrl());
        snapshot.setBackdropUrl(movie.getBackdropUrl());
        snapshot.setReleaseDate(movie.getReleaseDate());
        snapshot.setIndiaTheatricalReleaseDate(movie.getIndiaTheatricalReleaseDate());
        snapshot.setRating(movie.getRating());
        snapshot.setDuration(movie.getDuration());
        snapshot.setLanguage(movie.getLanguage());
        snapshot.setGenre(movie.getGenre());
        snapshot.setTrailerKey(movie.getTrailerKey());
        snapshot.setCastJson(movie.getCastJson());
        snapshot.setArchivedAt(movie.getArchivedAt());
        snapshotRepository.saveAndFlush(snapshot);

        if (movie.getTmdbId() != null
                && !retiredMovieRepository.existsById(movie.getTmdbId())) {
            retiredMovieRepository.saveAndFlush(new RetiredMovie(
                    movie.getTmdbId(),
                    movie.getTitle(),
                    movie.getIndiaTheatricalReleaseDate() == null
                            ? movie.getReleaseDate()
                            : movie.getIndiaTheatricalReleaseDate(),
                    now));
        }

        movieRepository.delete(movie);
        movieRepository.flush();

        log.info("Permanently removed movie {} ({})", movieId, snapshot.getTitle());
        return true;
    }
}