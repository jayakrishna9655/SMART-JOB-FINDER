package com.smartjobfinder.service.matching;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.dto.GateCheckResult;
import com.smartjobfinder.dto.MatchResultDto;
import com.smartjobfinder.entity.ResumeProfile;
import com.smartjobfinder.entity.ResumeSkill;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.service.matching.MatchScoringEngine.ScoringDetail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ResumeMatchingServiceImpl implements ResumeMatchingService {

    private static final Logger log = LoggerFactory.getLogger(ResumeMatchingServiceImpl.class);

    private final MandatoryGatesChecker mandatoryGatesChecker;
    private final MatchScoringEngine matchScoringEngine;
    private final MatchExplanationGenerator explanationGenerator;
    private final JobFinderProperties properties;

    public ResumeMatchingServiceImpl(MandatoryGatesChecker mandatoryGatesChecker,
                                     MatchScoringEngine matchScoringEngine,
                                     MatchExplanationGenerator explanationGenerator,
                                     JobFinderProperties properties) {
        this.mandatoryGatesChecker = mandatoryGatesChecker;
        this.matchScoringEngine = matchScoringEngine;
        this.explanationGenerator = explanationGenerator;
        this.properties = properties;
    }

    @Override
    public MatchResultDto evaluateJob(DiscoveredJobDto job, ResumeProfile candidateProfile,
                                      List<ResumeSkill> candidateSkills, LocalDateTime scanTime) {
        log.debug("Evaluating job: '{}' at '{}'", job.getTitle(), job.getCompany());

        // 1. Mandatory Gates Evaluation
        GateCheckResult gateResult = mandatoryGatesChecker.checkGates(job, scanTime);

        // An email preview is too thin for a fair score, so such jobs are not scored at all
        if (job.getDescriptionStatus() != DescriptionStatus.DESCRIPTION_AVAILABLE) {
            return notScored(job, gateResult);
        }

        // 2. Deterministic Scoring Evaluation
        ScoringDetail scoringDetail = matchScoringEngine.calculateScore(job, candidateProfile, candidateSkills);

        BigDecimal minScore = properties.getMatching().getMinimumScore();
        boolean meetsScore = scoringDetail.totalScore.compareTo(minScore) >= 0;
        if (meetsScore && !scoringDetail.locationKnown) {
            gateResult.addManualReviewReason("Job location is not stated; check it before applying.");
        }

        // 3. Generate Transparent Explanation
        String explanation = explanationGenerator.generateExplanation(scoringDetail, gateResult);

        // 4. Classify Final Match Status
        MatchStatus finalStatus;

        if (!gateResult.isPassed()) {
            finalStatus = MatchStatus.REJECTED;
        } else if (gateResult.isRequiresManualReview()) {
            finalStatus = MatchStatus.NEEDS_MANUAL_REVIEW;
        } else if (meetsScore && scoringDetail.locationAcceptable) {
            finalStatus = MatchStatus.QUALIFIED;
        } else if (scoringDetail.locationAcceptable
                && scoringDetail.totalScore.compareTo(properties.getMatching().getNearMissScore()) >= 0
                && !meetsScore) {
            finalStatus = MatchStatus.NEAR_MISS;
        } else {
            finalStatus = MatchStatus.NOT_QUALIFIED;
        }

        MatchResultDto result = new MatchResultDto();
        result.setMatchScore(scoringDetail.totalScore);
        result.setMatchStatus(finalStatus);
        result.setMatchedSkills(scoringDetail.matchedSkills);
        result.setMissingSkills(scoringDetail.missingSkills);
        result.setExplanation(explanation);
        result.setRejectionReasons(gateResult.getFailureReasons());
        result.setReviewReasons(gateResult.getManualReviewReasons());

        Map<String, BigDecimal> breakdown = new LinkedHashMap<>();
        breakdown.put("technicalSkills", scoringDetail.technicalSkillsScore);
        breakdown.put("roleAlignment", scoringDetail.roleAlignmentScore);
        breakdown.put("experienceAlignment", scoringDetail.experienceAlignmentScore);
        breakdown.put("responsibilities", scoringDetail.responsibilitiesScore);
        breakdown.put("location", scoringDetail.locationScore);
        breakdown.put("workSchedule", scoringDetail.workScheduleScore);
        result.setScoreBreakdown(breakdown);

        log.info("Job '{}' evaluated: Score={}%, Status={}",
                job.getTitle(), scoringDetail.totalScore, finalStatus);

        return result;
    }

    private MatchResultDto notScored(DiscoveredJobDto job, GateCheckResult gateResult) {
        MatchStatus status = gateResult.isPassed() ? MatchStatus.NEEDS_MANUAL_REVIEW : MatchStatus.REJECTED;

        StringBuilder explanation = new StringBuilder();
        explanation.append("NOT SCORED: the full job description is not available (")
                .append(job.getDescriptionStatus()).append(").\n")
                .append("A score from an email preview would not be reliable, so none was calculated.\n")
                .append("Add the full description on the dashboard, or list the company's job board in .env, to score this job.\n");
        if (!gateResult.getFailureReasons().isEmpty()) {
            explanation.append("\nRejected because:\n");
            gateResult.getFailureReasons().forEach(reason -> explanation.append("- ").append(reason).append("\n"));
        }
        if (!gateResult.getManualReviewReasons().isEmpty()) {
            explanation.append("\nTo check:\n");
            gateResult.getManualReviewReasons().forEach(reason -> explanation.append("- ").append(reason).append("\n"));
        }

        MatchResultDto result = new MatchResultDto();
        result.setMatchScore(BigDecimal.ZERO);
        result.setMatchStatus(status);
        result.setMatchedSkills(new ArrayList<>());
        result.setMissingSkills(new ArrayList<>());
        result.setExplanation(explanation.toString());
        result.setRejectionReasons(gateResult.getFailureReasons());
        result.setReviewReasons(gateResult.getManualReviewReasons());
        result.setScoreBreakdown(new LinkedHashMap<>());

        log.info("Job '{}' not scored: no full description ({}). Status={}", job.getTitle(), job.getDescriptionStatus(), status);
        return result;
    }
}

