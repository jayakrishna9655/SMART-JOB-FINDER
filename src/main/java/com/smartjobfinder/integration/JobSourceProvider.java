package com.smartjobfinder.integration;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.JobSourceType;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

public interface JobSourceProvider {

    JobSourceType getSourceType();

    boolean isEnabled();

    List<DiscoveredJobDto> fetchJobs(LocalDateTime since);

    /** Returns and clears errors from the last fetch that did not abort it. */
    default List<String> consumeErrors() {
        return List.of();
    }

    /** Returns and clears how many source items, such as emails, the last fetch read. */
    default int consumeItemsRead() {
        return 0;
    }

    /** Adds this source's own figures to the scan report, after acknowledge. */
    default void contributeTo(ScanRun scanRun) {
    }

    /** Called once fetched jobs are handled; jobs whose source ref failed must come back on the next scan. */
    default void acknowledge(Set<String> failedSourceRefs) {
    }

    default void acknowledgeFailures(Map<String, String> failureReasons) {
        acknowledge(failureReasons.keySet());
    }
}

