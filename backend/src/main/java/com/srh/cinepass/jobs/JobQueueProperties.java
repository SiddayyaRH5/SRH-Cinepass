package com.srh.cinepass.jobs;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Tuning parameters for the bounded background job queue and dead-letter queue.
 */
@ConfigurationProperties(prefix = "app.jobs")
public class JobQueueProperties {

    private int workerThreads = 4;
    private int queueCapacity = 1000;
    private int maxAttempts = 3;
    private long baseBackoffMs = 1000L;
    private long maxBackoffMs = 60_000L;
    private int maxDeadLetters = 500;

    public int getWorkerThreads() {
        return workerThreads;
    }

    public void setWorkerThreads(int workerThreads) {
        this.workerThreads = Math.max(1, workerThreads);
    }

    public int getQueueCapacity() {
        return queueCapacity;
    }

    public void setQueueCapacity(int queueCapacity) {
        this.queueCapacity = Math.max(10, queueCapacity);
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(int maxAttempts) {
        this.maxAttempts = Math.max(1, maxAttempts);
    }

    public long getBaseBackoffMs() {
        return baseBackoffMs;
    }

    public void setBaseBackoffMs(long baseBackoffMs) {
        this.baseBackoffMs = Math.max(10L, baseBackoffMs);
    }

    public long getMaxBackoffMs() {
        return maxBackoffMs;
    }

    public void setMaxBackoffMs(long maxBackoffMs) {
        this.maxBackoffMs = Math.max(50L, maxBackoffMs);
    }

    public int getMaxDeadLetters() {
        return maxDeadLetters;
    }

    public void setMaxDeadLetters(int maxDeadLetters) {
        this.maxDeadLetters = Math.max(10, maxDeadLetters);
    }
}
