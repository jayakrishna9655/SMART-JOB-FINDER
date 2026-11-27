package com.smartjobfinder.integration.enrichment;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.service.job.JobDeduplicationService;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Returns the description already saved in MySQL for this job: one pasted on the dashboard,
 * or one found on an earlier scan. Checked first, so a pasted description is never replaced.
 * Pasting itself is handled by PendingJobRecoveryService.applyManualDescription.
 */
@Component
public class ManualJobDescriptionProvider implements JobDescriptionProvider {

    private final JobDeduplicationService deduplicationService;

    public ManualJobDescriptionProvider(JobDeduplicationService deduplicationService) {
        this.deduplicationService = deduplicationService;
    }

    @Override
    public DescriptionSource getSource() {
        return DescriptionSource.MANUAL;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public Optional<DescriptionMatch> findDescription(DiscoveredJobDto job) {
        return deduplicationService.findDuplicate(job)
                .filter(stored -> stored.getDescriptionStatus() == DescriptionStatus.DESCRIPTION_AVAILABLE)
                .map(this::toMatch);
    }

    private DescriptionMatch toMatch(JobPosting stored) {
        DescriptionSource source = stored.getDescriptionSource() != null ? stored.getDescriptionSource() : DescriptionSource.MANUAL;
        return new DescriptionMatch(source, stored.getJobDescription(), stored.getDescriptionSourceUrl(),
                stored.getPostedAt(), stored.getPostedAtSource(), stored.getLocation(),
                stored.getDescriptionMatchEvidence() != null
                        ? stored.getDescriptionMatchEvidence()
                        : "description already saved for this job",
                stored.getDescriptionSourcePostingId());
    }
}
