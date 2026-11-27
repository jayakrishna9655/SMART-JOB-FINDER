package com.smartjobfinder.service.job;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.enums.JobSourceType;

/** Turns a stored job back into the form the matching engine reads. */
public final class JobPostingMapper {

    private JobPostingMapper() {
    }

    public static DiscoveredJobDto toDto(JobPosting job) {
        DiscoveredJobDto dto = new DiscoveredJobDto();
        dto.setExternalJobId(job.getExternalJobId());
        dto.setTitle(job.getTitle());
        dto.setCompany(job.getCompany());
        dto.setLocation(job.getLocation());
        dto.setWorkMode(job.getWorkMode());
        dto.setExperienceRequired(job.getExperienceRequired());
        dto.setSalaryInformation(job.getSalaryInformation());
        dto.setJobDescription(job.getJobDescription());
        dto.setPostedAt(job.getPostedAt());
        dto.setPostedAtSource(job.getPostedAtSource());
        dto.setOriginalUrl(job.getOriginalUrl());
        dto.setNormalizedUrl(job.getNormalizedUrl());
        dto.setSource(JobSourceType.valueOf(job.getSource()));
        dto.setDescriptionStatus(job.getDescriptionStatus());
        dto.setDescriptionSource(job.getDescriptionSource());
        dto.setDescriptionSourceUrl(job.getDescriptionSourceUrl());
        dto.setDescriptionSourcePostingId(job.getDescriptionSourcePostingId());
        dto.setDescriptionRetrievedAt(job.getDescriptionRetrievedAt());
        dto.setDescriptionMatchEvidence(job.getDescriptionMatchEvidence());
        dto.setEmailSnippet(job.getEmailSnippet());
        dto.setEmailReceivedAt(job.getEmailReceivedAt());
        dto.setSourceRef(job.getSourceEmailId());
        return dto;
    }
}
