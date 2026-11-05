package com.smartjobfinder.integration.http;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 * When to ask a job board or Gmail again after a failure. Retries are bounded and back off exponentially.
 * A rate limit (HTTP 429) is retried only when the server says how long to wait and that wait is short;
 * otherwise the app stops asking until the next scan.
 */
public final class RetryPolicy {

    public static final int MAX_ATTEMPTS = 3;
    static final long BASE_DELAY_MS = 1_000;
    static final long MAX_BACKOFF_MS = 8_000;
    static final long MAX_RETRY_AFTER_MS = 30_000;

    /** Status to use for a request that got no answer at all, such as a timeout. */
    public static final int NO_RESPONSE = 0;

    private RetryPolicy() {
    }

    /**
     * @param attempt    the attempt that just failed, starting at 1
     * @param status     the HTTP status, or NO_RESPONSE
     * @param retryAfter the Retry-After header, or null
     * @return milliseconds to wait before the next attempt, or -1 to stop
     */
    public static long delayBeforeRetry(int attempt, int status, String retryAfter, Instant now) {
        if (attempt >= MAX_ATTEMPTS) {
            return -1;
        }
        long requested = parseRetryAfter(retryAfter, now);
        if (requested > MAX_RETRY_AFTER_MS) {
            return -1;
        }
        if (status == 429) {
            return requested; // -1 when the server gave no wait: do not keep asking a rate-limited server
        }
        if (status == NO_RESPONSE || status >= 500) {
            return requested >= 0 ? requested : Math.min(MAX_BACKOFF_MS, BASE_DELAY_MS << (attempt - 1));
        }
        return -1;
    }

    /** Seconds or an HTTP date, as milliseconds from now; -1 when absent or unreadable. */
    public static long parseRetryAfterMillis(String value, Instant now) {
        return parseRetryAfter(value, now);
    }

    static long parseRetryAfter(String value, Instant now) {
        if (value == null || value.isBlank()) {
            return -1;
        }
        String text = value.trim();
        if (text.matches("\\d{1,9}")) {
            return Long.parseLong(text) * 1000;
        }
        try {
            Instant at = ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            return Math.max(0, Duration.between(now, at).toMillis());
        } catch (Exception e) {
            return -1;
        }
    }
}
