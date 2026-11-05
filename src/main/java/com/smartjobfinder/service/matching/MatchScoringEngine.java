package com.smartjobfinder.service.matching;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.dto.SkillDefinition;
import com.smartjobfinder.entity.ResumeProfile;
import com.smartjobfinder.entity.ResumeSkill;
import com.smartjobfinder.enums.WorkMode;
import com.smartjobfinder.service.resume.SkillDictionary;
import com.smartjobfinder.service.resume.SkillExtractionService;
import com.smartjobfinder.util.ExperienceRequirementParser;
import com.smartjobfinder.util.ExperienceRequirementParser.ExperienceRange;
import com.smartjobfinder.util.JobDescriptionSections;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Component
public class MatchScoringEngine {

    private static final Logger log = LoggerFactory.getLogger(MatchScoringEngine.class);

    private static final Pattern BACKEND_KEYWORDS_PATTERN = Pattern.compile(
            "(?i)\\b(rest|api|microservices?|database|sql|orm|scalability|performance|concurrency|security|jwt|unit\\s+test|backend|clean\\s+code)\\b");

    private static final Pattern INDIA_LOCATION_PATTERN = Pattern.compile(
            "(?i)\\b(india|bengaluru|bangalore|hyderabad|pune|noida|gurgaon|gurugram|mumbai|delhi|kolkata|coimbatore|kochi|ahmedabad|trivandrum)\\b");

    private static final Pattern INDIA_WORD_PATTERN = Pattern.compile("(?i)\\bindia\\b");

    private static final Pattern LOCATION_FREE_REMOTE_PATTERN = Pattern.compile(
            "(?i)^\\W*(remote|anywhere|worldwide|global)\\W*$");

    private static final int CORE_SKILL_WEIGHT = 10;
    private static final int OTHER_SKILL_WEIGHT = 5;
    private static final int NICE_TO_HAVE_WEIGHT = 1;

    private final JobFinderProperties properties;
    private final SkillDictionary skillDictionary;
    private final SkillExtractionService skillExtractionService;

    public MatchScoringEngine(JobFinderProperties properties,
                              SkillDictionary skillDictionary,
                              SkillExtractionService skillExtractionService) {
        this.properties = properties;
        this.skillDictionary = skillDictionary;
        this.skillExtractionService = skillExtractionService;
    }

    public ScoringDetail calculateScore(DiscoveredJobDto job, ResumeProfile candidateProfile, List<ResumeSkill> candidateSkills) {
        ScoringDetail detail = new ScoringDetail();

        String title = job.getTitle() != null ? job.getTitle() : "";
        String desc = job.getJobDescription() != null ? job.getJobDescription() : "";

        // 1. Technical Skills Score (Max: 45 pts)
        evaluateTechnicalSkills(title, desc, candidateSkills, detail);

        // 2. Role Alignment Score (Max: 20 pts)
        evaluateRoleAlignment(title, title + " " + desc, detail);

        // 3. Experience Alignment Score (Max: 15 pts)
        evaluateExperienceAlignment(job, candidateProfile, detail);

        // 4. Responsibilities Alignment Score (Max: 10 pts)
        evaluateResponsibilities(desc, detail);

        // 5. Location Compatibility Score (Max: 5 pts)
        evaluateLocation(job.getLocation(), job.getWorkMode(), detail);

        // 6. Work Schedule Score (Max: 5 pts)
        evaluateWorkSchedule(desc, detail);

        // Calculate Total Score
        BigDecimal total = detail.technicalSkillsScore
                .add(detail.roleAlignmentScore)
                .add(detail.experienceAlignmentScore)
                .add(detail.responsibilitiesScore)
                .add(detail.locationScore)
                .add(detail.workScheduleScore)
                .setScale(2, RoundingMode.HALF_UP);

        // Enforce boundary [0, 100]
        if (total.compareTo(BigDecimal.valueOf(100)) > 0) {
            total = BigDecimal.valueOf(100);
        } else if (total.compareTo(BigDecimal.ZERO) < 0) {
            total = BigDecimal.ZERO;
        }

        detail.totalScore = total;
        return detail;
    }

