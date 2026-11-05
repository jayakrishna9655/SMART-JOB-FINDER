package com.smartjobfinder.enums;

public enum DescriptionStatus {
    /** Not yet looked up in any description source. */
    PENDING_ENRICHMENT,
    /** The complete job description is stored, so the job can be scored. */
    DESCRIPTION_AVAILABLE,
    /** Only part of the description is known. */
    PARTIAL_DESCRIPTION,
    /** No configured source has the description; it can be pasted on the dashboard. */
    NEEDS_MANUAL_REVIEW,
    /** A source has the posting but no usable description. */
    SOURCE_UNAVAILABLE
}
