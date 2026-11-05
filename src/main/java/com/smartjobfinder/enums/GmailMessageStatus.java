package com.smartjobfinder.enums;

/** Processing checkpoint of one Gmail alert email. */
public enum GmailMessageStatus {
    /** Listed by Gmail, not yet opened. */
    DISCOVERED,
    /** Opened and read; its jobs are not saved yet. */
    FETCHED,
    /** Its jobs are saved. Never fetched again. */
    PROCESSED,
    /** Something went wrong; read again on the next scan. */
    FAILED_RETRYABLE,
    /** Gone from Gmail, or gave no jobs several times. Not fetched again. */
    FAILED_PERMANENT;

    public boolean isDone() {
        return this == PROCESSED || this == FAILED_PERMANENT;
    }
}
