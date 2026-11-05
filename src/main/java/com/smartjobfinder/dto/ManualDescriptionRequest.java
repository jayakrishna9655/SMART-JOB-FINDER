package com.smartjobfinder.dto;

/**
 * A full job description pasted on the dashboard.
 *
 * @param sourceUrl where it was copied from; optional
 * @param postedAt  the posting date shown with the job, as 2026-11-02 or 2026-11-02T09:30; optional
 */
public record ManualDescriptionRequest(String description, String sourceUrl, String postedAt) {
}
