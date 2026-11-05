package com.smartjobfinder.service.job;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.dto.MatchResultDto;
import com.smartjobfinder.dto.RecoverySummary;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.entity.ResumeProfile;
import com.smartjobfinder.entity.ResumeSkill;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.enums.ScanStatus;
import com.smartjobfinder.enums.TriggerType;
import com.smartjobfinder.exception.JobFinderException;
import com.smartjobfinder.integration.JobSourceProvider;
import com.smartjobfinder.integration.enrichment.JobEnrichmentService;
import com.smartjobfinder.integration.enrichment.JobEnrichmentService.EnrichmentResult;
import com.smartjobfinder.repository.ScanRunRepository;
import com.smartjobfinder.service.matching.ResumeMatchingService;
import com.smartjobfinder.service.notification.TelegramNotifier;
import com.smartjobfinder.service.resume.ResumeProfileService;
import com.smartjobfinder.service.storage.JobStorageService;
import com.smartjobfinder.service.storage.OutputFileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

@Service
public class ScanExecutionService {

    private static final Logger log = LoggerFactory.getLogger(ScanExecutionService.class);
    private static final ZoneId ZONE_KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final int MAX_ERROR_MESSAGE_LENGTH = 60000;
    private static final String NO_SOURCES_NOTE = "No job sources are enabled. Add credentials/credentials.json for Gmail, "
            + "or set GREENHOUSE_BOARDS or LEVER_SITES in .env.";

    private final List<JobSourceProvider> sourceProviders;
    private final ResumeProfileService resumeProfileService;
    private final ResumeMatchingService resumeMatchingService;
    private final JobStorageService jobStorageService;
    private final OutputFileService outputFileService;
    private final ScanRunRepository scanRunRepository;
    private final JobDeduplicationService deduplicationService;
    private final JobFinderProperties properties;
    private final TelegramNotifier telegramNotifier;
    private final JobEnrichmentService enrichmentService;
    private final PendingJobRecoveryService recoveryService;

    private final AtomicBoolean isScanning = new AtomicBoolean(false);

    public ScanExecutionService(List<JobSourceProvider> sourceProviders,
                                ResumeProfileService resumeProfileService,
                                ResumeMatchingService resumeMatchingService,
                                JobStorageService jobStorageService,
                                OutputFileService outputFileService,
                                ScanRunRepository scanRunRepository,
                                JobDeduplicationService deduplicationService,
                                JobFinderProperties properties,
                                TelegramNotifier telegramNotifier,
                                JobEnrichmentService enrichmentService,
                                PendingJobRecoveryService recoveryService) {
        this.sourceProviders = sourceProviders;
        this.resumeProfileService = resumeProfileService;
        this.resumeMatchingService = resumeMatchingService;
        this.jobStorageService = jobStorageService;
        this.outputFileService = outputFileService;
        this.scanRunRepository = scanRunRepository;
        this.deduplicationService = deduplicationService;
        this.properties = properties;
        this.telegramNotifier = telegramNotifier;
        this.enrichmentService = enrichmentService;
        this.recoveryService = recoveryService;
    }

    public boolean isScanInProgress() {
        return isScanning.get();
    }

    /** Runs work that changes stored jobs, such as a pasted description, while no scan is running. */
    public <T> T runWhileNoScan(Supplier<T> work) {
        if (!isScanning.compareAndSet(false, true)) {
            throw new JobFinderException("A scan is running. Try again when it has finished.");
        }
        try {
            return work.get();
        } finally {
            isScanning.set(false);
        }
    }

