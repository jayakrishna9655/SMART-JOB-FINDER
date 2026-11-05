package com.smartjobfinder.service.matching;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.dto.MatchResultDto;
import com.smartjobfinder.entity.ResumeProfile;
import com.smartjobfinder.entity.ResumeSkill;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.enums.WorkMode;
import com.smartjobfinder.service.resume.SkillDictionary;
import com.smartjobfinder.service.resume.SkillExtractionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ResumeMatchingServiceTest {

    private ResumeMatchingServiceImpl matchingService;
    private ResumeProfile candidateProfile;
    private List<ResumeSkill> candidateSkills;
    private LocalDateTime scanTime;
    private SkillExtractionService skillExtractionService;

    @BeforeEach
    void setUp() {
        JobFinderProperties properties = new JobFinderProperties();
        properties.getMatching().setMinimumScore(new BigDecimal("90"));
        properties.getFreshness().setMaxAgeHours(72);
        properties.getCandidate().setExperienceYears(new BigDecimal("1.5"));

        SkillDictionary dictionary = new SkillDictionary();
        dictionary.init();

        skillExtractionService = new SkillExtractionService(dictionary);
        JobFreshnessEvaluator freshnessEvaluator = new JobFreshnessEvaluator(properties);
        MandatoryGatesChecker gatesChecker = new MandatoryGatesChecker(freshnessEvaluator);
        MatchScoringEngine scoringEngine = new MatchScoringEngine(properties, dictionary, skillExtractionService);
        MatchExplanationGenerator explanationGenerator = new MatchExplanationGenerator();

        matchingService = new ResumeMatchingServiceImpl(gatesChecker, scoringEngine, explanationGenerator, properties);

        scanTime = LocalDateTime.of(2026, 10, 30, 20, 0, 0);

        candidateProfile = new ResumeProfile();
        candidateProfile.setCandidateName("Arun");
        candidateProfile.setExperienceYears(new BigDecimal("1.5"));

        candidateSkills = new ArrayList<>();
        candidateSkills.add(new ResumeSkill(candidateProfile, "Java", "CORE_BACKEND", true));
        candidateSkills.add(new ResumeSkill(candidateProfile, "Spring Boot", "FRAMEWORK", true));
        candidateSkills.add(new ResumeSkill(candidateProfile, "REST APIs", "ARCHITECTURE", true));
        candidateSkills.add(new ResumeSkill(candidateProfile, "Microservices", "ARCHITECTURE", true));
        candidateSkills.add(new ResumeSkill(candidateProfile, "Spring Data JPA", "DATABASE", true));
        candidateSkills.add(new ResumeSkill(candidateProfile, "MySQL", "DATABASE", true));
        candidateSkills.add(new ResumeSkill(candidateProfile, "Hibernate", "DATABASE", true));
        candidateSkills.add(new ResumeSkill(candidateProfile, "Git", "TOOLS", false));
        candidateSkills.add(new ResumeSkill(candidateProfile, "Docker", "DEVOPS", false));
    }

    private DiscoveredJobDto createJob(String title, String company, String location, WorkMode workMode,
                                       String exp, String description, LocalDateTime postedAt,
                                       DescriptionStatus descriptionStatus) {
        DiscoveredJobDto job = new DiscoveredJobDto();
        job.setExternalJobId("job-123");
        job.setTitle(title);
        job.setCompany(company);
        job.setLocation(location);
        job.setWorkMode(workMode);
        job.setExperienceRequired(exp);
        job.setJobDescription(description);
        job.setPostedAt(postedAt);
        job.setPostedAtSource(postedAt != null ? com.smartjobfinder.enums.PostedDateSource.GREENHOUSE : null);
        job.setOriginalUrl("https://example.com/jobs/123");
        job.setNormalizedUrl("https://example.com/jobs/123");
        job.setSource(JobSourceType.LINKEDIN_EMAIL);
        job.setDescriptionStatus(descriptionStatus);
        return job;
    }

    @Test
    @DisplayName("Should qualify job matching >= 90% and passing all mandatory gates")
    void testQualifyHighScoringJob() {
        String desc = """
                We are looking for a Java Backend Developer with 1-3 years experience.
                Key skills: Java, Spring Boot, REST APIs, Microservices, Spring Data JPA, Hibernate, MySQL.
                Work schedule: 5 days a week.
                Responsibilities: Develop scalable RESTful APIs, optimize database queries and microservices architecture.
                """;

        DiscoveredJobDto job = createJob("Java Backend Developer", "Acme Tech", "Chennai",
                WorkMode.HYBRID, "1-3 Years", desc, scanTime.minusHours(4), DescriptionStatus.DESCRIPTION_AVAILABLE);

        MatchResultDto result = matchingService.evaluateJob(job, candidateProfile, candidateSkills, scanTime);

        assertNotNull(result);
        assertTrue(result.getMatchScore().compareTo(new BigDecimal("90")) >= 0,
                "Score should be >= 90%, actual was: " + result.getMatchScore());
        assertEquals(MatchStatus.QUALIFIED, result.getMatchStatus());
        assertTrue(result.getRejectionReasons().isEmpty());
    }

    @Test
    @DisplayName("Should not qualify job when score is below 90%")
    void testBelow90ScoreNotQualified() {
        // Job has Java and Spring Boot (passes gates) but lacks most other skills and location is not preferred
        String desc = """
                Java Software Engineer needed in Noida.
                Experience required: 2-4 years.
                Required: Java, Spring Boot, C++, Python, Kotlin, AWS, Kubernetes, Jenkins, Kafka.
                """;

        DiscoveredJobDto job = createJob("Java Software Engineer", "Acme", "Noida",
                WorkMode.ONSITE, "2-4 Years", desc, scanTime.minusHours(5), DescriptionStatus.DESCRIPTION_AVAILABLE);

        MatchResultDto result = matchingService.evaluateJob(job, candidateProfile, candidateSkills, scanTime);

        assertTrue(result.getMatchScore().compareTo(new BigDecimal("90")) < 0,
                "Score should be < 90%");
        assertEquals(MatchStatus.NOT_QUALIFIED, result.getMatchStatus());
    }

    @Test
    @DisplayName("Should reject job missing Core Java requirement")
    void testRejectMissingJava() {
        String desc = "We need a Node.js Backend Developer with Express, MongoDB, and TypeScript.";

        DiscoveredJobDto job = createJob("Node.js Backend Developer", "Tech", "Chennai",
                WorkMode.REMOTE, "1-2 Years", desc, scanTime.minusHours(2), DescriptionStatus.DESCRIPTION_AVAILABLE);

        MatchResultDto result = matchingService.evaluateJob(job, candidateProfile, candidateSkills, scanTime);

        assertEquals(MatchStatus.REJECTED, result.getMatchStatus());
        assertTrue(result.getRejectionReasons().stream().anyMatch(r -> r.contains("Java is not mentioned")));
    }

    @Test
    @DisplayName("Should reject purely frontend Angular role")
    void testRejectPureFrontendRole() {
        String desc = "Senior Angular Developer needed with TypeScript, HTML, CSS, NgRx, and RxJS. Java APIs consumed.";

        DiscoveredJobDto job = createJob("Angular Developer", "Tech", "Chennai",
                WorkMode.ONSITE, "1-3 Years", desc, scanTime.minusHours(2), DescriptionStatus.DESCRIPTION_AVAILABLE);

        MatchResultDto result = matchingService.evaluateJob(job, candidateProfile, candidateSkills, scanTime);

        assertEquals(MatchStatus.REJECTED, result.getMatchStatus());
        assertTrue(result.getRejectionReasons().stream().anyMatch(r -> r.contains("purely frontend")));
    }

    @Test
    @DisplayName("Should reject job requiring > 3 years experience")
    void testRejectExcessiveExperienceRequirement() {
        String desc = """
                Senior Java Backend Lead. Requires 5-8 years of experience in Java, Spring Boot, Microservices.
                """;

        DiscoveredJobDto job = createJob("Senior Java Backend Lead", "Enterprise", "Chennai",
                WorkMode.HYBRID, "5-8 Years", desc, scanTime.minusHours(2), DescriptionStatus.DESCRIPTION_AVAILABLE);

        MatchResultDto result = matchingService.evaluateJob(job, candidateProfile, candidateSkills, scanTime);

        assertEquals(MatchStatus.REJECTED, result.getMatchStatus());
        assertTrue(result.getRejectionReasons().stream().anyMatch(r -> r.contains("clearly exceeds candidate's profile limit")));
    }

    @Test
    @DisplayName("Should mark job as NEEDS_MANUAL_REVIEW when description is partial")
    void testNeedsManualReviewWhenDescriptionIncomplete() {
        String desc = "Java Backend Developer brief snippet.";

        DiscoveredJobDto job = createJob("Java Backend Developer", "Acme", "Chennai",
                WorkMode.HYBRID, "1-3 Years", desc, scanTime.minusHours(2), DescriptionStatus.PARTIAL_DESCRIPTION);

        MatchResultDto result = matchingService.evaluateJob(job, candidateProfile, candidateSkills, scanTime);

        assertEquals(MatchStatus.NEEDS_MANUAL_REVIEW, result.getMatchStatus());
        assertFalse(result.getReviewReasons().isEmpty());
    }

    @Test
    @DisplayName("Should reject job posted more than 24 hours ago")
    void testRejectOldJob() {
        String desc = """
                Java Backend Developer with 1-3 years experience in Java, Spring Boot, MySQL.
                """;

        DiscoveredJobDto job = createJob("Java Backend Developer", "Acme", "Chennai",
                WorkMode.HYBRID, "1-3 Years", desc, scanTime.minusHours(73), DescriptionStatus.DESCRIPTION_AVAILABLE);

        MatchResultDto result = matchingService.evaluateJob(job, candidateProfile, candidateSkills, scanTime);

        assertEquals(MatchStatus.REJECTED, result.getMatchStatus());
        assertTrue(result.getRejectionReasons().stream().anyMatch(r -> r.contains("freshness limit")));
    }

    private static final String FULL_DESCRIPTION = """
            Java, Spring Boot, REST APIs, Microservices and MySQL.
            Build api, database, security, performance and backend features.
            """;

    private List<ResumeSkill> allSkillsIn(String description) {
        List<ResumeSkill> skills = new ArrayList<>();
        skillExtractionService.extractSkills(description)
                .forEach(s -> skills.add(new ResumeSkill(candidateProfile, s.getName(), s.getCategory(), s.isCore())));
        return skills;
    }

    private MatchResultDto evaluateWithAllSkills(String title, String location, WorkMode mode, String description) {
        DiscoveredJobDto job = createJob(title, "Acme", location, mode, null, description,
                scanTime.minusHours(2), DescriptionStatus.DESCRIPTION_AVAILABLE);
        return matchingService.evaluateJob(job, candidateProfile, allSkillsIn(title + " " + description), scanTime);
    }

    @Test
    @DisplayName("Should reject '8+ years' stated only in the description")
    void testRejectOpenEndedExperienceInDescription() {
        MatchResultDto result = evaluateWithAllSkills("Java Backend Developer", "Chennai", WorkMode.ONSITE,
                FULL_DESCRIPTION + "Requires 8+ years of experience.");

        assertEquals(MatchStatus.REJECTED, result.getMatchStatus());
        assertTrue(result.getRejectionReasons().stream().anyMatch(r -> r.contains("minimum 8.0 years")));
    }

    @Test
    @DisplayName("Should not reject a job over the company's age")
    void testCompanyAgeIsNotExperience() {
        MatchResultDto result = evaluateWithAllSkills("Java Backend Developer", "Chennai", WorkMode.ONSITE,
                "Founded 20-25 years ago. " + FULL_DESCRIPTION + "Needs 1-2 years of experience.");

        assertEquals(MatchStatus.QUALIFIED, result.getMatchStatus());
    }

    @Test
    @DisplayName("Should send a partial job without Java to manual review, not reject it")
    void testPartialWithoutJavaGoesToManualReview() {
        DiscoveredJobDto job = createJob("Software Engineer", "Acme", "Chennai", WorkMode.ONSITE, null,
                "Software Engineer at Acme, Chennai.", scanTime.minusHours(2), DescriptionStatus.PARTIAL_DESCRIPTION);

        MatchResultDto result = matchingService.evaluateJob(job, candidateProfile, candidateSkills, scanTime);

        assertEquals(MatchStatus.NEEDS_MANUAL_REVIEW, result.getMatchStatus());
    }

    @Test
    @DisplayName("Should reject front-end titles however they are written")
    void testFrontEndTitleVariants() {
        for (String title : List.of("Front-End Developer", "Front End Developer", "Senior React Engineer")) {
            MatchResultDto result = evaluateWithAllSkills(title, "Chennai", WorkMode.ONSITE, FULL_DESCRIPTION);
            assertEquals(MatchStatus.REJECTED, result.getMatchStatus(), title);
        }
    }

    @Test
    @DisplayName("Should let target roles qualify when experience is not stated")
    void testTargetRolesCanQualify() {
        for (String title : List.of("Java Full Stack Developer", "Software Engineer", "Java Engineer")) {
            MatchResultDto result = evaluateWithAllSkills(title, "Chennai", WorkMode.ONSITE, FULL_DESCRIPTION + "Work 5 days a week.");
            assertEquals(MatchStatus.QUALIFIED, result.getMatchStatus(), title + " scored " + result.getMatchScore());
        }
    }

    @Test
    @DisplayName("Should give no points for a work schedule the job does not state")
    void testUnstatedScheduleIsNotAssumed() {
        MatchResultDto unstated = evaluateWithAllSkills("Java Backend Developer", "Chennai", WorkMode.ONSITE, FULL_DESCRIPTION);
        MatchResultDto stated = evaluateWithAllSkills("Java Backend Developer", "Chennai", WorkMode.ONSITE,
                FULL_DESCRIPTION + "Work 5 days a week.");

        assertEquals(0, unstated.getScoreBreakdown().get("workSchedule").compareTo(BigDecimal.ZERO));
        assertEquals(0, stated.getScoreBreakdown().get("workSchedule").compareTo(new BigDecimal("5")));
    }

    @Test
    @DisplayName("Should never qualify a job below the 90% minimum score")
    void testThresholdIsEnforced() {
        List<ResumeSkill> fewSkills = List.of(new ResumeSkill(candidateProfile, "Java", "CORE_BACKEND", true));
        DiscoveredJobDto job = createJob("Java Backend Developer", "Acme", "Chennai", WorkMode.ONSITE, null,
                FULL_DESCRIPTION + "Work 5 days a week.", scanTime.minusHours(2), DescriptionStatus.DESCRIPTION_AVAILABLE);

        MatchResultDto result = matchingService.evaluateJob(job, candidateProfile, fewSkills, scanTime);

        assertTrue(result.getMatchScore().compareTo(new BigDecimal("90")) < 0, "scored " + result.getMatchScore());
        assertNotEquals(MatchStatus.QUALIFIED, result.getMatchStatus());
    }

    @Test
    @DisplayName("Should not score a job whose full description is missing, even with a good preview")
    void testMissingDescriptionIsNotScored() {
        DiscoveredJobDto job = createJob("Java Backend Developer", "Acme", "Chennai", WorkMode.ONSITE, "1-3 Years",
                null, null, DescriptionStatus.NEEDS_MANUAL_REVIEW);
        job.setEmailSnippet("Java Backend Developer · Acme · Chennai. Java, Spring Boot, REST APIs, MySQL, Microservices.");
        job.setEmailReceivedAt(scanTime.minusHours(3));

        MatchResultDto result = matchingService.evaluateJob(job, candidateProfile, candidateSkills, scanTime);

        assertEquals(MatchStatus.NEEDS_MANUAL_REVIEW, result.getMatchStatus());
        assertEquals(0, result.getMatchScore().compareTo(BigDecimal.ZERO));
        assertTrue(result.getMatchedSkills().isEmpty());
        assertTrue(result.getExplanation().startsWith("NOT SCORED"));
    }

    @Test
    @DisplayName("Should not reject a job just because its alert email is old, and never use the email date")
    void testOldAlertEmailIsNotRejected() {
        DiscoveredJobDto job = createJob("Java Backend Developer", "Acme", "Chennai", WorkMode.ONSITE, null,
                null, null, DescriptionStatus.NEEDS_MANUAL_REVIEW);
        job.setEmailReceivedAt(scanTime.minusHours(100));

        MatchResultDto result = matchingService.evaluateJob(job, candidateProfile, candidateSkills, scanTime);

        assertEquals(MatchStatus.NEEDS_MANUAL_REVIEW, result.getMatchStatus());
        assertNull(job.getPostedAt());
        assertTrue(result.getRejectionReasons().isEmpty());
        assertTrue(result.getReviewReasons().stream().anyMatch(r -> r.contains("posting date")));
    }

    @Test
    @DisplayName("Should send a full job with an unverified posting date to manual review, not judge its age")
    void testUnverifiedDateIsNotTrusted() {
        DiscoveredJobDto job = createJob("Java Backend Developer", "Acme", "Chennai", WorkMode.ONSITE, null,
                FULL_DESCRIPTION + "Work 5 days a week.", scanTime.minusHours(500), DescriptionStatus.DESCRIPTION_AVAILABLE);
        job.setPostedAtSource(com.smartjobfinder.enums.PostedDateSource.UNVERIFIED);

        MatchResultDto result = matchingService.evaluateJob(job, candidateProfile,
                allSkillsIn("Java Backend Developer " + FULL_DESCRIPTION), scanTime);

        assertNotEquals(MatchStatus.REJECTED, result.getMatchStatus());
        assertTrue(result.getReviewReasons().stream().anyMatch(r -> r.contains("not stated by the job's source")));
        assertTrue(result.getMatchScore().doubleValue() > 0);
    }

    @Test
    @DisplayName("Should never qualify a job outside India, however high it scores")
    void testOutsideIndiaCannotQualify() {
        String description = FULL_DESCRIPTION + "Needs 1-3 years of experience. Work 5 days a week.";
        for (String location : List.of("Remote, United States", "London, UK", "Indianapolis")) {
            MatchResultDto result = evaluateWithAllSkills("Java Backend Developer", location, WorkMode.REMOTE, description);
            assertEquals(MatchStatus.NOT_QUALIFIED, result.getMatchStatus(), location);
        }
    }

    @Test
    @DisplayName("Should send a high scoring job with no location to manual review")
    void testUnknownLocationGoesToManualReview() {
        MatchResultDto result = evaluateWithAllSkills("Java Backend Developer", "Unknown Location", WorkMode.UNKNOWN,
                FULL_DESCRIPTION + "Needs 1-3 years of experience. Work 5 days a week.");

        assertEquals(MatchStatus.NEEDS_MANUAL_REVIEW, result.getMatchStatus());
    }

    @Test
    @DisplayName("Should barely lower the score for missing nice-to-have skills")
    void testNiceToHaveSkillsBarelyCount() {
        String description = FULL_DESCRIPTION + "Work 5 days a week.\nNice to have:\nKafka\nKubernetes\nAWS\n";
        String asRequired = FULL_DESCRIPTION + "Work 5 days a week.\nRequirements:\nKafka\nKubernetes\nAWS\n";
        List<ResumeSkill> skills = allSkillsIn("Java Backend Developer " + FULL_DESCRIPTION);

        MatchResultDto optional = matchingService.evaluateJob(createJob("Java Backend Developer", "Acme", "Chennai", WorkMode.ONSITE, null,
                description, scanTime.minusHours(2), DescriptionStatus.DESCRIPTION_AVAILABLE), candidateProfile, skills, scanTime);
        MatchResultDto required = matchingService.evaluateJob(createJob("Java Backend Developer", "Acme", "Chennai", WorkMode.ONSITE, null,
                asRequired, scanTime.minusHours(2), DescriptionStatus.DESCRIPTION_AVAILABLE), candidateProfile, skills, scanTime);

        assertEquals(MatchStatus.QUALIFIED, optional.getMatchStatus(), "scored " + optional.getMatchScore());
        assertTrue(optional.getMissingSkills().contains("Apache Kafka (nice to have)"), optional.getMissingSkills().toString());
        assertTrue(required.getMatchScore().compareTo(optional.getMatchScore()) < 0);
    }

    @Test
    @DisplayName("Should mark a job that just misses the score as a near miss")
    void testNearMiss() {
        List<ResumeSkill> skills = allSkillsIn("Java Backend Developer " + FULL_DESCRIPTION);
        skills.removeIf(skill -> skill.getSkillName().equals("MySQL"));

        MatchResultDto result = matchingService.evaluateJob(createJob("Java Backend Developer", "Acme", "Chennai", WorkMode.ONSITE, null,
                FULL_DESCRIPTION, scanTime.minusHours(2), DescriptionStatus.DESCRIPTION_AVAILABLE), candidateProfile, skills, scanTime);

        assertEquals(MatchStatus.NEAR_MISS, result.getMatchStatus(), "scored " + result.getMatchScore());
    }

    @Test
    @DisplayName("Should not list low scores or jobs outside India as near misses")
    void testNotNearMiss() {
        DiscoveredJobDto lowScore = createJob("Java Software Engineer", "Acme", "Chennai", WorkMode.ONSITE, null,
                FULL_DESCRIPTION, scanTime.minusHours(2), DescriptionStatus.DESCRIPTION_AVAILABLE);
        assertEquals(MatchStatus.NOT_QUALIFIED,
                matchingService.evaluateJob(lowScore, candidateProfile, new ArrayList<>(), scanTime).getMatchStatus());

        List<ResumeSkill> skills = allSkillsIn("Java Backend Developer " + FULL_DESCRIPTION);
        skills.removeIf(skill -> skill.getSkillName().equals("MySQL"));
        DiscoveredJobDto abroad = createJob("Java Backend Developer", "Acme", "London, UK", WorkMode.ONSITE, null,
                FULL_DESCRIPTION, scanTime.minusHours(2), DescriptionStatus.DESCRIPTION_AVAILABLE);
        assertEquals(MatchStatus.NOT_QUALIFIED,
                matchingService.evaluateJob(abroad, candidateProfile, skills, scanTime).getMatchStatus());
    }

    @Test
    @DisplayName("Should accept a job posted 71 hours ago under the 72 hour limit")
    void testDefaultAgeLimit() {
        assertEquals(72, new JobFinderProperties().getFreshness().getMaxAgeHours());

        MatchResultDto result = evaluateWithAllSkills("Java Backend Developer", "Chennai", WorkMode.ONSITE, FULL_DESCRIPTION);
        DiscoveredJobDto job = createJob("Java Backend Developer", "Acme", "Chennai", WorkMode.ONSITE, null,
                FULL_DESCRIPTION, scanTime.minusHours(71), DescriptionStatus.DESCRIPTION_AVAILABLE);

        assertEquals(result.getMatchStatus(), matchingService.evaluateJob(job, candidateProfile,
                allSkillsIn("Java Backend Developer " + FULL_DESCRIPTION), scanTime).getMatchStatus());
    }
}
