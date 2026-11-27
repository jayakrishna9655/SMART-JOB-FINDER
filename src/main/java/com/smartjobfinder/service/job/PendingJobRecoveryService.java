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
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.enums.PostedDateSource;
import com.smartjobfinder.exception.JobFinderException;
import com.smartjobfinder.integration.enrichment.JobEnrichmentService;
import com.smartjobfinder.integration.enrichment.JobEnrichmentService.EnrichmentResult;
import com.smartjobfinder.repository.JobPostingRepository;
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
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keeps jobs without a full description: retries the description sources for them,
 * accepts a description pasted on the dashboard, and scores each job again once its description is known.
 * Jobs are updated in place, never deleted or duplicated.
 */
@Service
public class PendingJobRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(PendingJobRecoveryService.class);
    private static final ZoneId ZONE_KOLKATA = ZoneId.of("Asia/Kolkata");
    public static final int MIN_MANUAL_DESCRIPTION_LENGTH = 100;

    private final JobPostingRepository jobPostingRepository;
    private final JobEnrichmentService enrichmentService;
    private final ResumeMatchingService resumeMatchingService;
    private final JobStorageService jobStorageService;
    private final OutputFileService outputFileService;
    private final ResumeProfileService resumeProfileService;
    private final TelegramNotifier telegramNotifier;
    private final JobFinderProperties properties;

    public PendingJobRecoveryService(JobPostingRepository jobPostingRepository,
                                     JobEnrichmentService enrichmentService,
                                     ResumeMatchingService resumeMatchingService,
                                     JobStorageService jobStorageService,
                                     OutputFileService outputFileService,
                                     ResumeProfileService resumeProfileService,
                                     TelegramNotifier telegramNotifier,
                                     JobFinderProperties properties) {
        this.jobPostingRepository = jobPostingRepository;
        this.enrichmentService = enrichmentService;
        this.resumeMatchingService = resumeMatchingService;
        this.jobStorageService = jobStorageService;
        this.outputFileService = outputFileService;
        this.resumeProfileService = resumeProfileService;
        this.telegramNotifier = telegramNotifier;
        this.properties = properties;
    }

    public StoredJobCounts storedJobCounts() {
        return new StoredJobCounts(
                (int) jobPostingRepository.count(),
                (int) jobPostingRepository.countByDescriptionStatusNotAndMatchStatusNot(
                        DescriptionStatus.DESCRIPTION_AVAILABLE, MatchStatus.REJECTED));
    }

    /** The resume's skills, or the configured skills when no resume is uploaded. */
    public List<ResumeSkill> candidateSkills(ResumeProfile activeProfile) {
        List<ResumeSkill> skills = activeProfile != null ? resumeProfileService.getActiveSkills() : List.of();
        if (skills != null && !skills.isEmpty()) {
            return skills;
        }
        List<ResumeSkill> configured = new ArrayList<>();
        for (String name : properties.getCandidate().getCoreTechnologies()) {
            configured.add(new ResumeSkill(null, name, "CONFIGURED", true));
        }
        for (String name : properties.getCandidate().getAdditionalTechnologies()) {
            configured.add(new ResumeSkill(null, name, "CONFIGURED", false));
        }
        return configured;
    }

    /** Runs outside a scan, for the dashboard button and the API. */
    public RecoverySummary recoverPendingJobs() {
        enrichmentService.startScan();
        ResumeProfile profile = resumeProfileService.getActiveProfile().orElse(null);
        outputFileService.beginBatch();
        try {
            RecoverySummary summary = recoverPendingJobs(null, profile, candidateSkills(profile),
                    LocalDateTime.now(ZONE_KOLKATA), Set.of());
            outputFileService.endBatch();
            telegramNotifier.notifyNewMatches(summary.newMatches());
            return summary;
        } catch (RuntimeException e) {
            outputFileService.endBatch();
            throw e;
        }
    }

    /**
     * Retries every stored job without a full description, except rejected ones.
     *
     * @param skipJobIds jobs this scan has just handled
     */
    public RecoverySummary recoverPendingJobs(ScanRun scanRun, ResumeProfile profile, List<ResumeSkill> skills,
                                              LocalDateTime now, Set<Long> skipJobIds) {
        int checked = 0;
        int recovered = 0;
        int awaiting = 0;
        int rejected = 0;
        Map<DescriptionSource, Integer> bySource = new EnumMap<>(DescriptionSource.class);
        List<JobPosting> newMatches = new ArrayList<>();

        List<JobPosting> pending = jobPostingRepository.findByDescriptionStatusNotAndMatchStatusNot(
                DescriptionStatus.DESCRIPTION_AVAILABLE, MatchStatus.REJECTED);
        for (JobPosting job : pending) {
            if (skipJobIds.contains(job.getId())) {
                continue;
            }
            checked++;
            try {
                DiscoveredJobDto dto = JobPostingMapper.toDto(job);
                EnrichmentResult enrichment = enrichmentService.enrich(dto);
                boolean statusChanged = job.getMatchStatus() != MatchStatus.NEEDS_MANUAL_REVIEW
                        || job.getDescriptionStatus() != dto.getDescriptionStatus();
                if (!enrichment.found() && !statusChanged) {
                    awaiting++;
                    continue;
                }

                MatchResultDto result = resumeMatchingService.evaluateJob(dto, profile, skills, now);
                JobPosting saved = jobStorageService.updateExistingJob(job.getId(), dto, result, scanRun);
                outputFileService.recordJobEvaluation(saved, result);

                if (enrichment.found()) {
                    recovered++;
                    bySource.merge(enrichment.source(), 1, Integer::sum);
                    if (saved.getMatchStatus() == MatchStatus.QUALIFIED) {
                        newMatches.add(saved);
                    }
                }
                if (saved.getMatchStatus() == MatchStatus.REJECTED) {
                    rejected++;
                } else if (saved.getDescriptionStatus() != DescriptionStatus.DESCRIPTION_AVAILABLE) {
                    awaiting++;
                }
            } catch (Exception e) {
                // One bad job must not stop the others
                awaiting++;
                log.error("Could not retry job {} ('{}'): {}", job.getId(), job.getTitle(), e.getMessage(), e);
            }
        }

        if (checked > 0) {
            log.info("Pending job recovery: checked={}, recovered={}, awaitingDescription={}, rejected={}, bySource={}",
                    checked, recovered, awaiting, rejected, bySource);
        }
        return new RecoverySummary(checked, recovered, awaiting, rejected, bySource, newMatches);
    }

    /**
     * Saves a description pasted on the dashboard for a stored job and scores the job again.
     *
     * @param sourceUrl where the description was copied from; the job's own link when empty
     * @param postedAt  the posting date shown with the description, or null when unknown
     */
    public JobPosting applyManualDescription(Long jobId, String description, String sourceUrl, LocalDateTime postedAt) {
        JobPosting job = jobPostingRepository.findById(jobId)
                .orElseThrow(() -> new JobFinderException("Job " + jobId + " was not found."));
        String text = description != null ? description.trim() : "";
        if (text.length() < MIN_MANUAL_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException("Paste the complete job description (at least "
                    + MIN_MANUAL_DESCRIPTION_LENGTH + " characters).");
        }
        if (sourceUrl != null && !sourceUrl.isBlank() && !sourceUrl.trim().matches("(?i)^https?://\\S+$")) {
            throw new IllegalArgumentException("The source address must start with http:// or https://.");
        }

        boolean wasQualified = job.getMatchStatus() == MatchStatus.QUALIFIED;
        DiscoveredJobDto dto = JobPostingMapper.toDto(job);
        dto.setJobDescription(text);
        dto.setDescriptionStatus(DescriptionStatus.DESCRIPTION_AVAILABLE);
        dto.setDescriptionSource(DescriptionSource.MANUAL);
        dto.setDescriptionSourceUrl(sourceUrl != null && !sourceUrl.isBlank() ? sourceUrl.trim() : job.getOriginalUrl());
        dto.setDescriptionSourcePostingId(null);
        dto.setDescriptionRetrievedAt(LocalDateTime.now(ZONE_KOLKATA));
        dto.setDescriptionMatchEvidence("pasted on the dashboard");
        if (postedAt != null) {
            dto.setPostedAt(postedAt);
            dto.setPostedAtSource(PostedDateSource.MANUAL);
        }

        ResumeProfile profile = resumeProfileService.getActiveProfile().orElse(null);
        MatchResultDto result = resumeMatchingService.evaluateJob(dto, profile, candidateSkills(profile),
                LocalDateTime.now(ZONE_KOLKATA));
        JobPosting saved = jobStorageService.updateExistingJob(jobId, dto, result, null);
        outputFileService.recordJobEvaluation(saved, result);
        log.info("Saved pasted description for job {} ('{}'); now {} at {}%.",
                jobId, saved.getTitle(), saved.getMatchStatus(), saved.getMatchScore());

        if (!wasQualified && saved.getMatchStatus() == MatchStatus.QUALIFIED) {
            telegramNotifier.notifyNewMatches(List.of(saved));
        }
        return saved;
    }

    public record StoredJobCounts(int total, int awaitingDescription) {
    }
}
