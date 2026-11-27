package com.smartjobfinder.integration.gmail;

import com.google.api.services.gmail.model.Message;
import com.google.api.services.gmail.model.MessagePartHeader;
import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.entity.ProcessedEmail;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.GmailMessageStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.integration.JobSourceProvider;
import com.smartjobfinder.repository.ProcessedEmailRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Reads LinkedIn job alert emails through the read-only Gmail API. It makes no requests to LinkedIn:
 * each job keeps the email's title, company, location, preview and link, and its full description
 * is looked up later in the configured description sources.
 *
 * Every email has a saved checkpoint (see GmailMessageStatus). An email becomes PROCESSED only after its
 * jobs are saved, so a scan stopped by a Gmail quota, an error or a restart loses nothing and resumes later.
 */
@Component
public class LinkedInEmailJobSource implements JobSourceProvider {

    private static final Logger log = LoggerFactory.getLogger(LinkedInEmailJobSource.class);
    private static final String DEFAULT_QUERY = "from:jobalerts-noreply@linkedin.com";
    private static final ZoneId ZONE_KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("d MMM h:mm a", Locale.ENGLISH);
    private static final List<GmailMessageStatus> WAITING = List.of(
            GmailMessageStatus.DISCOVERED, GmailMessageStatus.FETCHED, GmailMessageStatus.FAILED_RETRYABLE);
    /** Alert email IDs listed per scan, across Gmail's pages. Listing is cheap; processed ones are skipped. */
    static final int MAX_EMAILS_LISTED = 5000;
    /** Unprocessed emails opened per scan; the rest stay waiting and are read on the next scan. */
    static final int MAX_EMAILS_READ_PER_SCAN = 300;
    /** An email that keeps giving no jobs is given up after this many reads. */
    static final int MAX_ATTEMPTS_WITHOUT_JOBS = 3;
    /** Stop opening emails after this many failures in a row, such as a lost connection. */
    private static final int MAX_FAILURES_IN_A_ROW = 3;
    private static final int ID_LOOKUP_BATCH = 500;

    private final GmailClientService gmailClientService;
    private final LinkedInEmailParser linkedInEmailParser;
    private final ProcessedEmailRepository processedEmailRepository;
    private final List<String> errors = new CopyOnWriteArrayList<>();
    /** Emails read this scan whose jobs are not saved yet. */
    private final List<ProcessedEmail> fetchedEmails = new CopyOnWriteArrayList<>();

    private int idsDiscovered;
    private int skipped;
    private int fetched;
    private int processed;
    private int ignoredNonJob;
    private int jobsWithCompany;
    private int jobsUnknownCompany;
    private int titlesSeparated;
    private int jobsWithLocation;

    public LinkedInEmailJobSource(GmailClientService gmailClientService,
                                  LinkedInEmailParser linkedInEmailParser,
                                  ProcessedEmailRepository processedEmailRepository) {
        this.gmailClientService = gmailClientService;
        this.linkedInEmailParser = linkedInEmailParser;
        this.processedEmailRepository = processedEmailRepository;
    }

    @Override
    public JobSourceType getSourceType() {
        return JobSourceType.LINKEDIN_EMAIL;
    }

    @Override
    public boolean isEnabled() {
        return gmailClientService.isConfigured();
    }

    @Override
    public List<String> consumeErrors() {
        List<String> current = new ArrayList<>(errors);
        errors.clear();
        return current;
    }

    @Override
    public int consumeItemsRead() {
        return fetched;
    }

    /** Marks emails PROCESSED now that their jobs are saved; emails with a failed job stay waiting. */
    @Override
    public void acknowledge(Set<String> failedSourceRefs) {
        Map<String, String> reasons = new HashMap<>();
        failedSourceRefs.forEach(ref -> reasons.put(ref, "A job from this email could not be saved"));
        acknowledgeFailures(reasons);
    }

    @Override
    public void acknowledgeFailures(Map<String, String> failureReasons) {
        for (ProcessedEmail email : fetchedEmails) {
            String reason = failureReasons.get(email.getMessageId());
            if (reason != null) {
                email.setAttemptCount(email.getAttemptCount() + 1);
                email.moveTo(GmailMessageStatus.FAILED_RETRYABLE, reason);
                log.warn("Email ID {} had failed jobs and will be read again on the next scan.", email.getMessageId());
            } else {
                email.moveTo(GmailMessageStatus.PROCESSED, null);
                processed++;
            }
        }
        processedEmailRepository.saveAll(fetchedEmails);
        fetchedEmails.clear();
    }

