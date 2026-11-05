package com.smartjobfinder.service.job;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.dto.MatchResultDto;
import com.smartjobfinder.dto.RecoverySummary;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.enums.TriggerType;
import com.smartjobfinder.integration.enrichment.JobEnrichmentService;
import com.smartjobfinder.integration.http.JobBoardHttpClient;
import com.smartjobfinder.repository.JobPostingRepository;
import com.smartjobfinder.repository.ScanRunRepository;
import com.smartjobfinder.service.matching.ResumeMatchingService;
import com.smartjobfinder.service.storage.JobStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/** Uses the real database layer (H2) and mock Greenhouse data; nothing leaves the PC. */
@SpringBootTest(properties = {
        "jobfinder.greenhouse.boards=acme",
        // Own database, so this test's schema setup cannot touch the other tests' data
        "spring.datasource.url=jdbc:h2:mem:recoverydb;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
@ActiveProfiles("test")
class PendingJobRecoveryServiceTest {

    private static final String GREENHOUSE_JOBS = "https://boards-api.greenhouse.io/v1/boards/acme/jobs?content=true";
    private static final String FULL_DESCRIPTION = "We need a Java Backend Developer in Chennai. Build REST APIs with Java and "
            + "Spring Boot, Microservices and MySQL. Requires 1-3 years of experience. Work 5 days a week, Monday to Friday.";

    @MockitoBean
    private JobBoardHttpClient httpClient;

    @Autowired
    private PendingJobRecoveryService recoveryService;

    @Autowired
    private JobEnrichmentService enrichmentService;

    @Autowired
    private ResumeMatchingService matchingService;

    @Autowired
    private JobStorageService storageService;

    @Autowired
    private JobPostingRepository jobPostingRepository;

    @Autowired
    private ScanRunRepository scanRunRepository;

    private ScanRun scanRun;

    @BeforeEach
    void setUp() throws Exception {
        jobPostingRepository.deleteAll();
        scanRun = scanRunRepository.save(new ScanRun(TriggerType.MANUAL));
        when(httpClient.get(anyString())).thenReturn(new JobBoardHttpClient.Response(404, ""));
        when(httpClient.get("https://boards-api.greenhouse.io/v1/boards/acme"))
                .thenReturn(new JobBoardHttpClient.Response(200, "{\"name\": \"Acme Corp\"}"));
        when(httpClient.get(GREENHOUSE_JOBS)).thenReturn(new JobBoardHttpClient.Response(200, "{\"jobs\": []}"));
    }

    /** Stores a LinkedIn email job the way an earlier scan did: preview only, not scored. */
    private JobPosting storePendingJob(String id, String title, String company) {
        DiscoveredJobDto dto = new DiscoveredJobDto();
        dto.setExternalJobId(id);
        dto.setTitle(title);
        dto.setCompany(company);
        dto.setLocation("Chennai, Tamil Nadu, India");
        dto.setOriginalUrl("https://www.linkedin.com/comm/jobs/view/" + id);
        dto.setNormalizedUrl("https://www.linkedin.com/jobs/view/" + id);
        dto.setSource(JobSourceType.LINKEDIN_EMAIL);
        dto.setSourceRef("email-" + id);
        dto.setEmailSnippet(title + " · " + company + " · Chennai");
        dto.setEmailReceivedAt(LocalDateTime.now(ZoneId.of("Asia/Kolkata")).minusHours(2));
        dto.setDescriptionStatus(DescriptionStatus.PENDING_ENRICHMENT);
        MatchResultDto result = matchingService.evaluateJob(dto, null, List.of(), LocalDateTime.now(ZoneId.of("Asia/Kolkata")));
        return storageService.saveOrUpdateJob(dto, result, scanRun);
    }

    @Test
    @DisplayName("Waiting jobs are kept, moved to manual review, and never duplicated by repeated retries")
    void testPendingJobsArePreserved() {
        storePendingJob("1001", "Java Developer", "Nobody Inc");
        storePendingJob("1002", "Spring Boot Developer", "Nobody Inc");
        storePendingJob("1003", "Backend Engineer", "Nobody Inc");

        RecoverySummary first = recoveryService.recoverPendingJobs();
        RecoverySummary second = recoveryService.recoverPendingJobs();

        assertEquals(3, jobPostingRepository.count());
        assertEquals(3, first.checked());
        assertEquals(0, first.recovered());
        assertEquals(3, first.awaitingDescription());
        assertEquals(3, second.awaitingDescription());
        for (JobPosting job : jobPostingRepository.findAll()) {
            assertEquals(MatchStatus.NEEDS_MANUAL_REVIEW, job.getMatchStatus());
            assertEquals(DescriptionStatus.NEEDS_MANUAL_REVIEW, job.getDescriptionStatus());
            assertNotNull(job.getEmailSnippet());
            assertNotNull(job.getSourceEmailId());
            assertTrue(job.getOriginalUrl().startsWith("https://www.linkedin.com/"));
        }
    }

    @Test
    @DisplayName("A waiting job is recovered once its company's Greenhouse board lists it, and scored again")
    void testRecoveryThroughGreenhouse() throws Exception {
        JobPosting pending = storePendingJob("2001", "Java Backend Developer", "Acme Corp");
        storePendingJob("2002", "Java Developer", "Nobody Inc");
        when(httpClient.get(GREENHOUSE_JOBS)).thenReturn(new JobBoardHttpClient.Response(200, """
                {"jobs": [{"id": 9, "title": "Java Backend Developer", "location": {"name": "Chennai, India"},
                           "absolute_url": "https://boards.greenhouse.io/acme/jobs/9",
                           "content": "&lt;p&gt;%s&lt;/p&gt;", "first_published": "%s"}]}
                """.formatted(FULL_DESCRIPTION, java.time.OffsetDateTime.now().minusHours(3))));

        RecoverySummary summary = recoveryService.recoverPendingJobs();

        assertEquals(1, summary.recovered());
        assertEquals(1, summary.recoveredFrom(DescriptionSource.GREENHOUSE));
        assertEquals(1, summary.awaitingDescription());
        assertEquals(2, jobPostingRepository.count());
        JobPosting recovered = jobPostingRepository.findById(pending.getId()).orElseThrow();
        assertEquals(DescriptionStatus.DESCRIPTION_AVAILABLE, recovered.getDescriptionStatus());
        assertEquals(DescriptionSource.GREENHOUSE, recovered.getDescriptionSource());
        assertEquals("https://boards.greenhouse.io/acme/jobs/9", recovered.getDescriptionSourceUrl());
        assertNotEquals(MatchStatus.NEEDS_MANUAL_REVIEW, recovered.getMatchStatus());
        assertTrue(recovered.getMatchScore().doubleValue() > 0);
    }

    @Test
    @DisplayName("A pasted description is saved, the job is scored, and a later email read keeps it")
    void testManualDescription() {
        JobPosting pending = storePendingJob("3001", "Java Backend Developer", "Nobody Inc");
        LocalDateTime postedAt = LocalDateTime.now(ZoneId.of("Asia/Kolkata")).minusHours(5);

        JobPosting saved = recoveryService.applyManualDescription(pending.getId(), FULL_DESCRIPTION,
                "https://example.com/careers/3001", postedAt);

        assertEquals(DescriptionStatus.DESCRIPTION_AVAILABLE, saved.getDescriptionStatus());
        assertEquals(DescriptionSource.MANUAL, saved.getDescriptionSource());
        assertEquals("https://example.com/careers/3001", saved.getDescriptionSourceUrl());
        assertEquals(FULL_DESCRIPTION, saved.getJobDescription());
        assertFalse(saved.getMatchExplanation().startsWith("NOT SCORED"));
        assertTrue(saved.getMatchScore().doubleValue() > 0);

        // The same job read again from its alert email gets the saved description back, not the preview
        DiscoveredJobDto again = new DiscoveredJobDto();
        again.setExternalJobId("3001");
        again.setSource(JobSourceType.LINKEDIN_EMAIL);
        again.setTitle("Java Backend Developer");
        again.setCompany("Nobody Inc");
        again.setNormalizedUrl("https://www.linkedin.com/jobs/view/3001");
        again.setDescriptionStatus(DescriptionStatus.PENDING_ENRICHMENT);
        JobEnrichmentService.EnrichmentResult result = enrichmentService.enrich(again);

        assertTrue(result.alreadySaved());
        assertEquals(FULL_DESCRIPTION, again.getJobDescription());
        assertEquals(1, jobPostingRepository.count());
    }

    @Test
    @DisplayName("A pasted text too short to be a full description is refused")
    void testManualDescriptionTooShort() {
        JobPosting pending = storePendingJob("4001", "Java Developer", "Nobody Inc");

        assertThrows(IllegalArgumentException.class,
                () -> recoveryService.applyManualDescription(pending.getId(), "Java role.", null, null));
        assertEquals(DescriptionStatus.PENDING_ENRICHMENT,
                jobPostingRepository.findById(pending.getId()).orElseThrow().getDescriptionStatus());
    }

    @Test
    @DisplayName("Jobs handled earlier in the same scan are not retried twice")
    void testSkipsJobsAlreadyHandled() {
        JobPosting pending = storePendingJob("5001", "Java Developer", "Nobody Inc");

        RecoverySummary summary = recoveryService.recoverPendingJobs(scanRun, null, List.of(),
                LocalDateTime.now(ZoneId.of("Asia/Kolkata")), Set.of(pending.getId()));

        assertEquals(0, summary.checked());
    }
}
