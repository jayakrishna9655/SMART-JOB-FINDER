package com.smartjobfinder.service.matching;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.GateCheckResult;
import com.smartjobfinder.enums.PostedDateSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Component
public class JobFreshnessEvaluator {

    private static final Logger log = LoggerFactory.getLogger(JobFreshnessEvaluator.class);
    private static final ZoneId ZONE_KOLKATA = ZoneId.of("Asia/Kolkata");

    private final JobFinderProperties properties;

    public JobFreshnessEvaluator(JobFinderProperties properties) {
        this.properties = properties;
    }

    /** For a date the caller already knows was stated by the source. */
    public void evaluateFreshness(LocalDateTime postedAt, LocalDateTime evaluationTime, GateCheckResult result) {
        evaluateFreshness(postedAt, postedAt != null ? PostedDateSource.MANUAL : null, evaluationTime, result);
    }

    /**
     * Only a stated posting date counts. When the alert email arrived is never used, because an
     * email can arrive long after or soon after the job was posted.
     */
    public void evaluateFreshness(LocalDateTime postedAt, PostedDateSource source,
                                  LocalDateTime evaluationTime, GateCheckResult result) {
        if (postedAt == null) {
            result.addManualReviewReason("Job posting date is missing or undisclosed; cannot verify its age.");
            return;
        }
        if (source == null || !source.isVerified()) {
            result.addManualReviewReason("Job posting date was not stated by the job's source; check the real date.");
            return;
        }

        LocalDateTime scanTime = evaluationTime != null ? evaluationTime : LocalDateTime.now(ZONE_KOLKATA);
        Duration age = Duration.between(postedAt, scanTime);

        long maxAgeHours = properties.getFreshness().getMaxAgeHours();
        long hours = age.toHours();
        long minutes = age.toMinutesPart();

        if (age.isNegative()) {
            // Clock skew or future timestamp - treat as fresh
            log.debug("Job posted timestamp is slightly in future ({}), considering fresh.", postedAt);
            return;
        }

        // Freshness boundary: <= 24 hours (1440 minutes)
        if (age.toMinutes() > maxAgeHours * 60) {
            result.addFailureReason(String.format(
                    "Job posted %d hours, %d minutes ago (exceeds the strict %d-hour freshness limit).",
                    hours, minutes, maxAgeHours));
        } else {
            log.debug("Job is fresh: posted {} hours, {} minutes ago.", hours, minutes);
        }
    }
}

