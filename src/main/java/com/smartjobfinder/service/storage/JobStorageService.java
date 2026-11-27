package com.smartjobfinder.service.storage;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.dto.MatchResultDto;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.entity.JobSkillMatch;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.exception.JobFinderException;
import com.smartjobfinder.repository.JobPostingRepository;
import com.smartjobfinder.service.job.JobDeduplicationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
public class JobStorageService {

    private static final Logger log = LoggerFactory.getLogger(JobStorageService.class);

    private final JobPostingRepository jobPostingRepository;
    private final JobDeduplicationService deduplicationService;

    public JobStorageService(JobPostingRepository jobPostingRepository,
                             JobDeduplicationService deduplicationService) {
        this.jobPostingRepository = jobPostingRepository;
        this.deduplicationService = deduplicationService;
    }

    @Transactional
    public JobPosting saveOrUpdateJob(DiscoveredJobDto dto, MatchResultDto matchResult, ScanRun scanRun) {
        Optional<JobPosting> existingOpt = deduplicationService.findDuplicate(dto);

        JobPosting job;
        if (existingOpt.isPresent()) {
            job = existingOpt.get();
            log.info("Updating existing duplicate job ID {} ({})", job.getId(), job.getTitle());
            mergeInto(job, dto);
        } else {
            job = newJob(dto);
        }
        return saveEvaluation(job, matchResult, scanRun);
    }

    /** Re-saves a stored job after its description changed or it was scored again. */
    @Transactional
    public JobPosting updateExistingJob(Long jobId, DiscoveredJobDto dto, MatchResultDto matchResult, ScanRun scanRun) {
        JobPosting job = jobPostingRepository.findById(jobId)
                .orElseThrow(() -> new JobFinderException("Job " + jobId + " no longer exists."));
        mergeInto(job, dto);
        return saveEvaluation(job, matchResult, scanRun != null ? scanRun : job.getScanRun());
    }

    private JobPosting newJob(DiscoveredJobDto dto) {
        JobPosting job = new JobPosting();
        job.setExternalJobId(dto.getExternalJobId());
        job.setTitle(dto.getTitle());
        job.setCompany(dto.getCompany());
        job.setLocation(dto.getLocation());
        job.setWorkMode(dto.getWorkMode());
        job.setExperienceRequired(dto.getExperienceRequired());
        job.setSalaryInformation(dto.getSalaryInformation());
        job.setJobDescription(dto.getJobDescription());
        job.setPostedAt(dto.getPostedAt());
        job.setPostedAtSource(dto.getPostedAt() != null ? dto.getPostedAtSource() : null);
        job.setOriginalUrl(dto.getOriginalUrl());
        job.setNormalizedUrl(dto.getNormalizedUrl());
        job.setSource(dto.getSource().name());
        job.setDescriptionStatus(dto.getDescriptionStatus());
        job.setDescriptionSource(dto.getDescriptionSource());
        job.setDescriptionSourceUrl(dto.getDescriptionSourceUrl());
        job.setDescriptionSourcePostingId(dto.getDescriptionSourcePostingId());
        job.setDescriptionRetrievedAt(dto.getDescriptionRetrievedAt());
        job.setDescriptionMatchEvidence(dto.getDescriptionMatchEvidence());
        job.setEmailSnippet(dto.getEmailSnippet());
        job.setEmailReceivedAt(dto.getEmailReceivedAt());
        if (dto.getSource() == JobSourceType.LINKEDIN_EMAIL) {
            job.setSourceEmailId(dto.getSourceRef());
        }
        return job;
    }

    /** A full description is never replaced by an email preview, and original email details are kept. */
    private void mergeInto(JobPosting job, DiscoveredJobDto dto) {
        if (dto.getDescriptionStatus() == DescriptionStatus.DESCRIPTION_AVAILABLE) {
            job.setJobDescription(dto.getJobDescription());
            job.setDescriptionStatus(DescriptionStatus.DESCRIPTION_AVAILABLE);
            job.setDescriptionSource(dto.getDescriptionSource());
            job.setDescriptionSourceUrl(dto.getDescriptionSourceUrl());
            if (dto.getDescriptionSourcePostingId() != null) {
                job.setDescriptionSourcePostingId(dto.getDescriptionSourcePostingId());
            }
            if (dto.getDescriptionRetrievedAt() != null) {
                job.setDescriptionRetrievedAt(dto.getDescriptionRetrievedAt());
            }
            if (dto.getDescriptionMatchEvidence() != null) {
                job.setDescriptionMatchEvidence(dto.getDescriptionMatchEvidence());
            }
        } else if (job.getDescriptionStatus() != DescriptionStatus.DESCRIPTION_AVAILABLE) {
            job.setDescriptionStatus(dto.getDescriptionStatus());
            if (dto.getJobDescription() != null && dto.getJobDescription().length()
                    > (job.getJobDescription() != null ? job.getJobDescription().length() : 0)) {
                job.setJobDescription(dto.getJobDescription());
            }
        }
        // A stated date is never replaced by an unverified one
        if (dto.getPostedAt() != null && (isVerified(dto.getPostedAtSource()) || !isVerified(job.getPostedAtSource()))) {
            job.setPostedAt(dto.getPostedAt());
            job.setPostedAtSource(dto.getPostedAtSource());
        }
        if (isUnknown(job.getLocation()) && !isUnknown(dto.getLocation())) {
            job.setLocation(dto.getLocation());
        }
        if (job.getEmailSnippet() == null) {
            job.setEmailSnippet(dto.getEmailSnippet());
        }
        if (job.getEmailReceivedAt() == null) {
            job.setEmailReceivedAt(dto.getEmailReceivedAt());
        }
        if (job.getSourceEmailId() == null && dto.getSource() == JobSourceType.LINKEDIN_EMAIL) {
            job.setSourceEmailId(dto.getSourceRef());
        }
        job.setUpdatedAt(LocalDateTime.now());
    }

    private boolean isVerified(com.smartjobfinder.enums.PostedDateSource source) {
        return source != null && source.isVerified();
    }

    private boolean isUnknown(String location) {
        return location == null || location.isBlank() || location.equalsIgnoreCase("Location Unspecified");
    }

    private JobPosting saveEvaluation(JobPosting job, MatchResultDto matchResult, ScanRun scanRun) {
        job.setMatchScore(matchResult.getMatchScore());
        job.setMatchStatus(matchResult.getMatchStatus());
        job.setMatchExplanation(matchResult.getExplanation());
        job.setScanRun(scanRun);

        JobPosting saved = jobPostingRepository.save(job);

        // Update skill matches
        saved.getSkillMatches().clear();

        for (String skill : matchResult.getMatchedSkills()) {
            saved.getSkillMatches().add(new JobSkillMatch(saved, skill, true, true, 2));
        }
        for (String skill : matchResult.getMissingSkills()) {
            saved.getSkillMatches().add(new JobSkillMatch(saved, skill, false, false, 1));
        }

        return saved;
    }
}