    @Override
    public void contributeTo(ScanRun scanRun) {
        GmailClientService.GmailUsage usage = gmailClientService.usage();
        scanRun.setGmailIdsDiscovered(idsDiscovered);
        scanRun.setGmailMessagesSkipped(skipped);
        scanRun.setGmailMessagesFetched(fetched);
        scanRun.setGmailMessagesProcessed(processed);
        scanRun.setGmailMessagesPending((int) processedEmailRepository.countByStatusIn(WAITING));
        scanRun.setGmailFullRequests(usage.fullMessageRequests());
        scanRun.setGmailQuotaUnits(usage.estimatedQuotaUnits());
        scanRun.setGmailRateLimitErrors(usage.rateLimitErrors());
        scanRun.setEmailsIgnoredNonJob(ignoredNonJob);
        scanRun.setJobsWithCompany(jobsWithCompany);
        scanRun.setJobsUnknownCompany(jobsUnknownCompany);
        scanRun.setJobsTitleSeparated(titlesSeparated);
        scanRun.setJobsWithLocation(jobsWithLocation);
    }

    /**
     * Lists every alert email, skips those already done, and opens the rest one at a time at the
     * Gmail rate limit. Jobs too old to qualify are still stored, and the matching engine says why.
     */
    @Override
    public List<DiscoveredJobDto> fetchJobs(LocalDateTime since) {
        fetchedEmails.clear();
        idsDiscovered = 0;
        skipped = 0;
        fetched = 0;
        processed = 0;
        ignoredNonJob = 0;
        jobsWithCompany = 0;
        jobsUnknownCompany = 0;
        titlesSeparated = 0;
        jobsWithLocation = 0;
        gmailClientService.resetUsage();
        if (!isEnabled()) {
            log.info("LinkedInEmailJobSource is disabled because Gmail OAuth is not yet configured.");
            return Collections.emptyList();
        }

        List<DiscoveredJobDto> allJobs = new ArrayList<>();
        try {
            List<ProcessedEmail> waiting = checkpointListedEmails();
            readWaitingEmails(waiting, allJobs);
        } catch (GmailQuotaException e) {
            errors.add(pauseNote(e));
        } catch (Exception e) {
            log.error("Error occurred while reading LinkedIn email alerts: {}", e.getMessage(), e);
            errors.add(e.getMessage());
        }
        return allJobs;
    }

    /** Lists the alert email IDs and saves a DISCOVERED checkpoint for each new one. Returns those not done yet, newest first. */
    private List<ProcessedEmail> checkpointListedEmails() {
        List<Message> messages = gmailClientService.fetchMessages(DEFAULT_QUERY, MAX_EMAILS_LISTED);
        idsDiscovered = messages.size();
        log.info("Found {} candidate LinkedIn alert emails in Gmail.", messages.size());
        if (messages.isEmpty()) {
            errors.add("No LinkedIn alert emails found in Gmail. "
                    + "Check that you signed in with the Gmail account that receives the alerts.");
        }
        if (messages.size() >= MAX_EMAILS_LISTED) {
            log.warn("Gmail lists at least {} alert emails; older ones are not looked at.", MAX_EMAILS_LISTED);
        }

        List<String> ids = messages.stream().map(Message::getId).distinct().toList();
        Map<String, ProcessedEmail> known = new HashMap<>();
        for (int from = 0; from < ids.size(); from += ID_LOOKUP_BATCH) {
            for (ProcessedEmail email : processedEmailRepository.findByMessageIdIn(ids.subList(from, Math.min(ids.size(), from + ID_LOOKUP_BATCH)))) {
                known.put(email.getMessageId(), email);
            }
        }

        List<ProcessedEmail> waiting = new ArrayList<>();
        List<ProcessedEmail> discovered = new ArrayList<>();
        for (String id : ids) {
            ProcessedEmail email = known.get(id);
            if (email != null && email.getStatus().isDone()) {
                skipped++;
                continue;
            }
            if (email == null) {
                email = ProcessedEmail.discovered(id);
                discovered.add(email);
            }
            waiting.add(email);
        }
        if (!discovered.isEmpty()) {
            processedEmailRepository.saveAll(discovered);
        }
        log.info("Gmail alert emails: {} listed, {} already done, {} waiting ({} new).",
                ids.size(), skipped, waiting.size(), discovered.size());
        return waiting;
    }