    public ScanRun executeScan(TriggerType triggerType) {
        if (!isScanning.compareAndSet(false, true)) {
            log.warn("Job scan is already in progress. Rejecting concurrent {} trigger.", triggerType);
            throw new JobFinderException("A scan run is already in progress. Overlapping scans are not permitted.");
        }

        LocalDateTime scanStartTime = LocalDateTime.now(ZONE_KOLKATA);
        log.info("Starting {} job scan at {}", triggerType, scanStartTime);

        ScanRun scanRun = new ScanRun(triggerType);
        scanRun.setStartedAt(scanStartTime);
        scanRun.setStatus(ScanStatus.IN_PROGRESS);

        try {
            scanRun = scanRunRepository.save(scanRun);

            // Retrieve candidate profile and skills
            ResumeProfile activeProfile = resumeProfileService.getActiveProfile().orElse(null);
            if (activeProfile == null) {
                log.warn("No active resume profile found in database. Using default configured candidate preferences.");
            }
            List<ResumeSkill> candidateSkills = recoveryService.candidateSkills(activeProfile);

            ScanCounters counters = new ScanCounters();
            List<String> sourceErrors = new ArrayList<>();
            boolean externalSourceEnabled = false;
            enrichmentService.startScan();

            // Query each enabled source provider with fault isolation
            for (JobSourceProvider provider : sourceProviders) {
                if (!provider.isEnabled()) {
                    log.debug("Source provider {} is disabled, skipping.", provider.getSourceType());
                    continue;
                }
                externalSourceEnabled |= provider.getSourceType() != JobSourceType.MANUAL;

                try {
                    log.info("Polling job source: {}", provider.getSourceType());
                    List<DiscoveredJobDto> jobs = provider.fetchJobs(scanStartTime.minusHours(properties.getFreshness().getMaxAgeHours()));
                    log.info("Received {} postings from {}", jobs.size(), provider.getSourceType());

                    Set<String> failedRefs = new HashSet<>();
                    for (DiscoveredJobDto jobDto : jobs) {
                        counters.discovered++;
                        try {
                            processJob(jobDto, activeProfile, candidateSkills, scanRun, scanStartTime, counters);
                        } catch (Exception e) {
                            log.error("Failed to process job '{}' from {}: {}", jobDto.getTitle(), provider.getSourceType(), e.getMessage(), e);
                            sourceErrors.add(provider.getSourceType() + " job '" + jobDto.getTitle() + "' failed: " + e.getMessage());
                            if (jobDto.getSourceRef() != null) {
                                failedRefs.add(jobDto.getSourceRef());
                            }
                        }
                    }
                    provider.acknowledge(failedRefs);
                } catch (Exception e) {
                    log.error("Error fetching jobs from source {}: {}", provider.getSourceType(), e.getMessage(), e);
                    sourceErrors.add(provider.getSourceType() + " failure: " + e.getMessage());
                }
                if (provider.getSourceType() == JobSourceType.LINKEDIN_EMAIL) {
                    counters.emailsRetrieved += provider.consumeItemsRead();
                }
                try {
                    provider.contributeTo(scanRun);
                } catch (Exception e) {
                    log.warn("Could not add {} figures to the scan report: {}", provider.getSourceType(), e.getMessage());
                }
                for (String error : provider.consumeErrors()) {
                    sourceErrors.add(provider.getSourceType() + " failure: " + error);
                }
            }

            // Jobs stored on earlier scans without a description get another chance
            RecoverySummary recovery = recoverPendingJobs(scanRun, activeProfile, candidateSkills, scanStartTime, counters, sourceErrors);
            sourceErrors.addAll(enrichmentService.consumeErrors());

            // Update ScanRun metrics
            scanRun.setEmailsRetrieved(counters.emailsRetrieved);
            scanRun.setJobsDiscovered(counters.discovered);
            scanRun.setJobsQualified(counters.qualified);
            scanRun.setJobsNearMiss(counters.nearMiss);
            scanRun.setJobsManualReview(counters.manualReview);
            scanRun.setJobsRejected(counters.rejected);
            scanRun.setDuplicatesSkipped(counters.duplicatesSkipped);
            scanRun.setJobsEnrichedGreenhouse(counters.enrichedFrom(DescriptionSource.GREENHOUSE) + recovery.recoveredFrom(DescriptionSource.GREENHOUSE));
            scanRun.setJobsEnrichedLever(counters.enrichedFrom(DescriptionSource.LEVER) + recovery.recoveredFrom(DescriptionSource.LEVER));
            scanRun.setJobsEnrichedCompany(counters.enrichedFrom(DescriptionSource.COMPANY_CAREERS) + recovery.recoveredFrom(DescriptionSource.COMPANY_CAREERS));
            scanRun.setJobsRecovered(recovery.recovered());
            scanRun.setJobsAwaitingDescription(counters.awaitingDescription + recovery.awaitingDescription());
            scanRun.setCompletedAt(LocalDateTime.now(ZONE_KOLKATA));
            // Partial results still count as completed; errors with nothing to show do not
            scanRun.setStatus(!sourceErrors.isEmpty() && counters.handled == 0 && recovery.checked() == 0
                    ? ScanStatus.FAILED : ScanStatus.COMPLETED);

            List<String> notes = new ArrayList<>(sourceErrors);
            if (!externalSourceEnabled) {
                log.warn(NO_SOURCES_NOTE);
                notes.add(NO_SOURCES_NOTE);
            }
            if (scanRun.getJobsAwaitingDescription() > 0) {
                notes.add(scanRun.getJobsAwaitingDescription() + " jobs are waiting for a full description. "
                        + "Add it on the dashboard, or list the company's board in GREENHOUSE_BOARDS or LEVER_SITES.");
            }
            if (scanRun.getStatus() == ScanStatus.FAILED) {
                telegramNotifier.notifyScanFailed(String.join("\n", sourceErrors)).ifPresent(notes::add);
            }
            counters.newMatches.addAll(recovery.newMatches());
            telegramNotifier.notifyNewMatches(counters.newMatches).ifPresent(notes::add);
            if (!notes.isEmpty()) {
                scanRun.setErrorMessage(truncate(String.join("\n", notes)));
            }

            ScanRun completed = scanRunRepository.save(scanRun);

            // Write scan summary report
            outputFileService.writeScanSummary(completed);

            log.info("Scan {}: EmailsRetrieved={}, Discovered={}, EnrichedGreenhouse={}, EnrichedLever={}, EnrichedCompanyCareers={}, "
                            + "Recovered={}, AwaitingDescription={}, Qualified={}, NearMiss={}, ManualReview={}, Rejected={}, "
                            + "DuplicatesSkipped={}, SourceErrors={}",
                    completed.getStatus(), counters.emailsRetrieved, counters.discovered,
                    completed.getJobsEnrichedGreenhouse(), completed.getJobsEnrichedLever(), completed.getJobsEnrichedCompany(),
                    recovery.recovered(), completed.getJobsAwaitingDescription(), counters.qualified, counters.nearMiss,
                    counters.manualReview, counters.rejected, counters.duplicatesSkipped, sourceErrors.size());

            return completed;
        } catch (Exception e) {
            log.error("Fatal failure in job scan run: {}", e.getMessage(), e);
            recordFailure(scanRun, e);
            telegramNotifier.notifyScanFailed(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            throw new JobFinderException("Job scan failed: " + e.getMessage(), e);
        } finally {
            isScanning.set(false);
        }
    }

    private RecoverySummary recoverPendingJobs(ScanRun scanRun, ResumeProfile activeProfile, List<ResumeSkill> candidateSkills,
                                               LocalDateTime scanStartTime, ScanCounters counters, List<String> sourceErrors) {
        try {
            RecoverySummary recovery = recoveryService.recoverPendingJobs(scanRun, activeProfile, candidateSkills,
                    scanStartTime, counters.handledJobIds);
            return recovery != null ? recovery : RecoverySummary.empty();
        } catch (Exception e) {
            log.error("Could not retry pending jobs: {}", e.getMessage(), e);
            sourceErrors.add("Pending job recovery failed: " + e.getMessage());
            return RecoverySummary.empty();
        }
    }

    private void processJob(DiscoveredJobDto jobDto, ResumeProfile activeProfile, List<ResumeSkill> candidateSkills,
                            ScanRun scanRun, LocalDateTime scanStartTime, ScanCounters counters) {
        // Jobs from alert emails have only a preview; look up the full description first
        if (jobDto.getDescriptionStatus() != DescriptionStatus.DESCRIPTION_AVAILABLE) {
            EnrichmentResult enrichment = enrichmentService.enrich(jobDto);
            if (enrichment.found() && !enrichment.alreadySaved()) {
                counters.enriched.merge(enrichment.source(), 1, Integer::sum);
            }
        }

        // Check deduplication
        Optional<JobPosting> existingOpt = deduplicationService.findDuplicate(jobDto);
        if (existingOpt.isPresent()) {
            JobPosting existing = existingOpt.get();
            // If description has not changed and the score used the current resume, skip re-evaluating
            if (existing.getJobDescription() != null &&
                    existing.getJobDescription().equalsIgnoreCase(jobDto.getJobDescription()) &&
                    existing.getDescriptionStatus() == jobDto.getDescriptionStatus() &&
                    !scoredBeforeResume(existing, activeProfile)) {
                counters.duplicatesSkipped++;
                counters.handled++;
                counters.handledJobIds.add(existing.getId());
                log.debug("Skipping exact duplicate job ID: {}", existing.getId());
                return;
            }
        }

        boolean alreadyQualified = existingOpt.map(existing -> existing.getMatchStatus() == MatchStatus.QUALIFIED).orElse(false);

        // Evaluate job match against candidate profile
        MatchResultDto matchResult = resumeMatchingService.evaluateJob(
                jobDto, activeProfile, candidateSkills, scanStartTime);

        // Save or update in database
        JobPosting savedJob = jobStorageService.saveOrUpdateJob(jobDto, matchResult, scanRun);

        // Record to output files (matched_jobs.txt, manual_review_jobs.txt, all_scanned_jobs.csv)
        outputFileService.recordJobEvaluation(savedJob, matchResult);

        counters.handled++;
        if (savedJob.getId() != null) {
            counters.handledJobIds.add(savedJob.getId());
        }
        if (jobDto.getDescriptionStatus() != DescriptionStatus.DESCRIPTION_AVAILABLE
                && matchResult.getMatchStatus() != MatchStatus.REJECTED) {
            counters.awaitingDescription++;
        }
        if (matchResult.getMatchStatus() == MatchStatus.QUALIFIED) {
            counters.qualified++;
            if (!alreadyQualified) {
                counters.newMatches.add(savedJob);
            }
        } else if (matchResult.getMatchStatus() == MatchStatus.NEAR_MISS) {
            counters.nearMiss++;
        } else if (matchResult.getMatchStatus() == MatchStatus.NEEDS_MANUAL_REVIEW) {
            counters.manualReview++;
        } else if (matchResult.getMatchStatus() == MatchStatus.REJECTED) {
            counters.rejected++;
        }
    }

    private boolean scoredBeforeResume(JobPosting existing, ResumeProfile activeProfile) {
        return activeProfile != null
                && activeProfile.getCreatedAt() != null
                && existing.getUpdatedAt() != null
                && existing.getUpdatedAt().isBefore(activeProfile.getCreatedAt());
    }

    private void recordFailure(ScanRun scanRun, Exception cause) {
        try {
            scanRun.setStatus(ScanStatus.FAILED);
            scanRun.setCompletedAt(LocalDateTime.now(ZONE_KOLKATA));
            scanRun.setErrorMessage(truncate("Scan execution failed: " + cause.getMessage()));
            scanRunRepository.save(scanRun);
        } catch (Exception e) {
            log.error("Could not record failed scan run: {}", e.getMessage(), e);
        }
    }

    private String truncate(String message) {
        return message.length() > MAX_ERROR_MESSAGE_LENGTH ? message.substring(0, MAX_ERROR_MESSAGE_LENGTH) : message;
    }

    private static class ScanCounters {
        int emailsRetrieved;
        int discovered;
        int handled;
        int qualified;
        int nearMiss;
        int manualReview;
        int rejected;
        int duplicatesSkipped;
        int awaitingDescription;
        final Map<DescriptionSource, Integer> enriched = new EnumMap<>(DescriptionSource.class);
        final Set<Long> handledJobIds = new HashSet<>();
        final List<JobPosting> newMatches = new ArrayList<>();

        int enrichedFrom(DescriptionSource source) {
            return enriched.getOrDefault(source, 0);
        }
    }
}
