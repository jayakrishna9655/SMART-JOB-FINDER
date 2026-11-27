package com.smartjobfinder.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.smartjobfinder.enums.ScanStatus;
import com.smartjobfinder.enums.TriggerType;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "scan_runs")
public class ScanRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt = LocalDateTime.now();

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "last_heartbeat_at")
    private LocalDateTime lastHeartbeatAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ScanStatus status = ScanStatus.IN_PROGRESS;

    @Column(name = "jobs_discovered")
    private Integer jobsDiscovered = 0;

    @Column(name = "jobs_qualified")
    private Integer jobsQualified = 0;

    @Column(name = "jobs_manual_review")
    private Integer jobsManualReview = 0;

    @Column(name = "jobs_near_miss")
    private Integer jobsNearMiss = 0;

    @Column(name = "jobs_rejected")
    private Integer jobsRejected = 0;

    @Column(name = "duplicates_skipped")
    private Integer duplicatesSkipped = 0;

    @Column(name = "emails_retrieved")
    private Integer emailsRetrieved = 0;

    @Column(name = "jobs_enriched_greenhouse")
    private Integer jobsEnrichedGreenhouse = 0;

    @Column(name = "jobs_enriched_lever")
    private Integer jobsEnrichedLever = 0;

    @Column(name = "jobs_enriched_smartrecruiters")
    private Integer jobsEnrichedSmartRecruiters = 0;

    @Column(name = "jobs_enriched_company")
    private Integer jobsEnrichedCompany = 0;

    @Column(name = "jobs_recovered")
    private Integer jobsRecovered = 0;

    @Column(name = "jobs_awaiting_description")
    private Integer jobsAwaitingDescription = 0;

    @Column(name = "total_jobs_stored")
    private Integer totalJobsStored = 0;

    @Column(name = "total_jobs_awaiting_description")
    private Integer totalJobsAwaitingDescription = 0;

    @Column(name = "jobs_newly_pending")
    private Integer jobsNewlyPending = 0;

    @Column(name = "failed_job_saves")
    private Integer failedJobSaves = 0;

    @Column(name = "emails_ignored_non_job")
    private Integer emailsIgnoredNonJob = 0;

    @Column(name = "jobs_with_company")
    private Integer jobsWithCompany = 0;

    @Column(name = "jobs_unknown_company")
    private Integer jobsUnknownCompany = 0;

    @Column(name = "jobs_title_separated")
    private Integer jobsTitleSeparated = 0;

    @Column(name = "jobs_with_location")
    private Integer jobsWithLocation = 0;

    @Column(name = "gmail_ids_discovered")
    private Integer gmailIdsDiscovered = 0;

    @Column(name = "gmail_messages_fetched")
    private Integer gmailMessagesFetched = 0;

    @Column(name = "gmail_messages_processed")
    private Integer gmailMessagesProcessed = 0;

    @Column(name = "gmail_messages_skipped")
    private Integer gmailMessagesSkipped = 0;

    @Column(name = "gmail_messages_pending")
    private Integer gmailMessagesPending = 0;

    @Column(name = "gmail_full_requests")
    private Integer gmailFullRequests = 0;

    @Column(name = "gmail_quota_units")
    private Integer gmailQuotaUnits = 0;

    @Column(name = "gmail_rate_limit_errors")
    private Integer gmailRateLimitErrors = 0;

    @Lob
    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false)
    private TriggerType triggerType = TriggerType.SCHEDULED;

    @OneToMany(mappedBy = "scanRun")
    @JsonIgnore
    private List<JobPosting> jobPostings = new ArrayList<>();

    public ScanRun() {
    }

    public ScanRun(TriggerType triggerType) {
        LocalDateTime now = LocalDateTime.now(java.time.ZoneId.of("Asia/Kolkata"));
        this.triggerType = triggerType;
        this.startedAt = now;
        this.lastHeartbeatAt = now;
        this.status = ScanStatus.IN_PROGRESS;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(LocalDateTime startedAt) {
        this.startedAt = startedAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(LocalDateTime completedAt) {
        this.completedAt = completedAt;
    }

    public LocalDateTime getLastHeartbeatAt() {
        return lastHeartbeatAt;
    }

    public void setLastHeartbeatAt(LocalDateTime lastHeartbeatAt) {
        this.lastHeartbeatAt = lastHeartbeatAt;
    }

    public ScanStatus getStatus() {
        return status;
    }

    public void setStatus(ScanStatus status) {
        this.status = status;
    }

    public Integer getJobsDiscovered() {
        return jobsDiscovered;
    }

    public void setJobsDiscovered(Integer jobsDiscovered) {
        this.jobsDiscovered = jobsDiscovered;
    }

    public Integer getJobsQualified() {
        return jobsQualified;
    }

    public void setJobsQualified(Integer jobsQualified) {
        this.jobsQualified = jobsQualified;
    }

    public Integer getJobsManualReview() {
        return jobsManualReview;
    }

    public void setJobsManualReview(Integer jobsManualReview) {
        this.jobsManualReview = jobsManualReview;
    }

    public Integer getJobsNearMiss() {
        return jobsNearMiss;
    }

    public void setJobsNearMiss(Integer jobsNearMiss) {
        this.jobsNearMiss = jobsNearMiss;
    }

    public Integer getJobsRejected() {
        return jobsRejected;
    }

    public void setJobsRejected(Integer jobsRejected) {
        this.jobsRejected = jobsRejected;
    }

    public Integer getDuplicatesSkipped() {
        return duplicatesSkipped;
    }

    public void setDuplicatesSkipped(Integer duplicatesSkipped) {
        this.duplicatesSkipped = duplicatesSkipped;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public TriggerType getTriggerType() {
        return triggerType;
    }

    public void setTriggerType(TriggerType triggerType) {
        this.triggerType = triggerType;
    }

    public List<JobPosting> getJobPostings() {
        return jobPostings;
    }

    public void setJobPostings(List<JobPosting> jobPostings) {
        this.jobPostings = jobPostings;
    }

    public Integer getEmailsRetrieved() {
        return emailsRetrieved;
    }

    public void setEmailsRetrieved(Integer emailsRetrieved) {
        this.emailsRetrieved = emailsRetrieved;
    }

    public Integer getJobsEnrichedGreenhouse() {
        return jobsEnrichedGreenhouse;
    }

    public void setJobsEnrichedGreenhouse(Integer jobsEnrichedGreenhouse) {
        this.jobsEnrichedGreenhouse = jobsEnrichedGreenhouse;
    }

    public Integer getJobsEnrichedLever() {
        return jobsEnrichedLever;
    }

    public void setJobsEnrichedLever(Integer jobsEnrichedLever) {
        this.jobsEnrichedLever = jobsEnrichedLever;
    }

    public Integer getJobsEnrichedCompany() {
        return jobsEnrichedCompany;
    }

    public void setJobsEnrichedCompany(Integer jobsEnrichedCompany) {
        this.jobsEnrichedCompany = jobsEnrichedCompany;
    }

    public Integer getJobsRecovered() {
        return jobsRecovered;
    }

    public void setJobsRecovered(Integer jobsRecovered) {
        this.jobsRecovered = jobsRecovered;
    }

    public Integer getJobsAwaitingDescription() {
        return jobsAwaitingDescription;
    }

    public void setJobsAwaitingDescription(Integer jobsAwaitingDescription) {
        this.jobsAwaitingDescription = jobsAwaitingDescription;
    }

    public Integer getGmailIdsDiscovered() {
        return gmailIdsDiscovered;
    }

    public void setGmailIdsDiscovered(Integer gmailIdsDiscovered) {
        this.gmailIdsDiscovered = gmailIdsDiscovered;
    }

    public Integer getGmailMessagesFetched() {
        return gmailMessagesFetched;
    }

    public void setGmailMessagesFetched(Integer gmailMessagesFetched) {
        this.gmailMessagesFetched = gmailMessagesFetched;
    }

    public Integer getGmailMessagesProcessed() {
        return gmailMessagesProcessed;
    }

    public void setGmailMessagesProcessed(Integer gmailMessagesProcessed) {
        this.gmailMessagesProcessed = gmailMessagesProcessed;
    }

    public Integer getGmailMessagesSkipped() {
        return gmailMessagesSkipped;
    }

    public void setGmailMessagesSkipped(Integer gmailMessagesSkipped) {
        this.gmailMessagesSkipped = gmailMessagesSkipped;
    }

    public Integer getGmailMessagesPending() {
        return gmailMessagesPending;
    }

    public void setGmailMessagesPending(Integer gmailMessagesPending) {
        this.gmailMessagesPending = gmailMessagesPending;
    }

    public Integer getGmailFullRequests() {
        return gmailFullRequests;
    }

    public void setGmailFullRequests(Integer gmailFullRequests) {
        this.gmailFullRequests = gmailFullRequests;
    }

    public Integer getGmailQuotaUnits() {
        return gmailQuotaUnits;
    }

    public void setGmailQuotaUnits(Integer gmailQuotaUnits) {
        this.gmailQuotaUnits = gmailQuotaUnits;
    }

    public Integer getGmailRateLimitErrors() {
        return gmailRateLimitErrors;
    }

    public void setGmailRateLimitErrors(Integer gmailRateLimitErrors) {
        this.gmailRateLimitErrors = gmailRateLimitErrors;
    }

    public Integer getTotalJobsStored() {
        return totalJobsStored;
    }

    public void setTotalJobsStored(Integer totalJobsStored) {
        this.totalJobsStored = totalJobsStored;
    }

    public Integer getTotalJobsAwaitingDescription() {
        return totalJobsAwaitingDescription;
    }

    public void setTotalJobsAwaitingDescription(Integer totalJobsAwaitingDescription) {
        this.totalJobsAwaitingDescription = totalJobsAwaitingDescription;
    }

    public Integer getJobsNewlyPending() {
        return jobsNewlyPending;
    }

    public void setJobsNewlyPending(Integer jobsNewlyPending) {
        this.jobsNewlyPending = jobsNewlyPending;
    }

    public Integer getFailedJobSaves() {
        return failedJobSaves;
    }

    public void setFailedJobSaves(Integer failedJobSaves) {
        this.failedJobSaves = failedJobSaves;
    }

    public Integer getEmailsIgnoredNonJob() {
        return emailsIgnoredNonJob;
    }

    public void setEmailsIgnoredNonJob(Integer emailsIgnoredNonJob) {
        this.emailsIgnoredNonJob = emailsIgnoredNonJob;
    }

    public Integer getJobsWithCompany() {
        return jobsWithCompany;
    }

    public void setJobsWithCompany(Integer jobsWithCompany) {
        this.jobsWithCompany = jobsWithCompany;
    }

    public Integer getJobsUnknownCompany() {
        return jobsUnknownCompany;
    }

    public void setJobsUnknownCompany(Integer jobsUnknownCompany) {
        this.jobsUnknownCompany = jobsUnknownCompany;
    }

    public Integer getJobsTitleSeparated() {
        return jobsTitleSeparated;
    }

    public void setJobsTitleSeparated(Integer jobsTitleSeparated) {
        this.jobsTitleSeparated = jobsTitleSeparated;
    }

    public Integer getJobsWithLocation() {
        return jobsWithLocation;
    }

    public void setJobsWithLocation(Integer jobsWithLocation) {
        this.jobsWithLocation = jobsWithLocation;
    }

    public Integer getJobsEnrichedSmartRecruiters() {
        return jobsEnrichedSmartRecruiters;
    }

    public void setJobsEnrichedSmartRecruiters(Integer jobsEnrichedSmartRecruiters) {
        this.jobsEnrichedSmartRecruiters = jobsEnrichedSmartRecruiters;
    }
}
