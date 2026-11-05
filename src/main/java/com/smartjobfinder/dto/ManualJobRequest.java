package com.smartjobfinder.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ManualJobRequest(
        @NotBlank String title,
        @NotBlank String company,
        String location,
        String workMode,
        String experience,
        @NotBlank String description,
        @NotBlank @Pattern(regexp = "(?i)^https?://.+") String url,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}(T\\d{2}:\\d{2}(:\\d{2})?)?$") String postedAt) {
}
