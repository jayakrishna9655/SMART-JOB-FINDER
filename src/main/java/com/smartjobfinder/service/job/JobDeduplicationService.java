package com.smartjobfinder.service.job;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.repository.JobPostingRepository;
import com.smartjobfinder.util.UrlNormalizationUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class JobDeduplicationService {

    private static final Logger log = LoggerFactory.getLogger(JobDeduplicationService.class);

    private final JobPostingRepository jobPostingRepository;

    public JobDeduplicationService(JobPostingRepository jobPostingRepository) {
        this.jobPostingRepository = jobPostingRepository;
    }

    @Transactional(readOnly = true)
    public Optional<JobPosting> findDuplicate(DiscoveredJobDto jobDto) {
        if (jobDto == null) {
            return Optional.empty();
        }

        // Tier 1: Check Source + External Job ID
        if (jobDto.getSource() != null && jobDto.getExternalJobId() != null && !jobDto.getExternalJobId().isBlank()) {
            Optional<JobPosting> byId = jobPostingRepository.findBySourceAndExternalJobId(
                    jobDto.getSource().name(), jobDto.getExternalJobId());
            if (byId.isPresent()) {
                log.debug("Duplicate detected by Source + External ID: {}", jobDto.getExternalJobId());
                return byId;
            }
        }

        // Tier 2: Check Normalized URL
        if (jobDto.getNormalizedUrl() != null && !jobDto.getNormalizedUrl().isBlank()) {
            String hash = UrlNormalizationUtils.sha256Hex(jobDto.getNormalizedUrl());
            Optional<JobPosting> byUrl = jobPostingRepository.findByNormalizedUrlHash(hash).stream()
                    .filter(existing -> jobDto.getNormalizedUrl().equals(existing.getNormalizedUrl()))
                    .filter(existing -> !isDifferentPosting(jobDto, existing))
                    .findFirst();
            if (byUrl.isPresent()) {
                log.debug("Duplicate detected by Normalized URL: {}", jobDto.getNormalizedUrl());
                return byUrl;
            }
        }

        // Tier 3: Fallback comparison using Company, Title, and Location
        if (jobDto.getCompany() != null && jobDto.getTitle() != null && jobDto.getLocation() != null) {
            List<JobPosting> matching = jobPostingRepository.findByCompanyTitleLocation(
                    jobDto.getCompany().trim(), jobDto.getTitle().trim(), jobDto.getLocation().trim());
            Optional<JobPosting> byDetails = matching.stream()
                    .filter(existing -> !isDifferentPosting(jobDto, existing))
                    .findFirst();
            if (byDetails.isPresent()) {
                log.debug("Duplicate detected by Company + Title + Location: {} at {}", jobDto.getTitle(), jobDto.getCompany());
                return byDetails;
            }
        }

        return Optional.empty();
    }

    private boolean isDifferentPosting(DiscoveredJobDto jobDto, JobPosting existing) {
        return jobDto.getSource() != null
                && jobDto.getSource().name().equals(existing.getSource())
                && jobDto.getExternalJobId() != null && !jobDto.getExternalJobId().isBlank()
                && existing.getExternalJobId() != null
                && !jobDto.getExternalJobId().equals(existing.getExternalJobId());
    }
}

