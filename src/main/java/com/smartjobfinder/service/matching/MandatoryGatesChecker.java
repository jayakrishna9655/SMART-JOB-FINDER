package com.smartjobfinder.service.matching;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.dto.GateCheckResult;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.util.ExperienceRequirementParser;
import com.smartjobfinder.util.ExperienceRequirementParser.ExperienceRange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.regex.Pattern;

@Component
public class MandatoryGatesChecker {

    private static final Logger log = LoggerFactory.getLogger(MandatoryGatesChecker.class);

    private static final Pattern PURE_FRONTEND_PATTERN = Pattern.compile(
            "(?i)\\b(front[\\s-]*end|angular|react|vue|ui)\\s+(developer|engineer)\\b");

    private static final Pattern BACKEND_IN_TITLE_PATTERN = Pattern.compile(
            "(?i)(?<![a-z0-9])(java|j2ee|spring|back[\\s-]*end|full[\\s-]*stack|microservices?)(?![a-z0-9])");

    private static final Pattern JAVA_PATTERN = Pattern.compile(
            "(?i)(?<![a-zA-Z0-9])java(?![a-zA-Z0-9])");

    private static final Pattern SPRING_PATTERN = Pattern.compile(
            "(?i)\\b(spring\\s*boot|spring\\s+framework|spring\\s+mvc|spring\\s+data)\\b");

    private final JobFreshnessEvaluator freshnessEvaluator;

    public MandatoryGatesChecker(JobFreshnessEvaluator freshnessEvaluator) {
        this.freshnessEvaluator = freshnessEvaluator;
    }

    public GateCheckResult checkGates(DiscoveredJobDto job, LocalDateTime scanTime) {
        GateCheckResult result = new GateCheckResult();

        String title = job.getTitle() != null ? job.getTitle() : "";
        boolean isPartialDescription = job.getDescriptionStatus() != DescriptionStatus.DESCRIPTION_AVAILABLE
                || job.getJobDescription() == null || job.getJobDescription().trim().length() < 50;
        // Without the full description only the email preview is known; it is used for clear rejections, never for a score
        String description = !isPartialDescription ? job.getJobDescription()
                : job.getJobDescription() != null ? job.getJobDescription()
                : job.getEmailSnippet() != null ? job.getEmailSnippet() : "";
        String fullText = title + " " + description;

        // Gate 1: Full description availability
        if (isPartialDescription) {
            result.addManualReviewReason("Complete job description is not available for automatic evaluation.");
        }

        // Gate 2: Freshness check (within the configured age limit)
        freshnessEvaluator.evaluateFreshness(job.getPostedAt(), job.getPostedAtSource(), scanTime, result);

        // Gate 3: Core Java relevance
        if (!JAVA_PATTERN.matcher(fullText).find()) {
            if (isPartialDescription) {
                result.addManualReviewReason("Java is not mentioned in the partial job details; check the full posting.");
            } else {
                result.addFailureReason("Java is not mentioned as a core requirement for this position.");
            }
        }

        // Gate 4: Role must genuinely involve backend engineering
        if (PURE_FRONTEND_PATTERN.matcher(title).find() && !BACKEND_IN_TITLE_PATTERN.matcher(title).find()) {
            result.addFailureReason("Role appears to be purely frontend focused (" + title + "); not a Java backend position.");
        }

        // If description is incomplete, do not reject for missing Spring or Experience details; route to manual review
        if (!isPartialDescription) {
            // Gate 5: Spring Boot / Spring requirement
            if (!SPRING_PATTERN.matcher(fullText).find()) {
                result.addFailureReason("Spring Boot or Spring Framework is not required or mentioned in the job details.");
            }

            // Gate 6: Experience limit (Candidate has ~1.5 years; preferred range 0-3 years)
            checkExperienceGate(job, description, result);
        }

        log.debug("Mandatory gates evaluation for '{}': passed={}, manualReview={}",
                job.getTitle(), result.isPassed(), result.isRequiresManualReview());

        return result;
    }

    private void checkExperienceGate(DiscoveredJobDto job, String description, GateCheckResult result) {
        // Try the explicit field first, then fall back to the description
        ExperienceRange range = ExperienceRequirementParser.parse(job.getExperienceRequired())
                .or(() -> ExperienceRequirementParser.parse(description))
                .orElse(null);

        // If job strictly requires > 3 years minimum experience (e.g., "5+ years", "4-7 years")
        if (range != null && range.min() > 3.0) {
            result.addFailureReason(String.format(
                    "Required experience (minimum %.1f years) clearly exceeds candidate's profile limit of 3.0 years.",
                    range.min()));
        }
    }
}

