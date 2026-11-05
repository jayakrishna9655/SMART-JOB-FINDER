package com.smartjobfinder.integration.gmail;

import com.smartjobfinder.config.JobFinderProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/** Uses a fake clock, so no test really waits. */
class GmailRateLimiterTest {

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final List<Long> sleeps = Collections.synchronizedList(new ArrayList<>());

    private GmailRateLimiter limiter(long intervalMs, int perMinute) {
        JobFinderProperties.Gmail.RateLimit settings = new JobFinderProperties.Gmail.RateLimit();
        settings.setMinimumIntervalMs(intervalMs);
        settings.setMaxMessagesPerMinute(perMinute);
        return new GmailRateLimiter(settings, now::get, millis -> {
            sleeps.add(millis);
            now.addAndGet(millis);
        });
    }

    @Test
    @DisplayName("Full message requests are spaced 1200 ms apart, about 50 a minute")
    void testDefaultInterval() throws Exception {
        GmailRateLimiter limiter = limiter(1200, 50);

        for (int i = 0; i < 50; i++) {
            limiter.acquire();
        }

        assertEquals(1200, limiter.getIntervalMs());
        assertEquals(49, sleeps.size());
        assertTrue(sleeps.stream().allMatch(ms -> ms == 1200));
        assertEquals(49 * 1200, now.get() - 1_000_000);
    }

    @Test
    @DisplayName("The stricter of the interval and the per-minute limit is used")
    void testStricterSettingWins() {
        assertEquals(2000, limiter(1200, 30).getIntervalMs());
        assertEquals(1500, limiter(1500, 50).getIntervalMs());
    }

    @Test
    @DisplayName("Requests from two threads still go one at a time at the same pace")
    void testSharedAcrossThreads() throws Exception {
        GmailRateLimiter limiter = limiter(1200, 50);
        List<Long> times = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch start = new CountDownLatch(1);
        Runnable worker = () -> {
            try {
                start.await();
                for (int i = 0; i < 5; i++) {
                    limiter.acquire();
                    times.add(now.get());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        Thread a = new Thread(worker);
        Thread b = new Thread(worker);
        a.start();
        b.start();
        start.countDown();
        a.join();
        b.join();

        List<Long> sorted = new ArrayList<>(times);
        Collections.sort(sorted);
        assertEquals(10, sorted.size());
        for (int i = 1; i < sorted.size(); i++) {
            assertTrue(sorted.get(i) - sorted.get(i - 1) >= 1200, "requests too close: " + sorted);
        }
    }

    @Test
    @DisplayName("A quota error starts a cooldown of at least 60 s that grows, with bounded jitter")
    void testCooldown() {
        GmailRateLimiter limiter = limiter(1200, 50);

        long first = limiter.recordQuotaError(0).toEpochMilli() - now.get();
        assertTrue(first >= 60_000 && first <= 72_000, "first cooldown " + first);
        assertThrows(GmailQuotaException.class, limiter::acquire);

        long second = limiter.recordQuotaError(0).toEpochMilli() - now.get();
        assertTrue(second >= 120_000 && second <= 144_000, "second cooldown " + second);

        for (int i = 0; i < 10; i++) {
            limiter.recordQuotaError(0);
        }
        long capped = limiter.recordQuotaError(0).toEpochMilli() - now.get();
        assertTrue(capped <= GmailRateLimiter.MAX_COOLDOWN_MS * 1.2, "capped cooldown " + capped);

        long retryAfter = limiter(1200, 50).recordQuotaError(300_000).toEpochMilli() - now.get();
        assertTrue(retryAfter >= 300_000, "Retry-After must be respected: " + retryAfter);
    }

    @Test
    @DisplayName("After the cooldown, requests are allowed again")
    void testCooldownEnds() throws Exception {
        GmailRateLimiter limiter = limiter(1200, 50);
        Instant until = limiter.recordQuotaError(0);

        now.set(until.toEpochMilli() + 1);
        limiter.acquire();
        limiter.recordSuccess();

        long next = limiter.recordQuotaError(0).toEpochMilli() - now.get();
        assertTrue(next < 72_001, "a success resets the growth: " + next);
    }
}
