package ru.habr.hibernate.example.scheduler;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HabrSyncSchedulerTest {

    @Test
    void runsTaskMoreThanOnceAtFixedDelay() throws InterruptedException {
        CountDownLatch runs = new CountDownLatch(3);
        AtomicInteger counter = new AtomicInteger();
        var executor = Executors.newSingleThreadScheduledExecutor();

        try (var scheduler = new HabrSyncScheduler(
                executor,
                () -> {
                    counter.incrementAndGet();
                    runs.countDown();
                },
                Duration.ZERO,
                Duration.ofMillis(30)
        )) {
            scheduler.start();
            assertTrue(runs.await(2, TimeUnit.SECONDS));
        }

        assertTrue(counter.get() >= 3);
    }

    @Test
    void continuesSchedulingAfterTaskThrows() throws InterruptedException {
        CountDownLatch successfulRuns = new CountDownLatch(2);
        AtomicInteger attempts = new AtomicInteger();
        var executor = Executors.newSingleThreadScheduledExecutor();

        try (var scheduler = new HabrSyncScheduler(
                executor,
                () -> {
                    int attempt = attempts.incrementAndGet();
                    if (attempt == 1) {
                        throw new IllegalStateException("Expected test failure");
                    }
                    successfulRuns.countDown();
                },
                Duration.ZERO,
                Duration.ofMillis(30)
        )) {
            scheduler.start();
            assertTrue(successfulRuns.await(2, TimeUnit.SECONDS));
        }

        assertTrue(attempts.get() >= 3);
    }
    @Test
    void rejectsStartingTwice() {
        var executor = Executors.newSingleThreadScheduledExecutor();
        try (var scheduler = new HabrSyncScheduler(
                executor, () -> { }, Duration.ZERO, Duration.ofSeconds(1)
        )) {
            scheduler.start();
            assertThrows(IllegalStateException.class, scheduler::start);
        }
    }

    @Test
    void closeBeforeStartIsSafeAndPreventsLaterStart() {
        var executor = Executors.newSingleThreadScheduledExecutor();
        var scheduler = new HabrSyncScheduler(
                executor, () -> { }, Duration.ZERO, Duration.ofMillis(20)
        );

        scheduler.close();
        scheduler.close();

        assertThrows(IllegalStateException.class, scheduler::start);
    }

    @Test
    void rejectsInvalidDelays() {
        var executor = Executors.newSingleThreadScheduledExecutor();
        try {
            assertThrows(IllegalArgumentException.class, () -> new HabrSyncScheduler(
                    executor, () -> { }, Duration.ofMillis(-1), Duration.ofSeconds(1)
            ));
            assertThrows(IllegalArgumentException.class, () -> new HabrSyncScheduler(
                    executor, () -> { }, Duration.ZERO, Duration.ZERO
            ));
            assertThrows(IllegalArgumentException.class, () -> new HabrSyncScheduler(
                    executor, () -> { }, Duration.ZERO, Duration.ofNanos(1)
            ));
        } finally {
            executor.shutdownNow();
        }
    }

}
