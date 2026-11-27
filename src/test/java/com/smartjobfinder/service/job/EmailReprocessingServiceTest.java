package com.smartjobfinder.service.job;

import com.google.api.services.gmail.model.Message;
import com.google.api.services.gmail.model.MessagePart;
import com.google.api.services.gmail.model.MessagePartBody;
import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.MatchResultDto;
import com.smartjobfinder.entity.JobCorrectionAudit;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.entity.ProcessedEmail;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.GmailMessageStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.enums.WorkMode;
import com.smartjobfinder.integration.gmail.GmailClientService;
import com.smartjobfinder.integration.gmail.GmailQuotaException;
import com.smartjobfinder.integration.gmail.LinkedInEmailParser;
import com.smartjobfinder.repository.JobCorrectionAuditRepository;
import com.smartjobfinder.repository.JobPostingRepository;
import com.smartjobfinder.repository.ProcessedEmailRepository;
import com.smartjobfinder.service.matching.ResumeMatchingService;
import com.smartjobfinder.service.resume.ResumeProfileService;
import com.smartjobfinder.service.storage.JobStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailReprocessingServiceTest {

    @TempDir
    Path tempDir;

    @Mock
    private ProcessedEmailRepository emailRepository;
    @Mock
    private JobPostingRepository jobRepository;
    @Mock
    private JobCorrectionAuditRepository auditRepository;
    @Mock
    private GmailClientService gmail;
    @Mock
    private ResumeMatchingService matchingService;
    @Mock
    private JobStorageService storageService;
    @Mock
    private ResumeProfileService resumeProfileService;
    @Mock
    private PendingJobRecoveryService recoveryService;
    @Mock
    private PlatformTransactionManager transactionManager;

    private EmailReprocessingService service;

    @BeforeEach
    void setUp() {
        JobFinderProperties properties = new JobFinderProperties();
        properties.getOutput().setDirectory(tempDir.toString());
        lenient().when(resumeProfileService.getActiveProfile()).thenReturn(Optional.empty());
        lenient().when(recoveryService.candidateSkills(any())).thenReturn(List.of());
        service = new EmailReprocessingService(
                emailRepository,
                jobRepository,
                auditRepository,
                gmail,
                new LinkedInEmailParser(),
                matchingService,
                storageService,
                resumeProfileService,
                recoveryService,
                properties,
                transactionManager
        );
    }

    @Test
    @DisplayName("Dry-run should propose unmerged title/company/location changes and log conflicts without mutating DB")
    void testDryRunProposesWithoutMutation() throws Exception {
        ProcessedEmail email = processedEmail(10L, "msg-dry-run-1234", LocalDateTime.of(2026, 11, 20, 9, 0));
        when(emailRepository.findByStatusAndIdGreaterThanOrderByIdAsc(
                eq(GmailMessageStatus.PROCESSED), eq(0L), any(Pageable.class)))
                .thenReturn(List.of(email));

        when(gmail.getMessageDetails("msg-dry-run-1234")).thenReturn(htmlMessage("""
                <html><body>
                  <a href="https://www.linkedin.com/jobs/view/4028900001">
                    <div>Java Backend Developer</div>
                    <div>Acme Systems \u00B7 Chennai, Tamil Nadu \u00B7 Hybrid</div>
                  </a>
                  <a href="https://www.linkedin.com/jobs/view/4028900002">
                    <div>Spring Engineer</div>
                    <div>Beta Tech \u00B7 Bengaluru</div>
                  </a>
                </body></html>
                """));

        JobPosting fixable = jobPosting(101L, "4028900001",
                "Java Backend Developer Acme Systems \u00B7 Chennai",
                LinkedInEmailParser.UNKNOWN_COMPANY, "Chennai", MatchStatus.REJECTED);
        JobPosting conflicting = jobPosting(102L, "4028900002",
                "Spring Engineer", "Existing Real Co", "Noida", MatchStatus.REJECTED);

        when(jobRepository.findBySourceAndExternalJobId("LINKEDIN_EMAIL", "4028900001")).thenReturn(Optional.of(fixable));
        when(jobRepository.findBySourceAndExternalJobId("LINKEDIN_EMAIL", "4028900002")).thenReturn(Optional.of(conflicting));

        MatchResultDto qualified = new MatchResultDto();
        qualified.setMatchScore(new BigDecimal("92"));
        qualified.setMatchStatus(MatchStatus.QUALIFIED);
        MatchResultDto rejected = new MatchResultDto();
        rejected.setMatchScore(new BigDecimal("20"));
        rejected.setMatchStatus(MatchStatus.REJECTED);

        when(matchingService.evaluateJob(any(), any(), any(), any())).thenReturn(qualified, rejected);

        EmailReprocessingService.ReprocessReport report = service.reprocess(false, 50, 0L);

        assertFalse(report.applied());
        assertEquals(1, report.emailsRead());
        assertEquals(2, report.jobsParsed());
        assertEquals(2, report.existingRecordsMatched());
        assertEquals(1, report.recordsCorrected());
        assertEquals(4, report.fieldsChanged());
        assertEquals(1, report.matchStatusChanges());
        assertEquals(2, report.conflicts());
        assertTrue(report.finished());
        assertEquals(10L, report.nextAfterId());

        verify(auditRepository, never()).save(any());
        verify(storageService, never()).updateExistingJob(any(), any(), any(), any());
        assertNotNull(report.reportFile());
        String csv = Files.readString(Path.of(report.reportFile()));
        assertTrue(csv.contains("would change"));
        assertTrue(csv.contains("CONFLICT_company"));
    }

    @Test
    @DisplayName("Apply mode should persist field changes, update storage and record JobCorrectionAudit rows")
    void testApplyPersistsCorrectionsAndAudits() throws Exception {
        ProcessedEmail email = processedEmail(15L, "msg-apply-5678", LocalDateTime.of(2026, 11, 21, 9, 0));
        when(emailRepository.findByStatusAndIdGreaterThanOrderByIdAsc(
                eq(GmailMessageStatus.PROCESSED), eq(0L), any(Pageable.class)))
                .thenReturn(List.of(email));

        when(gmail.getMessageDetails("msg-apply-5678")).thenReturn(htmlMessage("""
                <html><body>
                  <a href="https://www.linkedin.com/jobs/view/4028900099">
                    <div>Java Backend Developer</div>
                    <div>Acme Systems \u00B7 Chennai \u00B7 Remote</div>
                  </a>
                </body></html>
                """));

        JobPosting stored = jobPosting(201L, "4028900099",
                "Java Backend Developer", LinkedInEmailParser.UNKNOWN_COMPANY,
                LinkedInEmailParser.UNKNOWN_LOCATION, MatchStatus.REJECTED);

        when(jobRepository.findBySourceAndExternalJobId("LINKEDIN_EMAIL", "4028900099")).thenReturn(Optional.of(stored));
        when(jobRepository.findById(201L)).thenReturn(Optional.of(stored));

        MatchResultDto qualified = new MatchResultDto();
        qualified.setMatchScore(new BigDecimal("94"));
        qualified.setMatchStatus(MatchStatus.QUALIFIED);
        when(matchingService.evaluateJob(any(), any(), any(), any())).thenReturn(qualified);

        EmailReprocessingService.ReprocessReport report = service.reprocess(true, 10, 0L);

        assertTrue(report.applied());
        assertEquals(1, report.recordsCorrected());
        assertEquals(1, report.matchStatusChanges());
        verify(storageService).updateExistingJob(eq(201L), any(), eq(qualified), isNull());

        ArgumentCaptor<JobCorrectionAudit> captor = ArgumentCaptor.forClass(JobCorrectionAudit.class);
        verify(auditRepository, times(4)).save(captor.capture());
        List<String> fields = captor.getAllValues().stream().map(JobCorrectionAudit::getFieldName).toList();
        assertTrue(fields.containsAll(List.of("company", "location", "work_mode", "match_status")));
    }

    @Test
    @DisplayName("Should stop cleanly on GmailQuotaException and preserve checkpoint cursor")
    void testStopsOnGmailQuota() throws Exception {
        ProcessedEmail first = processedEmail(20L, "msg-ok-0001", LocalDateTime.of(2026, 11, 22, 8, 0));
        ProcessedEmail second = processedEmail(21L, "msg-quota-0002", LocalDateTime.of(2026, 11, 22, 9, 0));
        when(emailRepository.findByStatusAndIdGreaterThanOrderByIdAsc(
                eq(GmailMessageStatus.PROCESSED), eq(10L), any(Pageable.class)))
                .thenReturn(List.of(first, second));

        when(gmail.getMessageDetails("msg-ok-0001")).thenReturn(htmlMessage("<html><body></body></html>"));
        when(gmail.getMessageDetails("msg-quota-0002"))
                .thenThrow(new GmailQuotaException("quota", Instant.parse("2026-11-26T18:00:00Z"), null));

        EmailReprocessingService.ReprocessReport report = service.reprocess(false, 10, 10L);

        assertEquals(1, report.emailsRead());
        assertFalse(report.finished());
        assertEquals(20L, report.nextAfterId());
        assertNotNull(report.stoppedReason());
        assertTrue(report.stoppedReason().contains("Gmail quota reached"));
    }

    private static ProcessedEmail processedEmail(Long id, String messageId, LocalDateTime receivedAt) {
        ProcessedEmail email = new ProcessedEmail();
        email.setId(id);
        email.setMessageId(messageId);
        email.setStatus(GmailMessageStatus.PROCESSED);
        email.setReceivedAt(receivedAt);
        return email;
    }

    private static JobPosting jobPosting(Long id, String extId, String title, String company,
                                         String location, MatchStatus status) {
        JobPosting job = new JobPosting();
        job.setId(id);
        job.setSource("LINKEDIN_EMAIL");
        job.setExternalJobId(extId);
        job.setTitle(title);
        job.setCompany(company);
        job.setLocation(location);
        job.setWorkMode(WorkMode.UNKNOWN);
        job.setMatchStatus(status);
        job.setDescriptionStatus(DescriptionStatus.DESCRIPTION_AVAILABLE);
        job.setOriginalUrl("https://www.linkedin.com/jobs/view/" + extId);
        job.setNormalizedUrl("https://www.linkedin.com/jobs/view/" + extId);
        job.setJobDescription("Build Java 17 and Spring Boot backend services with MySQL.");
        return job;
    }

    private static Message htmlMessage(String html) {
        String encoded = Base64.getUrlEncoder().encodeToString(html.getBytes(StandardCharsets.UTF_8));
        return new Message().setPayload(new MessagePart()
                .setMimeType("text/html")
                .setBody(new MessagePartBody().setData(encoded)));
    }
}
