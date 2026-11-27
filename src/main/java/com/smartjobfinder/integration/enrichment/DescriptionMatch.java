package com.smartjobfinder.integration.enrichment;

import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.PostedDateSource;

import java.time.LocalDateTime;

/**
 * A posting a provider found for a discovered job.
 *
 * @param postedAt       the date the source states, or null; never guessed
 * @param postedAtSource where that date came from, or null when there is none
 * @param evidence       why the provider is sure it is the same job
 */
public record DescriptionMatch(DescriptionSource source,
                               String description,
                               String sourceUrl,
                               LocalDateTime postedAt,
                               PostedDateSource postedAtSource,
                               String location,
                               String evidence,
                               String sourcePostingId) {
}