    private void evaluateTechnicalSkills(String title, String description, List<ResumeSkill> candidateSkills, ScoringDetail detail) {
        JobDescriptionSections.Sections sections = JobDescriptionSections.split(description);
        Set<SkillDefinition> requiredSkills = skillExtractionService.extractSkills(title + "\n" + sections.required());
        Set<SkillDefinition> niceToHaveSkills = new LinkedHashSet<>(skillExtractionService.extractSkills(sections.optional()));
        niceToHaveSkills.removeAll(requiredSkills);

        Set<String> candidateSkillNames = candidateSkills.stream()
                .map(s -> s.getSkillName().trim().toLowerCase())
                .collect(Collectors.toSet());

        List<String> matched = new ArrayList<>();
        List<String> missing = new ArrayList<>();

        int totalRequiredPoints = 0;
        int candidateAcquiredPoints = 0;

        for (SkillDefinition skill : requiredSkills) {
            int weight = skill.isCore() ? CORE_SKILL_WEIGHT : OTHER_SKILL_WEIGHT;
            totalRequiredPoints += weight;

            if (candidateSkillNames.contains(skill.getName().toLowerCase())) {
                candidateAcquiredPoints += weight;
                matched.add(skill.getName());
            } else {
                missing.add(skill.getName());
            }
        }

        for (SkillDefinition skill : niceToHaveSkills) {
            totalRequiredPoints += NICE_TO_HAVE_WEIGHT;

            if (candidateSkillNames.contains(skill.getName().toLowerCase())) {
                candidateAcquiredPoints += NICE_TO_HAVE_WEIGHT;
                matched.add(skill.getName());
            } else {
                missing.add(skill.getName() + " (nice to have)");
            }
        }

        detail.matchedSkills = matched;
        detail.missingSkills = missing;

        int maxPts = properties.getMatching().getWeights().getTechnicalSkills(); // 45
        if (totalRequiredPoints == 0) {
            detail.technicalSkillsScore = BigDecimal.valueOf(maxPts * 0.7); // Neutral baseline if no specific skills listed
        } else {
            double ratio = (double) candidateAcquiredPoints / totalRequiredPoints;
            detail.technicalSkillsScore = BigDecimal.valueOf(ratio * maxPts).setScale(2, RoundingMode.HALF_UP);
        }
    }

    private void evaluateRoleAlignment(String title, String fullText, ScoringDetail detail) {
        int maxPts = properties.getMatching().getWeights().getRoleAlignment(); // 20
        String lowerTitle = title.toLowerCase();

        if (lowerTitle.contains("java") && (lowerTitle.contains("backend") || lowerTitle.contains("back-end") || lowerTitle.contains("back end"))) {
            detail.roleAlignmentScore = BigDecimal.valueOf(maxPts);
            detail.roleExplanation = "Exact Java Backend Developer match.";
        } else if (lowerTitle.contains("spring boot") || lowerTitle.contains("springboot")) {
            detail.roleAlignmentScore = BigDecimal.valueOf(maxPts);
            detail.roleExplanation = "Direct Spring Boot Developer match.";
        } else if (lowerTitle.contains("java developer") || lowerTitle.contains("java software engineer") || lowerTitle.contains("java engineer")
                || lowerTitle.contains("software engineer - java") || lowerTitle.contains("software engineer – java")) {
            detail.roleAlignmentScore = BigDecimal.valueOf(maxPts - 1);
            detail.roleExplanation = "Strong Java Software Engineer match.";
        } else if (lowerTitle.contains("full stack") || lowerTitle.contains("fullstack")) {
            detail.roleAlignmentScore = BigDecimal.valueOf(18.0);
            detail.roleExplanation = "Java Full Stack role with substantial backend scope.";
        } else if (lowerTitle.contains("backend") || lowerTitle.contains("software engineer")) {
            detail.roleAlignmentScore = BigDecimal.valueOf(16.0);
            detail.roleExplanation = "Backend role involving Java tech stack.";
        } else {
            detail.roleAlignmentScore = BigDecimal.valueOf(5.0);
            detail.roleExplanation = "Moderate general software engineering alignment.";
        }
    }

    private void evaluateExperienceAlignment(DiscoveredJobDto job, ResumeProfile candidateProfile, ScoringDetail detail) {
        int maxPts = properties.getMatching().getWeights().getExperienceAlignment(); // 15
        BigDecimal candExp = candidateProfile != null && candidateProfile.getExperienceYears() != null ?
                candidateProfile.getExperienceYears() : properties.getCandidate().getExperienceYears();

        String combined = (job.getExperienceRequired() != null ? job.getExperienceRequired() : "") + " " +
                (job.getJobDescription() != null ? job.getJobDescription() : "");

        ExperienceRange range = ExperienceRequirementParser.parse(job.getExperienceRequired())
                .or(() -> ExperienceRequirementParser.parse(job.getJobDescription()))
                .orElse(null);
        if (range != null) {
            double minExp = range.min();
            double maxExp = range.max() != null ? range.max() : Double.MAX_VALUE;
            String advertised = range.max() != null
                    ? String.format("%.0f-%.0f", minExp, maxExp)
                    : String.format("%.0f+", minExp);

            if (candExp.doubleValue() >= minExp && candExp.doubleValue() <= maxExp) {
                detail.experienceAlignmentScore = BigDecimal.valueOf(maxPts);
                detail.experienceExplanation = String.format("Candidate experience (%.1f yrs) fits perfectly within advertised range (%s yrs).",
                        candExp.doubleValue(), advertised);
            } else if (candExp.doubleValue() < minExp && (minExp - candExp.doubleValue() <= 1.0)) {
                detail.experienceAlignmentScore = BigDecimal.valueOf(10.0);
                detail.experienceExplanation = String.format("Candidate experience (%.1f yrs) is close to requested minimum (%.0f yrs).",
                        candExp.doubleValue(), minExp);
            } else {
                detail.experienceAlignmentScore = BigDecimal.valueOf(5.0);
                detail.experienceExplanation = String.format("Experience range (%s yrs) requires higher seniority.", advertised);
            }
        } else {
            // Unspecified or entry level
            String lower = combined.toLowerCase();
            if (lower.contains("junior") || lower.contains("associate") || lower.contains("entry level") || lower.contains("fresher")) {
                detail.experienceAlignmentScore = BigDecimal.valueOf(maxPts);
                detail.experienceExplanation = "Junior/Associate level matches candidate profile.";
            } else {
                detail.experienceAlignmentScore = BigDecimal.valueOf(11.0);
                detail.experienceExplanation = "Experience requirements unspecified; moderate default score.";
            }
        }
    }

