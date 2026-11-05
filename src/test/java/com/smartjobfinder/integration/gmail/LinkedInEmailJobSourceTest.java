package com.smartjobfinder.integration.gmail;

import com.google.api.services.gmail.model.Message;
import com.google.api.services.gmail.model.MessagePart;
import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.entity.ProcessedEmail;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.GmailMessageStatus;
import com.smartjobfinder.enums.TriggerType;
import com.smartjobfinder.exception.JobFinderException;
import com.smartjobfinder.repository.ProcessedEmailRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** The email source with a mocked Gmail and an in-memory checkpoint store. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LinkedInEmailJobSourceTest {

    @Mock
    private GmailClientService gmailClientService;

    @Mock
    private LinkedInEmailParser parser;

    @Mock
    private ProcessedEmailRepository repository;

    private final Map<String, ProcessedEmail> store = new LinkedHashMap<>();
    private final AtomicInteger jobIds = new AtomicInteger();
    private LinkedInEmailJobSource source;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        source = new LinkedInEmailJobSource(gmailClientService, parser, repository);
        when(gmailClientService.isConfigured()).thenReturn(true);
        when(gmailClientService.usage()).thenReturn(new GmailClientService.GmailUsage(0, 0, 0, 0));
        when(repository.findByMessageIdIn(any())).thenAnswer(call -> ((Collection<String>) call.getArgument(0)).stream()
                .filter(store::containsKey).map(store::get).toList());
        when(repository.save(any(ProcessedEmail.class))).thenAnswer(call -> {
            ProcessedEmail email = call.getArgument(0);
            store.put(email.getMessageId(), email);
            return email;
        });
        when(repository.saveAll(any())).thenAnswer(call -> {
            for (ProcessedEmail email : (Iterable<ProcessedEmail>) call.getArgument(0)) {
                store.put(email.getMessageId(), email);
            }
            return call.getArgument(0);
        });
        when(repository.countByStatusIn(any())).thenAnswer(call -> store.values().stream()
                .filter(e -> ((Collection<GmailMessageStatus>) call.getArgument(0)).contains(e.getStatus())).count());
        when(parser.parseEmail(any(), any())).thenAnswer(call -> {
            DiscoveredJobDto job = new DiscoveredJobDto();
            job.setExternalJobId("job-" + jobIds.incrementAndGet());
            return List.of(job);
        });
    }

    private void listEmails(String... ids) {
        when(gmailClientService.fetchMessages(anyString(), anyLong()))
                .thenReturn(java.util.Arrays.stream(ids).map(id -> new Message().setId(id)).toList());
        for (String id : ids) {
            when(gmailClientService.getMessageDetails(id)).thenReturn(new Message().setId(id).setPayload(new MessagePart()));
        }
    }

    private GmailMessageStatus status(String id) {
        return store.get(id).getStatus();
    }

    @Test
    @DisplayName("An email becomes PROCESSED only after its jobs are saved")
    void testProcessedOnlyAfterAcknowledge() {
        listEmails("email-1");

        List<DiscoveredJobDto> jobs = source.fetchJobs(null);

        assertEquals("email-1", jobs.get(0).getSourceRef());
        assertEquals(GmailMessageStatus.FETCHED, status("email-1"));

        source.acknowledge(Set.of());
        assertEquals(GmailMessageStatus.PROCESSED, status("email-1"));
        assertNotNull(store.get("email-1").getProcessedAt());
    }

    @Test
    @DisplayName("An email with a job that failed to save stays waiting for the next scan")
    void testFailedEmailIsRetried() {
        listEmails("email-1", "email-2");

        source.fetchJobs(null);
        source.acknowledge(Set.of("email-1"));

        assertEquals(GmailMessageStatus.FAILED_RETRYABLE, status("email-1"));
        assertEquals(GmailMessageStatus.PROCESSED, status("email-2"));
    }

    @Test
    @DisplayName("Already processed emails are never fetched again, and each email is fetched once per scan")
    void testProcessedEmailsAreSkipped() {
        store.put("old", new ProcessedEmail("old", "Alert", "LinkedIn", null, 2));
        listEmails("old", "new", "new");

        source.fetchJobs(null);
        source.acknowledge(Set.of());

        verify(gmailClientService, never()).getMessageDetails("old");
        verify(gmailClientService, times(1)).getMessageDetails("new");
        ScanRun run = new ScanRun(TriggerType.MANUAL);
        source.contributeTo(run);
        assertEquals(1, run.getGmailMessagesSkipped());
        assertEquals(1, run.getGmailMessagesFetched());
        assertEquals(1, run.getGmailMessagesProcessed());
        assertEquals(0, run.getGmailMessagesPending());
    }

    @Test
    @DisplayName("Emails are fetched one at a time, in Gmail's newest-first order")
    void testSequentialFetching() {
        listEmails("a", "b", "c");
        AtomicInteger running = new AtomicInteger();
        List<String> order = new ArrayList<>();
        when(gmailClientService.getMessageDetails(anyString())).thenAnswer(call -> {
            assertEquals(1, running.incrementAndGet(), "two fetches at once");
            order.add(call.getArgument(0));
            running.decrementAndGet();
            return new Message().setId(call.getArgument(0)).setPayload(new MessagePart());
        });

        source.fetchJobs(null);

        assertEquals(List.of("a", "b", "c"), order);
    }

    @Test
    @DisplayName("A Gmail quota error stops fetching, keeps the work done, and leaves the rest waiting")
    void testQuotaStopsFetching() {
        listEmails("a", "b", "c");
        when(gmailClientService.getMessageDetails("b"))
                .thenThrow(new GmailQuotaException("quota", Instant.now().plusSeconds(60), null));

        List<DiscoveredJobDto> jobs = source.fetchJobs(null);
        source.acknowledge(Set.of());

        assertEquals(1, jobs.size());
        verify(gmailClientService, never()).getMessageDetails("c");
        assertEquals(GmailMessageStatus.PROCESSED, status("a"));
        assertEquals(GmailMessageStatus.DISCOVERED, status("b"));
        assertEquals(GmailMessageStatus.DISCOVERED, status("c"));
        assertTrue(source.consumeErrors().get(0).startsWith("Gmail quota reached"));
    }

    @Test
    @DisplayName("An email that gives no jobs is retried, then given up after three reads")
    void testEmailWithoutJobs() {
        listEmails("empty");
        when(parser.parseEmail(any(), any())).thenReturn(List.of());

        for (int scan = 1; scan <= 3; scan++) {
            source.fetchJobs(null);
            source.acknowledge(Set.of());
            assertEquals(scan < 3 ? GmailMessageStatus.FAILED_RETRYABLE : GmailMessageStatus.FAILED_PERMANENT, status("empty"));
        }
        source.fetchJobs(null);
        verify(gmailClientService, times(3)).getMessageDetails("empty");
    }

    @Test
    @DisplayName("An email deleted from Gmail is marked FAILED_PERMANENT and not asked for again")
    void testDeletedEmail() {
        listEmails("gone");
        when(gmailClientService.getMessageDetails("gone")).thenThrow(new GmailMessageGoneException("gone", null));

        source.fetchJobs(null);
        source.fetchJobs(null);

        assertEquals(GmailMessageStatus.FAILED_PERMANENT, status("gone"));
        verify(gmailClientService, times(1)).getMessageDetails("gone");
    }

    @Test
    @DisplayName("Should report when Gmail has no alert emails")
    void testNoEmailsIsReported() {
        when(gmailClientService.fetchMessages(anyString(), anyLong())).thenReturn(List.of());

        assertTrue(source.fetchJobs(null).isEmpty());

        assertTrue(source.consumeErrors().get(0).contains("No LinkedIn alert emails found"));
    }

    @Test
    @DisplayName("Should read unprocessed alert emails of any age, so waiting jobs are not lost")
    void testQueryHasNoAgeLimit() {
        when(gmailClientService.fetchMessages(anyString(), anyLong())).thenReturn(List.of());

        source.fetchJobs(java.time.LocalDateTime.of(2026, 11, 1, 5, 30));

        verify(gmailClientService).fetchMessages("from:jobalerts-noreply@linkedin.com", LinkedInEmailJobSource.MAX_EMAILS_LISTED);
    }

    @Test
    @DisplayName("Should report Gmail failures instead of returning an empty result silently")
    void testGmailFailureIsReported() {
        when(gmailClientService.fetchMessages(anyString(), anyLong()))
                .thenThrow(new JobFinderException("token expired"));

        assertTrue(source.fetchJobs(null).isEmpty());

        assertEquals(List.of("token expired"), source.consumeErrors());
        assertTrue(source.consumeErrors().isEmpty());
    }
}
