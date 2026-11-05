package com.smartjobfinder.exception;

public class JobFinderException extends RuntimeException {
    public JobFinderException(String message) {
        super(message);
    }

    public JobFinderException(String message, Throwable cause) {
        super(message, cause);
    }
}

