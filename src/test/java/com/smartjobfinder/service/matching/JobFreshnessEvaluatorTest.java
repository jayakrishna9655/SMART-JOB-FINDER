package com.smartjobfinder.service.matching;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.GateCheckResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobFreshnessEvaluatorTest {

    private JobFreshnessEvaluator evaluator;
    private LocalDateTime scanTime;

    @BeforeEach
    void setUp() {
        JobFinderProperties properties = new JobFinderProperties();
        properties.getFreshness().setMaxAgeHours(24);
        evaluator = new JobFreshnessEvaluator(properties);
        scanTime = LocalDateTime.of(2026, 10, 30, 20, 0, 0); // 8:00 PM IST
    }

    @Test
    @DisplayName("23 hours 59 minutes old: eligible for further evaluation")
    void testEligibleWhen23h59mOld() {
        LocalDateTime postedAt = scanTime.minusHours(23).minusMinutes(59);
        GateCheckResult result = new GateCheckResult();

        evaluator.evaluateFreshness(postedAt, scanTime, result);

        assertTrue(result.isPassed(), "Should pass freshness gate when 23h 59m old");
        assertFalse(result.isRequiresManualReview());
    }

    @Test
    @DisplayName("Exactly 24 hours old: eligible for further evaluation")
    void testEligibleWhenExactly24hOld() {
        LocalDateTime postedAt = scanTime.minusHours(24);
        GateCheckResult result = new GateCheckResult();

        evaluator.evaluateFreshness(postedAt, scanTime, result);

        assertTrue(result.isPassed(), "Should pass freshness gate when exactly 24h old");
        assertFalse(result.isRequiresManualReview());
    }

    @Test
    @DisplayName("24 hours 1 minute old: rejected")
    void testRejectedWhen24h1mOld() {
        LocalDateTime postedAt = scanTime.minusHours(24).minusMinutes(1);
        GateCheckResult result = new GateCheckResult();

        evaluator.evaluateFreshness(postedAt, scanTime, result);

        assertFalse(result.isPassed(), "Should fail freshness gate when 24h 1m old");
        assertTrue(result.getFailureReasons().stream().anyMatch(r -> r.contains("exceeds the strict 24-hour freshness limit")));
    }

    @Test
    @DisplayName("Missing posting date: marked for manual review")
    void testMissingPostingDateNeedsManualReview() {
        GateCheckResult result = new GateCheckResult();

        evaluator.evaluateFreshness(null, scanTime, result);

        assertTrue(result.isRequiresManualReview(), "Should require manual review when posting date is missing");
        assertTrue(result.getManualReviewReasons().stream().anyMatch(r -> r.contains("Job posting date is missing")));
    }
}

