package com.smartjobfinder.enums;

/** Where a stored job description came from. */
public enum DescriptionSource {
    MANUAL,
    GREENHOUSE,
    LEVER,
    SMARTRECRUITERS,
    /** Reserved. No company careers source is enabled: the app does not read arbitrary websites. */
    COMPANY_CAREERS,
    /** Read from LinkedIn pages by an earlier version of the app; kept, never fetched again. */
    LINKEDIN_PAGE
}
