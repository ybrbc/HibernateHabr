package ru.habr.hibernate.example.scheduler;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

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
}
