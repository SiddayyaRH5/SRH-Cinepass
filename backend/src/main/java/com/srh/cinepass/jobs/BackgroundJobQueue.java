package com.srh.cinepass.jobs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Bounded background job queue with exponential-backoff retries and a
 * dead-letter queue (DLQ) for slow non-critical work (email notifications,
 * catalogue sync triggers, ticket post-processing, analytics rollups).
 *
 * <p>Handlers register by job type. This in-process implementation requires no
 * external broker or schema migration; for multi-instance durable replay at
 * extreme scale, swap the backing transport to Redis Streams, RabbitMQ, or SQS
 * behind this same interface.</p>
 */
@Service
@EnableConfigurationProperties(JobQueueProperties.class)
public class BackgroundJobQueue implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(BackgroundJobQueue.class);

    private final JobQueueProperties properties;
    private final ThreadPoolExecutor workerPool;
    private final ScheduledExecutorService retryScheduler;
    private final Map<String, Consumer<AsyncJob>> handlers = new ConcurrentHashMap<>();
    private final Deque<DeadLetterEntry> deadLetters = new ConcurrentLinkedDeque<>();
    private final AtomicInteger deadLetterSize = new AtomicInteger();

    private final AtomicLong enqueuedCount = new AtomicLong();
    private final AtomicLong completedCount = new AtomicLong();
    private final AtomicLong retriedCount = new AtomicLong();
    private final AtomicLong deadLetteredCount = new AtomicLong();
    private final AtomicLong rejectedCount = new AtomicLong();

    public BackgroundJobQueue(JobQueueProperties properties) {
        this.properties = properties;
        AtomicInteger workerSeq = new AtomicInteger(1);
        this.workerPool = new ThreadPoolExecutor(
                properties.getWorkerThreads(),
                properties.getWorkerThreads(),
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(properties.getQueueCapacity()),
                runnable -> {
                    Thread t = new Thread(runnable, "cinepass-job-" + workerSeq.getAndIncrement());
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.AbortPolicy()
        );
        this.retryScheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread t = new Thread(runnable, "cinepass-job-retry");
            t.setDaemon(true);
            return t;
        });
    }

    public void registerHandler(String type, Consumer<AsyncJob> handler) {
        if (type == null || type.isBlank() || handler == null) {
            throw new IllegalArgumentException("Job type and handler are required");
        }
        handlers.put(type.trim(), handler);
    }

    public String enqueue(String type, Map<String, String> payload) {
        return enqueue(type, payload, properties.getMaxAttempts());
    }

    public String enqueue(String type, Map<String, String> payload, int maxAttempts) {
        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("Job type is required");
        }
        String id = UUID.randomUUID().toString();
        AsyncJob job = new AsyncJob(
                id,
                type.trim(),
                payload == null ? Map.of() : Map.copyOf(payload),
                1,
                Math.max(1, maxAttempts),
                Instant.now(),
                null
        );
        enqueuedCount.incrementAndGet();
        submit(job);
        return id;
    }

    private void submit(AsyncJob job) {
        try {
            workerPool.execute(() -> execute(job));
        } catch (RejectedExecutionException ex) {
            rejectedCount.incrementAndGet();
            moveToDeadLetter(job, "Queue capacity reached: " + properties.getQueueCapacity());
        }
    }

    private void execute(AsyncJob job) {
        Consumer<AsyncJob> handler = handlers.get(job.type());
        if (handler == null) {
            moveToDeadLetter(job, "No handler registered for job type: " + job.type());
            return;
        }
        try {
            handler.accept(job);
            completedCount.incrementAndGet();
        } catch (Exception ex) {
            String reason = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            if (job.attempt() < job.maxAttempts()) {
                long delayMs = computeBackoffMs(job.attempt());
                retriedCount.incrementAndGet();
                AsyncJob nextAttempt = new AsyncJob(
                        job.id(),
                        job.type(),
                        job.payload(),
                        job.attempt() + 1,
                        job.maxAttempts(),
                        job.createdAt(),
                        reason
                );
                log.warn("Retrying job {} (type={}, attempt={}/{}) in {} ms: {}",
                        job.id(), job.type(), nextAttempt.attempt(), job.maxAttempts(), delayMs, reason);
                retryScheduler.schedule(() -> submit(nextAttempt), delayMs, TimeUnit.MILLISECONDS);
            } else {
                moveToDeadLetter(job, reason);
            }
        }
    }

    private long computeBackoffMs(int attempt) {
        long base = properties.getBaseBackoffMs();
        long max = properties.getMaxBackoffMs();
        long shifted = base * (1L << Math.min(20, Math.max(0, attempt - 1)));
        return Math.min(max, Math.max(base, shifted));
    }

    private void moveToDeadLetter(AsyncJob job, String error) {
        DeadLetterEntry entry = new DeadLetterEntry(
                job.id(),
                job.type(),
                job.payload(),
                job.attempt(),
                error,
                job.createdAt(),
                Instant.now()
        );
        deadLetters.addLast(entry);
        deadLetteredCount.incrementAndGet();
        if (deadLetterSize.incrementAndGet() > properties.getMaxDeadLetters()) {
            if (deadLetters.pollFirst() != null) {
                deadLetterSize.decrementAndGet();
            }
        }
        log.error("Job {} (type={}) moved to dead-letter queue after {} attempt(s): {}",
                job.id(), job.type(), job.attempt(), error);
    }

    public List<DeadLetterEntry> getDeadLetters() {
        return new ArrayList<>(deadLetters);
    }

    public boolean replayDeadLetter(String jobId) {
        Optional<DeadLetterEntry> found = deadLetters.stream()
                .filter(entry -> entry.jobId().equals(jobId))
                .findFirst();
        if (found.isEmpty()) {
            return false;
        }
        DeadLetterEntry entry = found.get();
        if (deadLetters.remove(entry)) {
            deadLetterSize.decrementAndGet();
        }
        AsyncJob replayed = new AsyncJob(
                entry.jobId(),
                entry.type(),
                entry.payload(),
                1,
                properties.getMaxAttempts(),
                Instant.now(),
                null
        );
        enqueuedCount.incrementAndGet();
        submit(replayed);
        return true;
    }

    public Map<String, Object> stats() {
        return Map.of(
                "enqueued", enqueuedCount.get(),
                "completed", completedCount.get(),
                "retried", retriedCount.get(),
                "deadLettered", deadLetteredCount.get(),
                "rejected", rejectedCount.get(),
                "queued", workerPool.getQueue().size(),
                "activeWorkers", workerPool.getActiveCount(),
                "deadLetterSize", deadLetterSize.get()
        );
    }

    @Override
    public void destroy() {
        retryScheduler.shutdown();
        workerPool.shutdown();
        try {
            if (!workerPool.awaitTermination(10, TimeUnit.SECONDS)) {
                workerPool.shutdownNow();
            }
            if (!retryScheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                retryScheduler.shutdownNow();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            workerPool.shutdownNow();
            retryScheduler.shutdownNow();
        }
    }
}