    private void readWaitingEmails(List<ProcessedEmail> waiting, List<DiscoveredJobDto> allJobs) {
        Set<String> seenJobIds = new HashSet<>();
        int unreadableEmails = 0;
        int failuresInARow = 0;
        for (ProcessedEmail email : waiting) {
            if (fetched >= MAX_EMAILS_READ_PER_SCAN) {
                break;
            }
            String messageId = email.getMessageId();
            Message fullMessage;
            try {
                fullMessage = gmailClientService.getMessageDetails(messageId);
            } catch (GmailQuotaException e) {
                throw e; // Everything read so far is kept and saved by the scan
            } catch (GmailMessageGoneException e) {
                email.moveTo(GmailMessageStatus.FAILED_PERMANENT, e.getMessage());
                processedEmailRepository.save(email);
                continue;
            } catch (RuntimeException e) {
                email.setAttemptCount(email.getAttemptCount() + 1);
                email.moveTo(GmailMessageStatus.FAILED_RETRYABLE, e.getMessage());
                processedEmailRepository.save(email);
                if (++failuresInARow >= MAX_FAILURES_IN_A_ROW) {
                    errors.add("Stopped reading Gmail after " + failuresInARow + " failures in a row: " + e.getMessage());
                    return;
                }
                continue;
            }
            failuresInARow = 0;
            if (fullMessage == null || fullMessage.getPayload() == null) {
                email.moveTo(GmailMessageStatus.FAILED_RETRYABLE, "Gmail returned an empty message");
                processedEmailRepository.save(email);
                continue;
            }
            fetched++;

            email.setSubject(truncate(getHeader(fullMessage, "Subject"), 500));
            email.setSender(truncate(getHeader(fullMessage, "From"), 255));
            LocalDateTime receivedAt = getReceivedDate(fullMessage);
            email.setReceivedAt(receivedAt);

            String htmlContent = GmailMessageBodies.bestBody(fullMessage.getPayload());

            List<DiscoveredJobDto> jobs = linkedInEmailParser.parseEmail(htmlContent, receivedAt);
            if (jobs.isEmpty() && linkedInEmailParser.isJobAlertManagementNotice(email.getSubject(), htmlContent)) {
                ignoredNonJob++;
                email.moveTo(GmailMessageStatus.IGNORED_NON_JOB_ALERT, "LinkedIn job-alert management email; it lists no jobs");
                processedEmailRepository.save(email);
                log.info("Email ID {} ('{}') is a job-alert management email, not a job listing; ignored.",
                        messageId, email.getSubject());
                continue;
            }
            if (jobs.isEmpty()) {
                unreadableEmails++;
                email.setAttemptCount(email.getAttemptCount() + 1);
                boolean giveUp = email.getAttemptCount() >= MAX_ATTEMPTS_WITHOUT_JOBS;
                email.moveTo(giveUp ? GmailMessageStatus.FAILED_PERMANENT : GmailMessageStatus.FAILED_RETRYABLE, "No jobs found in this email");
                processedEmailRepository.save(email);
                log.warn("Email ID {} ('{}') gave no jobs{}.", messageId, email.getSubject(),
                        giveUp ? " again and is no longer read" : " and will be read again next scan");
                continue;
            }

            // FETCHED until the scan has saved its jobs
            email.setJobsExtractedCount(jobs.size());
            email.moveTo(GmailMessageStatus.FETCHED, null);
            processedEmailRepository.save(email);
            fetchedEmails.add(email);
            for (DiscoveredJobDto job : jobs) {
                if (seenJobIds.add(job.getExternalJobId())) {
                    job.setSourceRef(messageId);
                    allJobs.add(job);
                    countExtraction(job);
                }
            }
            log.info("Read email ID {} - Extracted {} jobs", messageId, jobs.size());
        }
        if (unreadableEmails > 0) {
            errors.add(unreadableEmails + " LinkedIn alert emails gave no jobs. See logs\\application.log.");
        }
    }

    private void countExtraction(DiscoveredJobDto job) {
        if (LinkedInEmailParser.UNKNOWN_COMPANY.equals(job.getCompany())) {
            jobsUnknownCompany++;
        } else {
            jobsWithCompany++;
        }
        if (!LinkedInEmailParser.LAYOUT_LINK_TEXT.equals(job.getParseLayout())) {
            titlesSeparated++;
        }
        if (!LinkedInEmailParser.UNKNOWN_LOCATION.equals(job.getLocation())) {
            jobsWithLocation++;
        }
    }

    private String pauseNote(GmailQuotaException e) {
        long remaining = processedEmailRepository.countByStatusIn(WAITING) - fetchedEmails.size();
        String until = e.getResumeAfter() != null
                ? LocalDateTime.ofInstant(e.getResumeAfter(), ZONE_KOLKATA).format(TIME_FORMAT)
                : "later";
        log.warn("Gmail scan paused by quota: {}", e.getMessage());
        return "Gmail quota reached, so reading emails paused until " + until + ". " + fetched
                + " emails were read and are kept; about " + Math.max(0, remaining)
                + " are left for the next scan. Reason: " + e.getMessage();
    }

    private static String truncate(String value, int max) {
        return value != null && value.length() > max ? value.substring(0, max) : value;
    }

    private String getHeader(Message message, String name) {
        if (message.getPayload() == null || message.getPayload().getHeaders() == null) {
            return "";
        }
        return message.getPayload().getHeaders().stream()
                .filter(h -> name.equalsIgnoreCase(h.getName()))
                .map(MessagePartHeader::getValue)
                .findFirst()
                .orElse("");
    }

    private LocalDateTime getReceivedDate(Message message) {
        if (message.getInternalDate() != null) {
            return LocalDateTime.ofInstant(Instant.ofEpochMilli(message.getInternalDate()), ZONE_KOLKATA);
        }
        return null;
    }
}
