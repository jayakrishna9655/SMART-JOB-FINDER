package com.smartjobfinder.integration.manual;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.enums.PostedDateSource;
import com.smartjobfinder.enums.WorkMode;
import com.smartjobfinder.integration.JobSourceProvider;
import com.smartjobfinder.util.UrlNormalizationUtils;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

@Component
public class ManualJobSource implements JobSourceProvider {

    private final Queue<DiscoveredJobDto> manualQueue = new ConcurrentLinkedQueue<>();

    @Override
    public JobSourceType getSourceType() {
        return JobSourceType.MANUAL;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    public void submitJob(String title, String company, String location, WorkMode workMode,
                          String experience, String description, String url, LocalDateTime postedAt) {
        DiscoveredJobDto job = new DiscoveredJobDto();
        String normalizedUrl = UrlNormalizationUtils.normalizeUrl(url);
        job.setExternalJobId("manual-" + UUID.nameUUIDFromBytes(normalizedUrl.getBytes(StandardCharsets.UTF_8)));
        job.setTitle(title);
        job.setCompany(company);
        job.setLocation(location);
        job.setWorkMode(workMode != null ? workMode : WorkMode.UNKNOWN);
        job.setExperienceRequired(experience);
        job.setJobDescription(description);
        job.setOriginalUrl(url);
        job.setNormalizedUrl(normalizedUrl);
        // Only a date the user gives; an unknown date sends the job to manual review instead of being guessed
        job.setPostedAt(postedAt);
        job.setPostedAtSource(postedAt != null ? PostedDateSource.MANUAL : null);
        job.setSource(JobSourceType.MANUAL);
        if (description != null && !description.isBlank()) {
            job.setDescriptionStatus(DescriptionStatus.DESCRIPTION_AVAILABLE);
            job.setDescriptionSource(DescriptionSource.MANUAL);
            job.setDescriptionSourceUrl(url);
        } else {
            job.setDescriptionStatus(DescriptionStatus.PENDING_ENRICHMENT);
        }

        manualQueue.offer(job);
    }

    @Override
    public List<DiscoveredJobDto> fetchJobs(LocalDateTime since) {
        List<DiscoveredJobDto> result = new ArrayList<>();
        while (!manualQueue.isEmpty()) {
            DiscoveredJobDto job = manualQueue.poll();
            if (job != null) {
                result.add(job);
            }
        }
        return result;
    }
}

