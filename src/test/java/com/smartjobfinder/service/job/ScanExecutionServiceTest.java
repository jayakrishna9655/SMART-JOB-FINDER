package com.smartjobfinder.service.job;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.dto.MatchResultDto;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.entity.ResumeProfile;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.enums.ScanStatus;
import com.smartjobfinder.enums.TriggerType;
import com.smartjobfinder.enums.WorkMode;
import com.smartjobfinder.exception.JobFinderException;
import com.smartjobfinder.dto.RecoverySummary;
import com.smartjobfinder.integration.JobSourceProvider;
import com.smartjobfinder.integration.enrichment.JobEnrichmentService;
import com.smartjobfinder.repository.ScanRunRepository;
import com.smartjobfinder.service.matching.ResumeMatchingService;
import com.smartjobfinder.service.notification.TelegramNotifier;
import com.smartjobfinder.service.resume.ResumeProfileService;
import com.smartjobfinder.service.storage.JobStorageService;
import com.smartjobfinder.service.storage.OutputFileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScanExecutionServiceTest {

    @Mock
    private JobSourceProvider workingProvider;

    @Mock
    private JobSourceProvider failingProvider;

    @Mock
    private ResumeProfileService resumeProfileService;

    @Mock
    private ResumeMatchingService resumeMatchingService;

    @Mock
    private JobStorageService jobStorageService;

    @Mock
    private OutputFileService outputFileService;

    @Mock
    private ScanRunRepository scanRunRepository;

    @Mock
    private JobDeduplicationService deduplicationService;

    @Mock
    private TelegramNotifier telegramNotifier;

    @Mock
    private JobEnrichmentService enrichmentService;

    @Mock
    private PendingJobRecoveryService recoveryService;

    private ScanExecutionService scanExecutionService;

    @BeforeEach
    void setUp() {
        when(scanRunRepository.save(any(ScanRun.class))).thenAnswer(invocation -> {
            ScanRun r = invocation.getArgument(0);
            if (r.getId() == null) r.setId(1L);
            return r;
        });

        scanExecutionService = new ScanExecutionService(
                List.of(workingProvider, failingProvider),
                resumeProfileService,
                resumeMatchingService,
                jobStorageService,
                outputFileService,
                scanRunRepository,
                deduplicationService,
                new JobFinderProperties(),
                telegramNotifier,
                enrichmentService,
                recoveryService
        );
        lenient().when(recoveryService.recoverPendingJobs(any(), any(), any(), any(), any())).thenReturn(RecoverySummary.empty());
        lenient().when(enrichmentService.enrich(any())).thenReturn(new JobEnrichmentService.EnrichmentResult(null, false));
    }

    @Test
    @DisplayName("A manual and a scheduled scan cannot run, or read Gmail, at the same time")
    void testConcurrentScansAreRefused() throws Exception {
        java.util.concurrent.CountDownLatch inside = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger fetches = new java.util.concurrent.atomic.AtomicInteger();
        when(workingProvider.isEnabled()).thenReturn(true);
        when(workingProvider.getSourceType()).thenReturn(JobSourceType.LINKEDIN_EMAIL);
        when(workingProvider.fetchJobs(any())).thenAnswer(call -> {
            fetches.incrementAndGet();
            inside.countDown();
            release.await();
            return List.of();
        });
        lenient().when(failingProvider.isEnabled()).thenReturn(false);

        Thread scheduled = new Thread(() -> scanExecutionService.executeScan(TriggerType.SCHEDULED));
        scheduled.start();
        assertTrue(inside.await(5, java.util.concurrent.TimeUnit.SECONDS));

        assertThrows(JobFinderException.class, () -> scanExecutionService.executeScan(TriggerType.MANUAL));
        assertThrows(JobFinderException.class, () -> scanExecutionService.runWhileNoScan(() -> "recover"));

        release.countDown();
        scheduled.join(5000);
        assertEquals(1, fetches.get());
    }

    @Test
    @DisplayName("Should execute scan successfully and handle source failure isolation")
    void testExecuteScanWithFaultIsolation() {
        when(workingProvider.isEnabled()).thenReturn(true);
        when(workingProvider.getSourceType()).thenReturn(JobSourceType.MANUAL);

        when(failingProvider.isEnabled()).thenReturn(true);
        when(failingProvider.getSourceType()).thenReturn(JobSourceType.GREENHOUSE);
        when(failingProvider.fetchJobs(any())).thenThrow(new RuntimeException("Connection timeout"));

        DiscoveredJobDto jobDto = new DiscoveredJobDto();
        jobDto.setExternalJobId("job-101");
        jobDto.setTitle("Java Developer");
        jobDto.setCompany("Tech");
        jobDto.setLocation("Chennai");
        jobDto.setWorkMode(WorkMode.HYBRID);
        jobDto.setOriginalUrl("https://example.com/job/101");
        jobDto.setNormalizedUrl("https://example.com/job/101");
        jobDto.setSource(JobSourceType.MANUAL);
        jobDto.setDescriptionStatus(DescriptionStatus.DESCRIPTION_AVAILABLE);

        when(workingProvider.fetchJobs(any())).thenReturn(List.of(jobDto));
        when(deduplicationService.findDuplicate(any())).thenReturn(Optional.empty());

        MatchResultDto matchResult = new MatchResultDto();
        matchResult.setMatchScore(new BigDecimal("92"));
        matchResult.setMatchStatus(MatchStatus.QUALIFIED);
        matchResult.setMatchedSkills(List.of("Java", "Spring Boot"));
        matchResult.setMissingSkills(Collections.emptyList());

        when(resumeMatchingService.evaluateJob(any(), any(), any(), any())).thenReturn(matchResult);

        JobPosting savedJob = new JobPosting();
        savedJob.setId(101L);
        savedJob.setTitle("Java Developer");
        savedJob.setMatchStatus(MatchStatus.QUALIFIED);
        savedJob.setMatchScore(new BigDecimal("92"));

        when(jobStorageService.saveOrUpdateJob(any(), any(), any())).thenReturn(savedJob);

        ScanRun result = scanExecutionService.executeScan(TriggerType.SCHEDULED);

        assertNotNull(result);
        assertEquals(ScanStatus.COMPLETED, result.getStatus());
        assertEquals(1, result.getJobsDiscovered());
        assertEquals(1, result.getJobsQualified());
        assertEquals(0, result.getJobsRejected());
        assertNotNull(result.getErrorMessage());
        assertTrue(result.getErrorMessage().contains("GREENHOUSE failure: Connection timeout"));

        verify(jobStorageService, times(1)).saveOrUpdateJob(any(), any(), any());
        verify(outputFileService, times(1)).recordJobEvaluation(any(), any());
        verify(outputFileService, times(1)).writeScanSummary(any());
    }

    @Test
    @DisplayName("Should prevent overlapping scan runs when scan is already in progress")
    void testPreventConcurrentScans() {
        when(workingProvider.isEnabled()).thenReturn(true);
        when(workingProvider.getSourceType()).thenReturn(JobSourceType.MANUAL);
        when(workingProvider.fetchJobs(any())).thenAnswer(invocation -> {
            // While this scan is running, attempt a second scan on another thread
            assertThrows(JobFinderException.class, () ->
                    scanExecutionService.executeScan(TriggerType.MANUAL));
            return Collections.emptyList();
        });

        when(failingProvider.isEnabled()).thenReturn(false);

        ScanRun result = scanExecutionService.executeScan(TriggerType.SCHEDULED);
        assertEquals(ScanStatus.COMPLETED, result.getStatus());
    }

    private DiscoveredJobDto job(String title, String sourceRef) {
        DiscoveredJobDto jobDto = new DiscoveredJobDto();
        jobDto.setTitle(title);
        jobDto.setJobDescription("description");
        jobDto.setSource(JobSourceType.LINKEDIN_EMAIL);
        jobDto.setSourceRef(sourceRef);
        return jobDto;
    }

    private MatchResultDto rejected() {
        MatchResultDto result = new MatchResultDto();
        result.setMatchScore(BigDecimal.ZERO);
        result.setMatchStatus(MatchStatus.REJECTED);
        return result;
    }

    @Test
    @DisplayName("Should release the scan lock when the first database write fails")
    void testLockReleasedWhenFirstSaveFails() {
        reset(scanRunRepository);
        when(scanRunRepository.save(any(ScanRun.class))).thenThrow(new RuntimeException("database down"));

        assertThrows(JobFinderException.class, () -> scanExecutionService.executeScan(TriggerType.MANUAL));

        assertFalse(scanExecutionService.isScanInProgress());
    }

    @Test
    @DisplayName("Should keep going after one bad job and retry only its email")
    void testBadJobDoesNotStopOthers() {
        when(workingProvider.isEnabled()).thenReturn(true);
        when(workingProvider.getSourceType()).thenReturn(JobSourceType.LINKEDIN_EMAIL);
        when(failingProvider.isEnabled()).thenReturn(false);
        when(workingProvider.fetchJobs(any())).thenReturn(List.of(job("Bad", "email-1"), job("Good", "email-2")));
        when(deduplicationService.findDuplicate(any())).thenReturn(Optional.empty());
        when(resumeMatchingService.evaluateJob(any(), any(), any(), any())).thenReturn(rejected());
        when(jobStorageService.saveOrUpdateJob(any(), any(), any()))
                .thenThrow(new RuntimeException("title too long"))
                .thenReturn(new JobPosting());

        ScanRun result = scanExecutionService.executeScan(TriggerType.MANUAL);

        assertEquals(ScanStatus.COMPLETED, result.getStatus());
        assertEquals(1, result.getJobsRejected());
        assertEquals(1, result.getFailedJobSaves());
        assertTrue(result.getErrorMessage().contains("job 'Bad' failed: title too long"));
        verify(workingProvider).acknowledgeFailures(java.util.Map.of("email-1", "Job 'Bad' could not be saved: title too long"));
    }

    @Test
    @DisplayName("Should report FAILED when sources only produced errors")
    void testSwallowedSourceErrorsFailTheScan() {
        when(workingProvider.isEnabled()).thenReturn(true);
        when(workingProvider.getSourceType()).thenReturn(JobSourceType.LINKEDIN_EMAIL);
        when(failingProvider.isEnabled()).thenReturn(false);
        when(workingProvider.fetchJobs(any())).thenReturn(Collections.emptyList());
        when(workingProvider.consumeErrors()).thenReturn(List.of("token expired"));

        ScanRun result = scanExecutionService.executeScan(TriggerType.MANUAL);

        assertEquals(ScanStatus.FAILED, result.getStatus());
        assertTrue(result.getErrorMessage().contains("LINKEDIN_EMAIL failure: token expired"));
    }

    @Test
    @DisplayName("Should say so when no external job source is enabled")
    void testNoSourcesNote() {
        when(workingProvider.isEnabled()).thenReturn(true);
        when(workingProvider.getSourceType()).thenReturn(JobSourceType.MANUAL);
        when(failingProvider.isEnabled()).thenReturn(false);
        when(workingProvider.fetchJobs(any())).thenReturn(Collections.emptyList());

        ScanRun result = scanExecutionService.executeScan(TriggerType.MANUAL);

        assertEquals(ScanStatus.COMPLETED, result.getStatus());
        assertTrue(result.getErrorMessage().contains("No job sources are enabled"));
    }

    @Test
    @DisplayName("Should rescore unchanged jobs only when they were scored before the current resume")
    void testRescoresJobsScoredBeforeResume() {
        when(workingProvider.isEnabled()).thenReturn(true);
        when(workingProvider.getSourceType()).thenReturn(JobSourceType.LINKEDIN_EMAIL);
        when(failingProvider.isEnabled()).thenReturn(false);
        when(workingProvider.fetchJobs(any())).thenReturn(List.of(job("Old", null), job("Recent", null)));

        ResumeProfile profile = new ResumeProfile();
        profile.setCreatedAt(LocalDateTime.of(2026, 10, 30, 12, 0));
        when(resumeProfileService.getActiveProfile()).thenReturn(Optional.of(profile));

        JobPosting scoredBefore = new JobPosting();
        scoredBefore.setJobDescription("description");
        scoredBefore.setUpdatedAt(profile.getCreatedAt().minusDays(1));
        JobPosting scoredAfter = new JobPosting();
        scoredAfter.setJobDescription("description");
        scoredAfter.setUpdatedAt(profile.getCreatedAt().plusDays(1));

        when(deduplicationService.findDuplicate(any()))
                .thenReturn(Optional.of(scoredBefore))
                .thenReturn(Optional.of(scoredAfter));
        when(resumeMatchingService.evaluateJob(any(), any(), any(), any())).thenReturn(rejected());
        when(jobStorageService.saveOrUpdateJob(any(), any(), any())).thenReturn(new JobPosting());

        ScanRun result = scanExecutionService.executeScan(TriggerType.MANUAL);

        verify(resumeMatchingService, times(1)).evaluateJob(any(), any(), any(), any());
        assertEquals(1, result.getDuplicatesSkipped());
    }

    private MatchResultDto qualified() {
        MatchResultDto result = new MatchResultDto();
        result.setMatchScore(new BigDecimal("95"));
        result.setMatchStatus(MatchStatus.QUALIFIED);
        return result;
    }

    @Test
    @DisplayName("Should send an alert only for jobs that newly qualify")
    void testAlertsOnlyForNewMatches() {
        when(workingProvider.isEnabled()).thenReturn(true);
        when(workingProvider.getSourceType()).thenReturn(JobSourceType.LINKEDIN_EMAIL);
        when(failingProvider.isEnabled()).thenReturn(false);
        when(workingProvider.fetchJobs(any())).thenReturn(List.of(job("Brand new", null), job("Seen before", null)));
        when(resumeMatchingService.evaluateJob(any(), any(), any(), any())).thenReturn(qualified());

        JobPosting seenBefore = new JobPosting();
        seenBefore.setJobDescription("older description");
        seenBefore.setMatchStatus(MatchStatus.QUALIFIED);
        when(deduplicationService.findDuplicate(any()))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(seenBefore));

        JobPosting newJob = new JobPosting();
        when(jobStorageService.saveOrUpdateJob(any(), any(), any())).thenReturn(newJob, seenBefore);

        scanExecutionService.executeScan(TriggerType.MANUAL);

        verify(telegramNotifier).notifyNewMatches(List.of(newJob));
    }

    @Test
    @DisplayName("Should send an alert when a scan fails, and keep a failed alert in the scan notes")
    void testAlertsOnFailure() {
        when(workingProvider.isEnabled()).thenReturn(true);
        when(workingProvider.getSourceType()).thenReturn(JobSourceType.LINKEDIN_EMAIL);
        when(failingProvider.isEnabled()).thenReturn(false);
        when(workingProvider.fetchJobs(any())).thenThrow(new RuntimeException("token expired"));
        when(telegramNotifier.notifyScanFailed(any())).thenReturn(Optional.of("Telegram alert failed: HTTP 401"));

        ScanRun result = scanExecutionService.executeScan(TriggerType.MANUAL);

        assertEquals(ScanStatus.FAILED, result.getStatus());
        verify(telegramNotifier).notifyScanFailed(org.mockito.ArgumentMatchers.contains("token expired"));
        assertTrue(result.getErrorMessage().contains("Telegram alert failed"));
    }

    @Test
    @DisplayName("Should record FAILED and rethrow when a JVM Error occurs during scan")
    void testJvmErrorRecordedAsFailedAndRethrown() {
        when(workingProvider.isEnabled()).thenReturn(true);
        when(workingProvider.getSourceType()).thenReturn(JobSourceType.LINKEDIN_EMAIL);
        when(workingProvider.fetchJobs(any())).thenThrow(new OutOfMemoryError("heap exhausted"));

        java.util.List<ScanRun> savedSnapshots = new java.util.ArrayList<>();
        reset(scanRunRepository);
        when(scanRunRepository.save(any(ScanRun.class))).thenAnswer(inv -> {
            ScanRun r = inv.getArgument(0);
            r.setId(55L);
            savedSnapshots.add(r);
            return r;
        });

        OutOfMemoryError thrown = assertThrows(OutOfMemoryError.class,
                () -> scanExecutionService.executeScan(TriggerType.MANUAL));

        assertEquals("heap exhausted", thrown.getMessage());
        assertFalse(scanExecutionService.isScanInProgress());
        assertTrue(savedSnapshots.size() >= 2);
        ScanRun failed = savedSnapshots.get(savedSnapshots.size() - 1);
        assertEquals(ScanStatus.FAILED, failed.getStatus());
        assertNotNull(failed.getCompletedAt());
        assertTrue(failed.getErrorMessage().contains("OutOfMemoryError"));
    }

    @Test
    @DisplayName("Should emit heartbeats during scan and keep UTF-8 notes within MySQL TEXT byte limit")
    void testHeartbeatAndUtf8SafeNotesTruncation() {
        when(workingProvider.isEnabled()).thenReturn(true);
        when(workingProvider.getSourceType()).thenReturn(JobSourceType.LINKEDIN_EMAIL);

        reset(scanRunRepository);
        when(scanRunRepository.save(any(ScanRun.class))).thenAnswer(inv -> {
            ScanRun r = inv.getArgument(0);
            r.setId(77L);
            return r;
        });
        when(workingProvider.fetchJobs(any())).thenAnswer(inv -> {
            Thread.sleep(1300L);
            return Collections.emptyList();
        });
        String giantError = "\u20B9".repeat(30_000);
        when(workingProvider.consumeErrors()).thenReturn(List.of(giantError));

        // Configure 1s heartbeat only if real properties object is in use; verify heartbeat interaction cleanly
        com.smartjobfinder.config.JobFinderProperties fastProps = new com.smartjobfinder.config.JobFinderProperties();
        fastProps.getSchedule().setHeartbeatIntervalSeconds(1);
        ScanExecutionService fastHeartbeatService = new ScanExecutionService(
                List.of(workingProvider),
                resumeProfileService,
                resumeMatchingService,
                jobStorageService,
                outputFileService,
                scanRunRepository,
                deduplicationService,
                fastProps,
                telegramNotifier,
                enrichmentService,
                recoveryService
        );

        ScanRun result = fastHeartbeatService.executeScan(TriggerType.MANUAL);

        assertEquals(ScanStatus.FAILED, result.getStatus());
        verify(scanRunRepository, org.mockito.Mockito.atLeastOnce())
                .updateHeartbeat(org.mockito.ArgumentMatchers.eq(77L), any(LocalDateTime.class));
        assertTrue(result.getErrorMessage().getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 65_535);
    }
}
