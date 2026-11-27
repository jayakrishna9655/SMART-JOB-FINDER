package com.smartjobfinder.controller;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.ScanStatus;
import com.smartjobfinder.enums.TriggerType;
import com.smartjobfinder.integration.gmail.GmailClientService;
import com.smartjobfinder.integration.manual.ManualJobSource;
import com.smartjobfinder.repository.JobPostingRepository;
import com.smartjobfinder.repository.ScanRunRepository;
import com.smartjobfinder.service.job.PendingJobRecoveryService;
import com.smartjobfinder.service.job.ScanExecutionService;
import com.smartjobfinder.service.resume.ResumeProfileService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class ApiControllerV9MetricsTest {

    @Mock
    private ScanExecutionService scanExecutionService;
    @Mock
    private ScanRunRepository scanRunRepository;
    @Mock
    private JobPostingRepository jobPostingRepository;
    @Mock
    private ResumeProfileService resumeProfileService;
    @Mock
    private ManualJobSource manualJobSource;
    @Mock
    private GmailClientService gmailClientService;
    @Mock
    private PendingJobRecoveryService recoveryService;

    @Test
    @DisplayName("POST /api/scan/run should return full V9 scan metrics")
    void testScanRunResponseIncludesAllV9Metrics() throws Exception {
        ScanRun run = new ScanRun();
        run.setId(99L);
        run.setStatus(ScanStatus.COMPLETED);
        run.setEmailsRetrieved(5);
        run.setGmailIdsDiscovered(5);
        run.setGmailMessagesFetched(5);
        run.setGmailMessagesProcessed(4);
        run.setGmailMessagesSkipped(1);
        run.setGmailMessagesPending(0);
        run.setGmailFullRequests(4);
        run.setGmailQuotaUnits(20);
        run.setGmailRateLimitErrors(0);
        run.setJobsDiscovered(12);
        run.setJobsEnrichedGreenhouse(2);
        run.setJobsEnrichedLever(1);
        run.setJobsEnrichedCompany(0);
        run.setJobsEnrichedSmartRecruiters(3);
        run.setJobsRecovered(1);
        run.setJobsAwaitingDescription(2);
        run.setTotalJobsStored(500);
        run.setTotalJobsAwaitingDescription(40);
        run.setJobsNewlyPending(1);
        run.setFailedJobSaves(0);
        run.setJobsWithCompany(11);
        run.setJobsUnknownCompany(1);
        run.setJobsTitleSeparated(12);
        run.setJobsWithLocation(10);
        run.setEmailsIgnoredNonJob(1);
        run.setDuplicatesSkipped(2);
        run.setJobsQualified(1);
        run.setJobsNearMiss(3);
        run.setJobsManualReview(1);
        run.setJobsRejected(5);

        when(scanExecutionService.executeScan(TriggerType.MANUAL)).thenReturn(run);

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ApiController(
                scanExecutionService,
                scanRunRepository,
                jobPostingRepository,
                resumeProfileService,
                new JobFinderProperties(),
                manualJobSource,
                gmailClientService,
                recoveryService
        )).build();

        mockMvc.perform(post("/api/scan/run"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(greaterThanOrEqualTo(34)))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.scanRunId").value(99))
                .andExpect(jsonPath("$.enrichedSmartRecruiters").value(3))
                .andExpect(jsonPath("$.jobsDiscoveredThisScan").value(12))
                .andExpect(jsonPath("$.totalJobsStored").value(500))
                .andExpect(jsonPath("$.totalJobsAwaitingDescription").value(40))
                .andExpect(jsonPath("$.jobsNewlyPending").value(1))
                .andExpect(jsonPath("$.failedJobSaves").value(0))
                .andExpect(jsonPath("$.jobsWithCompany").value(11))
                .andExpect(jsonPath("$.jobsUnknownCompany").value(1))
                .andExpect(jsonPath("$.jobsTitleSeparated").value(12))
                .andExpect(jsonPath("$.jobsWithLocation").value(10))
                .andExpect(jsonPath("$.emailsIgnoredNonJob").value(1));
    }

    @Test
    @DisplayName("GET /api/health should report DB scan counts, last status and heartbeat accurately")
    void testHealthReportsInterruptedAndHeartbeatState() throws Exception {
        ScanRun last = new ScanRun();
        last.setId(16L);
        last.setStatus(com.smartjobfinder.enums.ScanStatus.INTERRUPTED);
        java.time.LocalDateTime started = java.time.LocalDateTime.of(2026, 11, 2, 21, 12, 0);
        last.setStartedAt(started);
        last.setLastHeartbeatAt(null);

        when(scanExecutionService.isScanInProgress()).thenReturn(false);
        when(scanExecutionService.getActiveScanRunId()).thenReturn(null);
        when(scanRunRepository.findFirstByOrderByStartedAtDesc()).thenReturn(java.util.Optional.of(last));
        when(scanRunRepository.countByStatus(com.smartjobfinder.enums.ScanStatus.IN_PROGRESS)).thenReturn(0L);
        when(scanRunRepository.countByStatus(com.smartjobfinder.enums.ScanStatus.INTERRUPTED)).thenReturn(1L);
        when(resumeProfileService.getActiveProfile()).thenReturn(java.util.Optional.empty());

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ApiController(
                scanExecutionService,
                scanRunRepository,
                jobPostingRepository,
                resumeProfileService,
                new JobFinderProperties(),
                manualJobSource,
                gmailClientService,
                recoveryService
        )).build();

        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.scanInProgress").value(false))
                .andExpect(jsonPath("$.activeScanRunId").value(nullValue()))
                .andExpect(jsonPath("$.inProgressScansInDb").value(0))
                .andExpect(jsonPath("$.interruptedScansCount").value(1))
                .andExpect(jsonPath("$.lastScanId").value(16))
                .andExpect(jsonPath("$.lastScanStatus").value("INTERRUPTED"));
    }

    @Test
    @DisplayName("POST /api/resume/upload should return HTTP 400 on InvalidFileException")
    void testInvalidResumeUploadReturnsHttp400() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ApiController(
                scanExecutionService,
                scanRunRepository,
                jobPostingRepository,
                resumeProfileService,
                new JobFinderProperties(),
                manualJobSource,
                gmailClientService,
                recoveryService
        )).build();

        org.springframework.mock.web.MockMultipartFile emptyFile =
                new org.springframework.mock.web.MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);
        mockMvc.perform(multipart("/api/resume/upload").file(emptyFile))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Uploaded file cannot be empty"));

        org.springframework.mock.web.MockMultipartFile badExt =
                new org.springframework.mock.web.MockMultipartFile("file", "notes.txt", "text/plain", "hello".getBytes());
        when(resumeProfileService.processAndSaveResume(any(), any()))
                .thenThrow(new com.smartjobfinder.exception.InvalidFileException("Unsupported resume file format for: notes.txt"));
        mockMvc.perform(multipart("/api/resume/upload").file(badExt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }
}
