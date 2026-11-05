package com.smartjobfinder.dto;

import java.util.ArrayList;
import java.util.List;

public class GateCheckResult {

    private boolean passed = true;
    private boolean requiresManualReview = false;
    private List<String> failureReasons = new ArrayList<>();
    private List<String> manualReviewReasons = new ArrayList<>();

    public boolean isPassed() {
        return passed;
    }

    public void setPassed(boolean passed) {
        this.passed = passed;
    }

    public boolean isRequiresManualReview() {
        return requiresManualReview;
    }

    public void setRequiresManualReview(boolean requiresManualReview) {
        this.requiresManualReview = requiresManualReview;
    }

    public List<String> getFailureReasons() {
        return failureReasons;
    }

    public void addFailureReason(String reason) {
        this.passed = false;
        this.failureReasons.add(reason);
    }

    public List<String> getManualReviewReasons() {
        return manualReviewReasons;
    }

    public void addManualReviewReason(String reason) {
        this.requiresManualReview = true;
        this.manualReviewReasons.add(reason);
    }
}

