package com.smartjobfinder.integration.enrichment;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.enums.DescriptionSource;

import java.util.Optional;

/** Finds the full description of a job discovered elsewhere, such as in a LinkedIn alert email. */
public interface JobDescriptionProvider {

    DescriptionSource getSource();

    boolean isEnabled();

    /** Called once per scan, so each board is downloaded at most once per scan. */
    default void startScan() {
    }

    /** Returns a match only when the job is certainly the same posting; similar titles are not enough. */
    Optional<DescriptionMatch> findDescription(DiscoveredJobDto job) throws Exception;
}
