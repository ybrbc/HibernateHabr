package ru.habr.hibernate.example.scheduler;

import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Runs synchronization repeatedly and prevents one failed cycle from stopping future runs. */
@Slf4j
public class HabrSyncScheduler implements AutoCloseable {

    private final ScheduledExecutorService executor;
    private final Runnable task;
    private final Duration initialDelay;
    private final Duration delay;
    private final AtomicBoolean started = new AtomicBoolean();
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile ScheduledFuture<?> scheduledTask;

    public HabrSyncScheduler(
            ScheduledExecutorService executor,
            Runnable task,
            Duration initialDelay,
            Duration delay
    ) {
        this.executor = Objects.requireNonNull(executor, "executor must not be null");
        this.task = Objects.requireNonNull(task, "task must not be null");
        this.initialDelay = Objects.requireNonNull(initialDelay, "initialDelay must not be null");
        this.delay = Objects.requireNonNull(delay, "delay must not be null");

        if (initialDelay.isNegative() || delay.isZero() || delay.isNegative()) {
            throw new IllegalArgumentException("Delays must be non-negative and delay must be positive");
        }
        if (delay.toMillis() == 0) {
            throw new IllegalArgumentException("Delay must be at least one millisecond");
        }
    }

    public void start() {
        if (closed.get()) {
            throw new IllegalStateException("Scheduler is already closed");
        }
        if (!started.compareAndSet(false, true)) {
            throw new IllegalStateException("Scheduler has already been started");
        }

        try {
            scheduledTask = executor.scheduleWithFixedDelay(
                    this::runSafely,
                    initialDelay.toMillis(),
                    delay.toMillis(),
                    TimeUnit.MILLISECONDS
            );
            log.info("Habr synchronization scheduled with fixed delay {}", delay);
        } catch (RuntimeException exception) {
            started.set(false);
            throw exception;
        }
    }

    private void runSafely() {
        try {
            task.run();
        } catch (RuntimeException exception) {
            log.error("Scheduled synchronization cycle failed; the scheduler will continue", exception);
        }
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        if (scheduledTask != null) {
            scheduledTask.cancel(false);
        }
        executor.shutdown();

        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException exception) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
