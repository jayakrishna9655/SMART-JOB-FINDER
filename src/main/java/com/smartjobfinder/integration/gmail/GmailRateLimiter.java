package com.smartjobfinder.integration.gmail;

import com.smartjobfinder.config.JobFinderProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongSupplier;

/**
 * One shared pace for every full Gmail message request in the app, whichever thread asks.
 * After a quota error it also holds a cooldown, during which no Gmail request is made.
 */
@Component
public class GmailRateLimiter {

    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    private static final Logger log = LoggerFactory.getLogger(GmailRateLimiter.class);
    static final long MAX_COOLDOWN_MS = 15 * 60 * 1000L;

    private final boolean enabled;
    private final long intervalMs;
    private final long minimumCooldownMs;
    private final LongSupplier clock;
    private final Sleeper sleeper;

    private long nextAllowedAt;
    private long cooldownUntil;
    private int consecutiveQuotaErrors;

    @Autowired
    public GmailRateLimiter(JobFinderProperties properties) {
        this(properties.getGmail().getRateLimit(), System::currentTimeMillis, Thread::sleep);
    }

    GmailRateLimiter(JobFinderProperties.Gmail.RateLimit settings, LongSupplier clock, Sleeper sleeper) {
        this.enabled = settings.isEnabled();
        // The stricter of the two settings wins: 50 per minute is one every 1200 ms
        long perMinuteInterval = settings.getMaxMessagesPerMinute() > 0
                ? (long) Math.ceil(60_000.0 / settings.getMaxMessagesPerMinute()) : 0;
        this.intervalMs = Math.max(settings.getMinimumIntervalMs(), perMinuteInterval);
        this.minimumCooldownMs = Math.max(60_000L, settings.getCooldownSeconds() * 1000L);
        this.clock = clock;
        this.sleeper = sleeper;
    }

    public long getIntervalMs() {
        return enabled ? intervalMs : 0;
    }

    /** Throws when a quota cooldown is running, so callers stop instead of waiting for minutes. */
    public synchronized void checkNotCoolingDown() {
        long now = clock.getAsLong();
        if (cooldownUntil > now) {
            throw new GmailQuotaException("Gmail quota cooldown is running until " + Instant.ofEpochMilli(cooldownUntil),
                    Instant.ofEpochMilli(cooldownUntil), null);
        }
    }

    /** Waits until the next full message request is allowed. Held while waiting, so callers queue one by one. */
    public synchronized void acquire() throws InterruptedException {
        checkNotCoolingDown();
        if (!enabled) {
            return;
        }
        long wait = nextAllowedAt - clock.getAsLong();
        if (wait > 0) {
            sleeper.sleep(wait);
        }
        nextAllowedAt = clock.getAsLong() + intervalMs;
    }

    /**
     * Starts a cooldown: at least 60 seconds or the server's Retry-After, doubling for each quota error in a row
     * (at most 15 minutes), plus up to 20% random jitter.
     */
    public synchronized Instant recordQuotaError(long retryAfterMs) {
        consecutiveQuotaErrors++;
        long backoff = Math.min(MAX_COOLDOWN_MS, minimumCooldownMs << Math.min(consecutiveQuotaErrors - 1, 4));
        long base = Math.max(backoff, retryAfterMs);
        long jitter = (long) (base * 0.2 * ThreadLocalRandom.current().nextDouble());
        cooldownUntil = clock.getAsLong() + base + jitter;
        log.warn("Gmail quota reached ({} in a row). No Gmail requests until {}.", consecutiveQuotaErrors, Instant.ofEpochMilli(cooldownUntil));
        return Instant.ofEpochMilli(cooldownUntil);
    }

    public synchronized void recordSuccess() {
        consecutiveQuotaErrors = 0;
    }
}
