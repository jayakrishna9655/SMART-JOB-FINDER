package com.smartjobfinder.controller;

import com.smartjobfinder.exception.JobFinderException;
import com.smartjobfinder.integration.gmail.LinkedInEmailParser;
import com.smartjobfinder.repository.JobPostingRepository;
import com.smartjobfinder.service.job.EmailReprocessingService;
import com.smartjobfinder.service.job.ScanExecutionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.function.Supplier;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AdminControllerTest {

    @Mock
    private EmailReprocessingService reprocessingService;

    @Mock
    private ScanExecutionService scanExecutionService;

    @Mock
    private JobPostingRepository jobRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(
                new AdminController(reprocessingService, scanExecutionService, jobRepository)
        ).build();
    }

    @Test
    @DisplayName("Should reject invalid mode or unconfirmed apply requests")
    void testValidationErrors() throws Exception {
        mockMvc.perform(post("/api/admin/reprocess-emails").param("mode", "weird"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(post("/api/admin/reprocess-emails").param("mode", "apply"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("Should execute dry-run reprocessing and report results")
    void testDryRunSuccess() throws Exception {
        EmailReprocessingService.ReprocessReport report = new EmailReprocessingService.ReprocessReport(
                "run-1", false, 5, 12, 10, 4, 6, 1, 1, 2, 0, 10, true, 55L, null, "output/reprocess-dry-run.csv"
        );
        when(scanExecutionService.runWhileNoScan(any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());
        when(reprocessingService.reprocess(false, 25, 10L)).thenReturn(report);

        mockMvc.perform(post("/api/admin/reprocess-emails")
                        .param("mode", "dry-run")
                        .param("limit", "25")
                        .param("afterId", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.report.runId").value("run-1"))
                .andExpect(jsonPath("$.report.applied").value(false))
                .andExpect(jsonPath("$.report.recordsCorrected").value(4));
    }

    @Test
    @DisplayName("Should return 409 Conflict if a scan is currently running")
    void testConflictDuringActiveScan() throws Exception {
        when(scanExecutionService.runWhileNoScan(any()))
                .thenThrow(new JobFinderException("A scan is running. Try again when it has finished."));

        mockMvc.perform(post("/api/admin/reprocess-emails").param("mode", "dry-run"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("Should expose extraction quality metrics from repository counts")
    void testExtractionQuality() throws Exception {
        when(jobRepository.countBySource("LINKEDIN_EMAIL")).thenReturn(100L);
        when(jobRepository.countBySourceAndCompany("LINKEDIN_EMAIL", LinkedInEmailParser.UNKNOWN_COMPANY)).thenReturn(20L);
        when(jobRepository.countMergedTitles("LINKEDIN_EMAIL", "%\u00B7%")).thenReturn(5L);
        when(jobRepository.countBySourceAndLocation("LINKEDIN_EMAIL", LinkedInEmailParser.UNKNOWN_LOCATION)).thenReturn(10L);

        mockMvc.perform(get("/api/admin/extraction-quality"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linkedInJobs").value(100))
                .andExpect(jsonPath("$.jobsWithCompany").value(80))
                .andExpect(jsonPath("$.jobsWithUnknownCompany").value(20))
                .andExpect(jsonPath("$.jobsWithSeparatedTitle").value(95))
                .andExpect(jsonPath("$.jobsWithMergedCardTitle").value(5))
                .andExpect(jsonPath("$.jobsWithLocation").value(90))
                .andExpect(jsonPath("$.jobsWithUnknownLocation").value(10));
    }
}
