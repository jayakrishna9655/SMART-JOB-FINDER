package com.smartjobfinder.integration.gmail;

import com.google.api.services.gmail.model.Message;
import com.google.api.services.gmail.model.MessagePart;
import com.google.api.services.gmail.model.MessagePartBody;
import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.GmailMessageStatus;
import com.smartjobfinder.enums.TriggerType;
import com.smartjobfinder.repository.JobPostingRepository;
import com.smartjobfinder.repository.ProcessedEmailRepository;
import com.smartjobfinder.service.job.PendingJobRecoveryService;
import com.smartjobfinder.service.job.ScanExecutionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Real scan, parser and database (H2); only Gmail is mocked. Nothing leaves the PC. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:gmailcheckpoints;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
class GmailCheckpointIntegrationTest {

    @MockitoBean
    private GmailClientService gmail;

    @Autowired
    private ScanExecutionService scanExecutionService;

    @Autowired
    private LinkedInEmailParser parser;

    @Autowired
    private ProcessedEmailRepository emails;

    @Autowired
    private JobPostingRepository jobs;

    @Autowired
    private PendingJobRecoveryService recoveryService;

    @BeforeEach
    void setUp() {
        jobs.deleteAll();
        emails.deleteAll();
        when(gmail.isConfigured()).thenReturn(true);
        when(gmail.usage()).thenReturn(new GmailClientService.GmailUsage(0, 0, 0, 0));
    }

    /** An alert email with two jobs whose LinkedIn IDs start with the given prefix. */
    private static Message alertEmail(String id, int jobPrefix) {
        String html = """
                <table>
                  <tr><td><a href="https://www.linkedin.com/comm/jobs/view/%d1/">Java Developer</a><p>Acme Corp · Chennai</p></td></tr>
                  <tr><td><a href="https://www.linkedin.com/comm/jobs/view/%d2/">Spring Boot Developer</a><p>Globex · Pune</p></td></tr>
                </table>
                """.formatted(jobPrefix, jobPrefix);
        MessagePart body = new MessagePart().setMimeType("text/html")
                .setBody(new MessagePartBody().setData(Base64.getUrlEncoder().encodeToString(html.getBytes(StandardCharsets.UTF_8))));
        return new Message().setId(id).setInternalDate(System.currentTimeMillis()).setPayload(body);
    }

    private void listInGmail(String... ids) {
        when(gmail.fetchMessages(anyString(), anyLong())).thenReturn(java.util.Arrays.stream(ids).map(i -> new Message().setId(i)).toList());
    }

    private GmailMessageStatus status(String id) {
        return emails.findByMessageId(id).orElseThrow().getStatus();
    }

    @Test
    @DisplayName("A scan stopped by the Gmail quota keeps its work, and the next scan finishes without duplicates")
    void testResumeAfterQuotaInterruption() {
        listInGmail("e1", "e2", "e3");
        when(gmail.getMessageDetails("e1")).thenReturn(alertEmail("e1", 10));
        when(gmail.getMessageDetails("e2"))
                .thenThrow(new GmailQuotaException("Gmail quota reached (HTTP 403)", Instant.now().plusSeconds(60), null))
                .thenReturn(alertEmail("e2", 20));
        when(gmail.getMessageDetails("e3")).thenReturn(alertEmail("e3", 30));

        ScanRun first = scanExecutionService.executeScan(TriggerType.MANUAL);

        assertEquals(2, jobs.count());
        assertEquals(GmailMessageStatus.PROCESSED, status("e1"));
        assertEquals(GmailMessageStatus.DISCOVERED, status("e2"));
        assertEquals(GmailMessageStatus.DISCOVERED, status("e3"));
        assertEquals(2, first.getGmailMessagesPending());
        assertTrue(first.getErrorMessage().contains("Gmail quota reached"));
        verify(gmail, never()).getMessageDetails("e3");

        ScanRun second = scanExecutionService.executeScan(TriggerType.SCHEDULED);

        assertEquals(6, jobs.count());
        assertEquals(List.of(GmailMessageStatus.PROCESSED, GmailMessageStatus.PROCESSED, GmailMessageStatus.PROCESSED), List.of(status("e1"), status("e2"), status("e3")));
        assertEquals(1, second.getGmailMessagesSkipped());
        assertEquals(0, second.getGmailMessagesPending());
        verify(gmail, times(1)).getMessageDetails("e1");

        ScanRun third = scanExecutionService.executeScan(TriggerType.MANUAL);

        assertEquals(6, jobs.count());
        assertEquals(3, third.getGmailMessagesSkipped());
        assertEquals(0, third.getGmailMessagesFetched());
        verify(gmail, times(1)).getMessageDetails("e3");
    }

    @Test
    @DisplayName("After a restart in the middle of a scan, a fetched email is read again and its jobs are not duplicated")
    void testRecoveryAfterRestart() {
        listInGmail("e4");
        when(gmail.getMessageDetails("e4")).thenReturn(alertEmail("e4", 40));

        // First run: the email is read and its jobs saved, then the app stops before marking the email done
        LinkedInEmailJobSource beforeRestart = new LinkedInEmailJobSource(gmail, parser, emails);
        List<DiscoveredJobDto> found = beforeRestart.fetchJobs(null);
        assertEquals(2, found.size());
        assertEquals(GmailMessageStatus.FETCHED, status("e4"));
        scanExecutionService.executeScan(TriggerType.MANUAL);

        assertEquals(2, jobs.count());
        assertEquals(GmailMessageStatus.PROCESSED, status("e4"));
        verify(gmail, times(2)).getMessageDetails("e4");
    }

    @Test
    @DisplayName("Reading an email again never overwrites a pasted description or its score")
    void testExistingJobsAreProtected() {
        listInGmail("e5");
        when(gmail.getMessageDetails("e5")).thenReturn(alertEmail("e5", 50));
        scanExecutionService.executeScan(TriggerType.MANUAL);
        JobPosting job = jobs.findAll().stream().filter(j -> j.getExternalJobId().equals("501")).findFirst().orElseThrow();
        String description = "Java Backend Developer in Chennai. Build REST APIs with Java, Spring Boot, Microservices and MySQL. "
                + "Requires 1-3 years of experience. Work 5 days a week.";
        JobPosting pasted = recoveryService.applyManualDescription(job.getId(), description, null, null);

        // The same email is listed again after its checkpoint was lost
        emails.deleteAll();
        scanExecutionService.executeScan(TriggerType.MANUAL);

        JobPosting after = jobs.findById(job.getId()).orElseThrow();
        assertEquals(2, jobs.count());
        assertEquals(description, after.getJobDescription());
        assertEquals(DescriptionStatus.DESCRIPTION_AVAILABLE, after.getDescriptionStatus());
        assertEquals(DescriptionSource.MANUAL, after.getDescriptionSource());
        assertEquals(0, pasted.getMatchScore().compareTo(after.getMatchScore()));
        assertEquals(pasted.getMatchStatus(), after.getMatchStatus());
    }
}
