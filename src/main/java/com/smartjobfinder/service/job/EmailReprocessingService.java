package com.smartjobfinder.service.job;

import com.google.api.services.gmail.model.Message;
import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.dto.MatchResultDto;
import com.smartjobfinder.entity.JobCorrectionAudit;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.entity.ProcessedEmail;
import com.smartjobfinder.entity.ResumeProfile;
import com.smartjobfinder.entity.ResumeSkill;
import com.smartjobfinder.enums.GmailMessageStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.enums.PostedDateSource;
import com.smartjobfinder.enums.WorkMode;
import com.smartjobfinder.integration.gmail.GmailClientService;
import com.smartjobfinder.integration.gmail.GmailMessageBodies;
import com.smartjobfinder.integration.gmail.GmailQuotaException;
import com.smartjobfinder.integration.gmail.LinkedInEmailParser;
import com.smartjobfinder.repository.JobCorrectionAuditRepository;
import com.smartjobfinder.repository.JobPostingRepository;
import com.smartjobfinder.repository.ProcessedEmailRepository;
import com.smartjobfinder.service.matching.ResumeMatchingService;
import com.smartjobfinder.service.resume.ResumeProfileService;
import com.smartjobfinder.service.storage.JobStorageService;
import com.smartjobfinder.service.storage.OutputFileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class EmailReprocessingService {

    public static final String APPLY_CONFIRMATION = "I-HAVE-A-BACKUP";

    private static final Logger log = LoggerFactory.getLogger(EmailReprocessingService.class);
    private static final ZoneId ZONE_KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final Set<String> OLD_GUESSED_LOCATIONS = Set.of(
            "chennai", "hybrid chennai", "bengaluru", "hyderabad", "pune", "remote", "remote india");

    private final ProcessedEmailRepository emailRepository;
    private final JobPostingRepository jobRepository;
    private final JobCorrectionAuditRepository auditRepository;
    private final GmailClientService gmail;
    private final LinkedInEmailParser parser;
    private final ResumeMatchingService matchingService;
    private final JobStorageService storageService;
    private final ResumeProfileService resumeProfileService;
    private final PendingJobRecoveryService recoveryService;
    private final JobFinderProperties properties;
    private final TransactionTemplate transaction;
    private final OutputFileService outputFileService;

    public EmailReprocessingService(
            ProcessedEmailRepository emailRepository,
            JobPostingRepository jobRepository,
            JobCorrectionAuditRepository auditRepository,
            GmailClientService gmail,
            LinkedInEmailParser parser,
            ResumeMatchingService matchingService,
            JobStorageService storageService,
            ResumeProfileService resumeProfileService,
            PendingJobRecoveryService recoveryService,
            JobFinderProperties properties,
            PlatformTransactionManager transactionManager) {
        this(emailRepository, jobRepository, auditRepository, gmail, parser, matchingService,
                storageService, resumeProfileService, recoveryService, properties, transactionManager, null);
    }

    @Autowired
    public EmailReprocessingService(
            ProcessedEmailRepository emailRepository,
            JobPostingRepository jobRepository,
            JobCorrectionAuditRepository auditRepository,
            GmailClientService gmail,
            LinkedInEmailParser parser,
            ResumeMatchingService matchingService,
            JobStorageService storageService,
            ResumeProfileService resumeProfileService,
            PendingJobRecoveryService recoveryService,
            JobFinderProperties properties,
            PlatformTransactionManager transactionManager,
            OutputFileService outputFileService) {
        this.emailRepository = emailRepository;
        this.jobRepository = jobRepository;
        this.auditRepository = auditRepository;
        this.gmail = gmail;
        this.parser = parser;
        this.matchingService = matchingService;
        this.storageService = storageService;
        this.resumeProfileService = resumeProfileService;
        this.recoveryService = recoveryService;
        this.properties = properties;
        this.transaction = new TransactionTemplate(transactionManager);
        this.outputFileService = outputFileService;
    }

    public ReprocessReport reprocess(boolean apply, int limit, long afterId) {
        String runId = UUID.randomUUID().toString();
        int batchSize = Math.max(1, Math.min(limit, 500));
        List<ProcessedEmail> emails = emailRepository.findByStatusAndIdGreaterThanOrderByIdAsc(
                GmailMessageStatus.PROCESSED, afterId, PageRequest.of(0, batchSize));

        ResumeProfile profile = resumeProfileService.getActiveProfile().orElse(null);
        List<ResumeSkill> skills = recoveryService.candidateSkills(profile);
        LocalDateTime now = LocalDateTime.now(ZONE_KOLKATA);

        List<String[]> rows = new ArrayList<>();
        Set<Long> handledJobs = new HashSet<>();
        int emailsRead = 0;
        int parsed = 0;
        int matched = 0;
        int corrected = 0;
        int fieldsChanged = 0;
        int statusChanges = 0;
        int conflicts = 0;
        int notInDatabase = 0;
        int failures = 0;
        Long lastDone = afterId;
        String stoppedReason = null;

        for (ProcessedEmail email : emails) {
            List<DiscoveredJobDto> jobs;
            try {
                Message message = gmail.getMessageDetails(email.getMessageId());
                String body = message != null ? GmailMessageBodies.bestBody(message.getPayload()) : "";
                jobs = parser.parseEmail(body, email.getReceivedAt());
                emailsRead++;
            } catch (GmailQuotaException e) {
                stoppedReason = "Gmail quota reached; run again after " + e.getResumeAfter() + " to continue from here.";
                break;
            } catch (Exception e) {
                failures++;
                rows.add(row(email, null, null, "EMAIL_FAILED", "", "", e.getMessage()));
                lastDone = email.getId();
                continue;
            }

            for (DiscoveredJobDto job : jobs) {
                parsed++;
                Optional<JobPosting> existing = jobRepository.findBySourceAndExternalJobId(
                        JobSourceType.LINKEDIN_EMAIL.name(), job.getExternalJobId());
                if (existing.isEmpty()) {
                    notInDatabase++;
                    rows.add(row(email, null, job.getExternalJobId(), "NOT_IN_DATABASE", "", job.getTitle(), "no row is created"));
                    continue;
                }
                matched++;
                JobPosting stored = existing.get();
                if (!handledJobs.add(stored.getId())) {
                    continue;
                }

                List<FieldChange> changes = new ArrayList<>();
                List<FieldChange> skipped = new ArrayList<>();
                propose(stored, job, changes, skipped);

                for (FieldChange conflict : skipped) {
                    conflicts++;
                    rows.add(row(email, stored.getId(), stored.getExternalJobId(),
                            "CONFLICT_" + conflict.field(), conflict.oldValue(), conflict.newValue(), "left unchanged"));
                }

                boolean recheck = !changes.isEmpty() || stored.getMatchStatus() == MatchStatus.REJECTED;
                if (recheck) {
                    MatchStatus before = stored.getMatchStatus();
                    MatchResultDto result;
                    try {
                        if (apply) {
                            result = applyChanges(stored.getId(), changes, email.getMessageId(), runId, profile, skills, now);
                        } else {
                            result = matchingService.evaluateJob(withChanges(stored, changes), profile, skills, now);
                        }
                    } catch (Exception e) {
                        failures++;
                        rows.add(row(email, stored.getId(), stored.getExternalJobId(), "JOB_FAILED", "", "", e.getMessage()));
                        continue;
                    }

                    if (!changes.isEmpty()) {
                        corrected++;
                        fieldsChanged += changes.size();
                    }

                    for (FieldChange change : changes) {
                        rows.add(row(email, stored.getId(), stored.getExternalJobId(),
                                change.field(), change.oldValue(), change.newValue(), apply ? "changed" : "would change"));
                    }

                    if (result.getMatchStatus() != before) {
                        statusChanges++;
                        rows.add(row(email, stored.getId(), stored.getExternalJobId(),
                                "match_status", String.valueOf(before), String.valueOf(result.getMatchStatus()),
                                apply ? "changed" : "would change"));
                    }
                }
            }
            lastDone = email.getId();
        }

        if (apply && (corrected > 0 || statusChanges > 0) && outputFileService != null) {
            outputFileService.syncAllOutputsFromDatabase();
        }

        boolean finished = stoppedReason == null && emails.size() < batchSize;
        String file = writeReport(apply, runId, rows);
        log.info("Email reprocessing {} ({}): {} emails, {} jobs parsed, {} matched, {} corrected, {} conflicts, {} failures",
                apply ? "APPLY" : "DRY RUN", runId, emailsRead, parsed, matched, corrected, conflicts, failures);
        return new ReprocessReport(
                runId, apply, emailsRead, parsed, matched, corrected, fieldsChanged, statusChanges,
                conflicts, notInDatabase, failures, matched, finished, lastDone, stoppedReason, file);
    }

    void propose(JobPosting stored, DiscoveredJobDto parsed,
                 List<FieldChange> changes, List<FieldChange> conflicts) {
        String newTitle = parsed.getTitle();
        if (newTitle != null && !newTitle.isBlank() && !newTitle.equals(stored.getTitle())) {
            String oldTitle = stored.getTitle() != null ? stored.getTitle() : "";
            boolean oldIsMergedCard = oldTitle.isBlank()
                    || (oldTitle.startsWith(newTitle + " ") && oldTitle.length() > newTitle.length());
            (oldIsMergedCard ? changes : conflicts).add(new FieldChange("title", oldTitle, newTitle));
        }

        String newCompany = parsed.getCompany();
        if (newCompany != null
                && !LinkedInEmailParser.UNKNOWN_COMPANY.equals(newCompany)
                && !newCompany.equalsIgnoreCase(stored.getCompany())) {
            boolean oldUnknown = stored.getCompany() == null || stored.getCompany().isBlank()
                    || LinkedInEmailParser.UNKNOWN_COMPANY.equals(stored.getCompany());
            (oldUnknown ? changes : conflicts).add(new FieldChange("company", stored.getCompany(), newCompany));
        }

        String newLocation = parsed.getLocation();
        if (newLocation != null
                && !LinkedInEmailParser.UNKNOWN_LOCATION.equals(newLocation)
                && !newLocation.equals(stored.getLocation())) {
            String old = stored.getLocation() != null ? stored.getLocation().trim().toLowerCase(Locale.ROOT) : "";
            boolean oldGuessed = old.isEmpty()
                    || old.equals("location unspecified")
                    || old.equals("unknown location")
                    || OLD_GUESSED_LOCATIONS.contains(old);
            (oldGuessed ? changes : conflicts).add(new FieldChange("location", stored.getLocation(), newLocation));
        }

        if ((stored.getWorkMode() == null || stored.getWorkMode() == WorkMode.UNKNOWN)
                && parsed.getWorkMode() != null
                && parsed.getWorkMode() != WorkMode.UNKNOWN) {
            changes.add(new FieldChange("work_mode", String.valueOf(stored.getWorkMode()), parsed.getWorkMode().name()));
        }

        if (isBlank(stored.getSalaryInformation()) && !isBlank(parsed.getSalaryInformation())) {
            changes.add(new FieldChange("salary_information", stored.getSalaryInformation(), parsed.getSalaryInformation()));
        }

        if (isBlank(stored.getExperienceRequired()) && !isBlank(parsed.getExperienceRequired())) {
            changes.add(new FieldChange("experience_required", stored.getExperienceRequired(), parsed.getExperienceRequired()));
        }

        boolean storedDateTrusted = stored.getPostedAt() != null
                && stored.getPostedAtSource() != null
                && stored.getPostedAtSource().isVerified();
        if (!storedDateTrusted && parsed.getPostedAt() != null && parsed.getPostedAtSource() == PostedDateSource.EMAIL_TEXT) {
            changes.add(new FieldChange("posted_at", String.valueOf(stored.getPostedAt()), String.valueOf(parsed.getPostedAt())));
        }
    }

    private MatchResultDto applyChanges(
            Long jobId, List<FieldChange> changes, String messageId, String runId,
            ResumeProfile profile, List<ResumeSkill> skills, LocalDateTime now) {
        if (!changes.isEmpty()) {
            transaction.executeWithoutResult(status -> {
                JobPosting job = jobRepository.findById(jobId).orElseThrow();
                for (FieldChange change : changes) {
                    set(job, change);
                    auditRepository.save(new JobCorrectionAudit(
                            runId, jobId, messageId, change.field(), change.oldValue(), change.newValue()));
                }
                jobRepository.save(job);
            });
        }

        JobPosting job = jobRepository.findById(jobId).orElseThrow();
        MatchStatus before = job.getMatchStatus();
        DiscoveredJobDto dto = JobPostingMapper.toDto(job);
        MatchResultDto result = matchingService.evaluateJob(dto, profile, skills, now);
        storageService.updateExistingJob(jobId, dto, result, null);
        if (result.getMatchStatus() != before) {
            auditRepository.save(new JobCorrectionAudit(
                    runId, jobId, messageId, "match_status", String.valueOf(before), String.valueOf(result.getMatchStatus())));
        }
        return result;
    }

    private DiscoveredJobDto withChanges(JobPosting stored, List<FieldChange> changes) {
        DiscoveredJobDto dto = JobPostingMapper.toDto(stored);
        for (FieldChange change : changes) {
            switch (change.field()) {
                case "title" -> dto.setTitle(change.newValue());
                case "company" -> dto.setCompany(change.newValue());
                case "location" -> dto.setLocation(change.newValue());
                case "work_mode" -> dto.setWorkMode(WorkMode.valueOf(change.newValue()));
                case "salary_information" -> dto.setSalaryInformation(change.newValue());
                case "experience_required" -> dto.setExperienceRequired(change.newValue());
                case "posted_at" -> {
                    dto.setPostedAt(LocalDateTime.parse(change.newValue()));
                    dto.setPostedAtSource(PostedDateSource.EMAIL_TEXT);
                }
            }
        }
        return dto;
    }

    private void set(JobPosting job, FieldChange change) {
        switch (change.field()) {
            case "title" -> job.setTitle(change.newValue());
            case "company" -> job.setCompany(change.newValue());
            case "location" -> job.setLocation(change.newValue());
            case "work_mode" -> job.setWorkMode(WorkMode.valueOf(change.newValue()));
            case "salary_information" -> job.setSalaryInformation(change.newValue());
            case "experience_required" -> job.setExperienceRequired(change.newValue());
            case "posted_at" -> {
                job.setPostedAt(LocalDateTime.parse(change.newValue()));
                job.setPostedAtSource(PostedDateSource.EMAIL_TEXT);
            }
            default -> throw new IllegalArgumentException("Unknown field " + change.field());
        }
    }

    private String writeReport(boolean apply, String runId, List<String[]> rows) {
        Path dir = Paths.get(properties.getOutput().getDirectory());
        Path file = dir.resolve("reprocess-" + (apply ? "apply" : "dry-run") + "-"
                + LocalDateTime.now(ZONE_KOLKATA).format(FILE_TIME) + "-" + runId.substring(0, 8) + ".csv");
        StringBuilder csv = new StringBuilder("gmail_message_id,job_id,linkedin_job_id,field,old_value,new_value,result\n");
        for (String[] r : rows) {
            csv.append(String.join(",", Arrays.stream(r).map(EmailReprocessingService::csv).toList())).append('\n');
        }
        try {
            Files.createDirectories(dir);
            Files.writeString(file, csv.toString(), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
            return file.toString();
        } catch (IOException e) {
            log.error("Could not write reprocessing report {}: {}", file, e.getMessage());
            return null;
        }
    }

    private static String[] row(ProcessedEmail email, Long jobId, String linkedInId,
                                String field, String oldValue, String newValue, String result) {
        String id = email.getMessageId();
        String masked = id != null && id.length() >= 8
                ? id.substring(0, 4) + "..." + id.substring(id.length() - 4)
                : "****";
        return new String[]{
                masked,
                jobId != null ? jobId.toString() : "",
                linkedInId != null ? linkedInId : "",
                field,
                oldValue != null ? oldValue : "",
                newValue != null ? newValue : "",
                result != null ? result : ""
        };
    }

    private static String csv(String value) {
        String text = value.replace("\r", " ").replace("\n", " ");
        return !text.contains(",") && !text.contains("\"") ? text : "\"" + text.replace("\"", "\"\"") + "\"";
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    record FieldChange(String field, String oldValue, String newValue) {
    }

    public record ReprocessReport(
            String runId,
            boolean applied,
            int emailsRead,
            int jobsParsed,
            int existingRecordsMatched,
            int recordsCorrected,
            int fieldsChanged,
            int matchStatusChanges,
            int conflicts,
            int jobsNotInDatabase,
            int failures,
            int duplicateRecordsPrevented,
            boolean finished,
            Long nextAfterId,
            String stoppedReason,
            String reportFile) {
    }
}