    private void evaluateResponsibilities(String desc, ScoringDetail detail) {
        int maxPts = properties.getMatching().getWeights().getResponsibilities(); // 10
        if (desc == null || desc.isBlank()) {
            detail.responsibilitiesScore = BigDecimal.ZERO;
            return;
        }

        Set<String> matchedKeywords = new HashSet<>();
        Matcher m = BACKEND_KEYWORDS_PATTERN.matcher(desc);
        while (m.find()) {
            matchedKeywords.add(m.group().toLowerCase());
        }

        double score = Math.min(maxPts, (matchedKeywords.size() / 5.0) * maxPts);
        detail.responsibilitiesScore = BigDecimal.valueOf(score).setScale(2, RoundingMode.HALF_UP);
    }

    private void evaluateLocation(String location, WorkMode workMode, ScoringDetail detail) {
        int maxPts = properties.getMatching().getWeights().getLocationCompatibility(); // 5
        String loc = (location != null ? location : "").toLowerCase();
        boolean inIndia = INDIA_LOCATION_PATTERN.matcher(loc).find();
        boolean unknown = loc.isBlank() || loc.contains("unknown") || loc.contains("unspecified");

        if (loc.contains("chennai") || (workMode == WorkMode.HYBRID && loc.contains("chennai"))) {
            detail.locationScore = BigDecimal.valueOf(maxPts);
            detail.locationExplanation = "Primary preferred location: Chennai (Onsite/Hybrid).";
        } else if (loc.contains("remote india") || (workMode == WorkMode.REMOTE && INDIA_WORD_PATTERN.matcher(loc).find())) {
            detail.locationScore = BigDecimal.valueOf(maxPts);
            detail.locationExplanation = "Accepted location: Remote India.";
        } else if ((workMode == WorkMode.REMOTE && (unknown || inIndia)) || LOCATION_FREE_REMOTE_PATTERN.matcher(loc).matches()) {
            detail.locationScore = BigDecimal.valueOf(maxPts - 1);
            detail.locationExplanation = "Accepted location: Remote.";
        } else if (inIndia) {
            detail.locationScore = BigDecimal.valueOf(2.0);
            detail.locationExplanation = "Other India location (outside primary preference).";
        } else if (unknown) {
            detail.locationScore = BigDecimal.valueOf(1.0);
            detail.locationKnown = false;
            detail.locationExplanation = "Location is not stated.";
        } else {
            detail.locationScore = BigDecimal.ZERO;
            detail.locationAcceptable = false;
            detail.locationExplanation = "Location is outside India; this job cannot qualify.";
        }
    }

    private void evaluateWorkSchedule(String desc, ScoringDetail detail) {
        int maxPts = properties.getMatching().getWeights().getWorkSchedule(); // 5
        String text = (desc != null ? desc : "").toLowerCase();

        if (text.contains("5 days") || text.contains("five days") || text.contains("monday to friday") || text.contains("mon-fri")) {
            detail.workScheduleScore = BigDecimal.valueOf(maxPts);
            detail.workScheduleExplanation = "Confirmed 5 days per week schedule.";
        } else if (text.contains("6 days") || text.contains("six days")) {
            detail.workScheduleScore = BigDecimal.ZERO;
            detail.workScheduleExplanation = "6 days per week schedule detected (penalized).";
        } else {
            // An unstated schedule is not assumed to be good
            detail.workScheduleScore = BigDecimal.ZERO;
            detail.workScheduleExplanation = "Work schedule not stated; no points given.";
        }
    }

    public static class ScoringDetail {
        public BigDecimal totalScore = BigDecimal.ZERO;
        public BigDecimal technicalSkillsScore = BigDecimal.ZERO;
        public BigDecimal roleAlignmentScore = BigDecimal.ZERO;
        public BigDecimal experienceAlignmentScore = BigDecimal.ZERO;
        public BigDecimal responsibilitiesScore = BigDecimal.ZERO;
        public BigDecimal locationScore = BigDecimal.ZERO;
        public BigDecimal workScheduleScore = BigDecimal.ZERO;

        public List<String> matchedSkills = new ArrayList<>();
        public List<String> missingSkills = new ArrayList<>();
        public String roleExplanation = "";
        public String experienceExplanation = "";
        public String locationExplanation = "";
        public String workScheduleExplanation = "";
        public boolean locationKnown = true;
        public boolean locationAcceptable = true;
    }
}

