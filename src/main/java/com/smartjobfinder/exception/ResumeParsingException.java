package com.smartjobfinder.exception;

public class ResumeParsingException extends JobFinderException {
    public ResumeParsingException(String message) {
        super(message);
    }

    public ResumeParsingException(String message, Throwable cause) {
        super(message, cause);
    }
}

