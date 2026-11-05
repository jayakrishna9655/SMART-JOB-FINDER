package com.smartjobfinder.integration.gmail;

import com.smartjobfinder.exception.JobFinderException;

/** The email no longer exists in Gmail, for example because it was deleted. */
public class GmailMessageGoneException extends JobFinderException {

    public GmailMessageGoneException(String message, Throwable cause) {
        super(message, cause);
    }
}
