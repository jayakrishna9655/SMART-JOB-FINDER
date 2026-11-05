package com.smartjobfinder.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.enums.DescriptionSource;

import java.util.List;
import java.util.Map;

/**
 * Result of retrying stored jobs that have no full description.
 *
 * @param checked             jobs looked at
 * @param recovered           jobs that now have a full description and were scored again
 * @param awaitingDescription jobs still waiting for a description, in manual review
 * @param rejected            jobs that failed a gate even without their description, such as being too old
 * @param recoveredBySource   recovered jobs per description source
 * @param newMatches          recovered jobs that now qualify
 */
public record RecoverySummary(int checked,
                              int recovered,
                              int awaitingDescription,
                              int rejected,
                              Map<DescriptionSource, Integer> recoveredBySource,
                              @JsonIgnore List<JobPosting> newMatches) {

    public static RecoverySummary empty() {
        return new RecoverySummary(0, 0, 0, 0, Map.of(), List.of());
    }

    public int recoveredFrom(DescriptionSource source) {
        return recoveredBySource.getOrDefault(source, 0);
    }
}
