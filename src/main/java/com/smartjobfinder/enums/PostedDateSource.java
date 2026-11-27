package com.smartjobfinder.enums;

/** Where a job's posting date came from. Only a stated date is used for the age limit. */
public enum PostedDateSource {
    /** "Posted 3 hours ago" written in the alert email, counted from when the email arrived. */
    EMAIL_TEXT,
    GREENHOUSE,
    LEVER,
    SMARTRECRUITERS,
    /** Entered by the user with a pasted description or a manual job. */
    MANUAL,
    /** Set by an older version of the app, which could fill in a guess; treated as unknown. */
    UNVERIFIED;

    public boolean isVerified() {
        return this != UNVERIFIED;
    }
}
