package com.smartjobfinder.integration.gmail;

import com.smartjobfinder.exception.JobFinderException;

import java.time.Instant;

/** Gmail refused a request because a usage quota was reached. The sign-in is fine; wait and continue later. */
public class GmailQuotaException extends JobFinderException {

    private final Instant resumeAfter;

    public GmailQuotaException(String message, Instant resumeAfter, Throwable cause) {
        super(message, cause);
        this.resumeAfter = resumeAfter;
    }

    public Instant getResumeAfter() {
        return resumeAfter;
    }
}
