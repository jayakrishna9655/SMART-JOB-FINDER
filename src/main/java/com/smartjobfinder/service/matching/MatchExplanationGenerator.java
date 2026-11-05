package com.smartjobfinder.service.matching;

import com.smartjobfinder.dto.GateCheckResult;
import com.smartjobfinder.service.matching.MatchScoringEngine.ScoringDetail;
import org.springframework.stereotype.Component;

@Component
public class MatchExplanationGenerator {

    public String generateExplanation(ScoringDetail detail, GateCheckResult gates) {
        StringBuilder sb = new StringBuilder();

        sb.append("=== MATCH EVALUATION SUMMARY ===\n");
        sb.append(String.format("Final Compatibility Score: %.2f%%\n\n", detail.totalScore.doubleValue()));

        sb.append("--- SCORING BREAKDOWN (Max: 100) ---\n");
        sb.append(String.format("1. Technical Skills Coverage:     %.2f / 45 pts\n", detail.technicalSkillsScore.doubleValue()));
        sb.append(String.format("2. Job Role Alignment:            %.2f / 20 pts (%s)\n", detail.roleAlignmentScore.doubleValue(), detail.roleExplanation));
        sb.append(String.format("3. Experience Alignment:          %.2f / 15 pts (%s)\n", detail.experienceAlignmentScore.doubleValue(), detail.experienceExplanation));
        sb.append(String.format("4. Responsibilities Alignment:    %.2f / 10 pts\n", detail.responsibilitiesScore.doubleValue()));
        sb.append(String.format("5. Location Compatibility:        %.2f / 5 pts (%s)\n", detail.locationScore.doubleValue(), detail.locationExplanation));
        sb.append(String.format("6. Work Schedule Compatibility:   %.2f / 5 pts (%s)\n\n", detail.workScheduleScore.doubleValue(), detail.workScheduleExplanation));

        sb.append("--- SKILLS AUDIT ---\n");
        sb.append("Matched Skills: ").append(detail.matchedSkills.isEmpty() ? "None" : String.join(", ", detail.matchedSkills)).append("\n");
        sb.append("Missing Skills: ").append(detail.missingSkills.isEmpty() ? "None" : String.join(", ", detail.missingSkills)).append("\n\n");

        if (!gates.isPassed()) {
            sb.append("--- MANDATORY GATE FAILURES ---\n");
            for (String failure : gates.getFailureReasons()) {
                sb.append("✖ ").append(failure).append("\n");
            }
            sb.append("\n");
        }

        if (gates.isRequiresManualReview()) {
            sb.append("--- MANUAL REVIEW REQUIRED ---\n");
            for (String reviewReason : gates.getManualReviewReasons()) {
                sb.append("⚠ ").append(reviewReason).append("\n");
            }
            sb.append("\n");
        }

        return sb.toString();
    }
}

