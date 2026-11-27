package com.smartjobfinder.integration.enrichment;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.DescriptionStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/** Fills in missing job descriptions from the configured providers, in order: saved, Greenhouse, Lever. */
@Service
public class JobEnrichmentService {

    private static final Logger log = LoggerFactory.getLogger(JobEnrichmentService.class);
    private static final int MIN_DESCRIPTION_LENGTH = 50;

    /**
     * @param source where the description came from, or null when none was found
     * @param alreadySaved true when it was the description already stored for the job
     */
    public record EnrichmentResult(DescriptionSource source, boolean alreadySaved) {

        static final EnrichmentResult NOT_FOUND = new EnrichmentResult(null, false);

        public boolean found() {
            return source != null;
        }
    }

    private final List<JobDescriptionProvider> providers;
    private final List<String> errors = new CopyOnWriteArrayList<>();

    public JobEnrichmentService(List<JobDescriptionProvider> providers) {
        this.providers = providers.stream().sorted(Comparator.comparing(JobDescriptionProvider::getSource)).toList();
    }

    public void startScan() {
        errors.clear();
        for (JobDescriptionProvider provider : providers) {
            provider.startScan();
        }
    }

    /** Returns and clears provider failures since the last call. */
    public List<String> consumeErrors() {
        List<String> current = new ArrayList<>(errors);
        errors.clear();
        return current;
    }

    /**
     * Sets the job's description and status. A provider that fails is reported and skipped; the others still run.
     * Without a match the job is marked NEEDS_MANUAL_REVIEW, keeping its email preview.
     */
    public EnrichmentResult enrich(DiscoveredJobDto job) {
        if (job.getDescriptionStatus() == DescriptionStatus.DESCRIPTION_AVAILABLE) {
            return new EnrichmentResult(job.getDescriptionSource(), true);
        }

        boolean postingWithoutDescription = false;
        for (JobDescriptionProvider provider : providers) {
            if (!provider.isEnabled()) {
                continue;
            }
            try {
                Optional<DescriptionMatch> match = provider.findDescription(job);
                if (match.isEmpty()) {
                    continue;
                }
                DescriptionMatch found = match.get();
                if (found.description() == null || found.description().trim().length() < MIN_DESCRIPTION_LENGTH) {
                    log.info("{} has '{}' but no usable description.", provider.getSource(), job.getTitle());
                    postingWithoutDescription = true;
                    continue;
                }
                boolean alreadySaved = provider.getSource() == DescriptionSource.MANUAL;
                apply(job, found, alreadySaved);
                log.info("Description for '{}' at '{}' found through {} ({}).",
                        job.getTitle(), job.getCompany(), found.source(), found.evidence());
                return new EnrichmentResult(found.source(), alreadySaved);
            } catch (Exception e) {
                log.warn("{} could not be checked for '{}': {}", provider.getSource(), job.getTitle(), e.getMessage());
                String error = provider.getSource() + " description lookup failed: " + e.getMessage();
                if (!errors.contains(error)) {
                    errors.add(error);
                }
            }
        }

        job.setDescriptionStatus(postingWithoutDescription ? DescriptionStatus.SOURCE_UNAVAILABLE : DescriptionStatus.NEEDS_MANUAL_REVIEW);
        return EnrichmentResult.NOT_FOUND;
    }

    private void apply(DiscoveredJobDto job, DescriptionMatch found, boolean alreadySaved) {
        job.setJobDescription(found.description().trim());
        job.setDescriptionStatus(DescriptionStatus.DESCRIPTION_AVAILABLE);
        job.setDescriptionSource(found.source());
        job.setDescriptionSourceUrl(found.sourceUrl());
        job.setDescriptionSourcePostingId(found.sourcePostingId());
        job.setDescriptionMatchEvidence(
                found.evidence() != null && found.evidence().length() > 255
                        ? found.evidence().substring(0, 255)
                        : found.evidence());
        if (!alreadySaved) {
            job.setDescriptionRetrievedAt(LocalDateTime.now(ZoneId.of("Asia/Kolkata")));
        }
        // A date the source states replaces a missing or unverified one
        boolean hasVerifiedDate = job.getPostedAt() != null && job.getPostedAtSource() != null && job.getPostedAtSource().isVerified();
        if (!hasVerifiedDate && found.postedAt() != null && found.postedAtSource() != null) {
            job.setPostedAt(found.postedAt());
            job.setPostedAtSource(found.postedAtSource());
        }
        if (isUnknownLocation(job.getLocation()) && found.location() != null && !found.location().isBlank()) {
            job.setLocation(found.location());
        }
    }

    private boolean isUnknownLocation(String location) {
        return location == null || location.isBlank() || location.equalsIgnoreCase("Location Unspecified");
    }
}
