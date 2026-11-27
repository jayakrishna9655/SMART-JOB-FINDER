package com.smartjobfinder.dto;

import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.enums.PostedDateSource;
import com.smartjobfinder.enums.WorkMode;

import java.time.LocalDateTime;

public class DiscoveredJobDto {

    private String externalJobId;
    private String title;
    private String company;
    private String location;
    private WorkMode workMode = WorkMode.UNKNOWN;
    private String experienceRequired;
    private String salaryInformation;
    private String jobDescription;
    private LocalDateTime postedAt;
    private String originalUrl;
    private String normalizedUrl;
    private JobSourceType source;
    private DescriptionStatus descriptionStatus = DescriptionStatus.PENDING_ENRICHMENT;
    private DescriptionSource descriptionSource;
    private String descriptionSourceUrl;
    private String descriptionSourcePostingId;
    private LocalDateTime descriptionRetrievedAt;
    private String descriptionMatchEvidence;
    private String emailSnippet;
    private LocalDateTime emailReceivedAt;
    private PostedDateSource postedAtSource;
    private String parseLayout;
    private String sourceRef;

    public DiscoveredJobDto() {
    }

    public DiscoveredJobDto(String externalJobId, String title, String company, String location,
                            String originalUrl, JobSourceType source) {
        this.externalJobId = externalJobId;
        this.title = title;
        this.company = company;
        this.location = location;
        this.originalUrl = originalUrl;
        this.source = source;
    }

    public String getSourceRef() {
        return sourceRef;
    }

    public void setSourceRef(String sourceRef) {
        this.sourceRef = sourceRef;
    }

    public String getExternalJobId() {
        return externalJobId;
    }

    public void setExternalJobId(String externalJobId) {
        this.externalJobId = externalJobId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getCompany() {
        return company;
    }

    public void setCompany(String company) {
        this.company = company;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public WorkMode getWorkMode() {
        return workMode;
    }

    public void setWorkMode(WorkMode workMode) {
        this.workMode = workMode;
    }

    public String getExperienceRequired() {
        return experienceRequired;
    }

    public void setExperienceRequired(String experienceRequired) {
        this.experienceRequired = experienceRequired;
    }

    public String getSalaryInformation() {
        return salaryInformation;
    }

    public void setSalaryInformation(String salaryInformation) {
        this.salaryInformation = salaryInformation;
    }

    public String getJobDescription() {
        return jobDescription;
    }

    public void setJobDescription(String jobDescription) {
        this.jobDescription = jobDescription;
    }

    public LocalDateTime getPostedAt() {
        return postedAt;
    }

    public void setPostedAt(LocalDateTime postedAt) {
        this.postedAt = postedAt;
    }

    public String getOriginalUrl() {
        return originalUrl;
    }

    public void setOriginalUrl(String originalUrl) {
        this.originalUrl = originalUrl;
    }

    public String getNormalizedUrl() {
        return normalizedUrl;
    }

    public void setNormalizedUrl(String normalizedUrl) {
        this.normalizedUrl = normalizedUrl;
    }

    public JobSourceType getSource() {
        return source;
    }

    public void setSource(JobSourceType source) {
        this.source = source;
    }

    public DescriptionStatus getDescriptionStatus() {
        return descriptionStatus;
    }

    public void setDescriptionStatus(DescriptionStatus descriptionStatus) {
        this.descriptionStatus = descriptionStatus;
    }

    public DescriptionSource getDescriptionSource() {
        return descriptionSource;
    }

    public void setDescriptionSource(DescriptionSource descriptionSource) {
        this.descriptionSource = descriptionSource;
    }

    public String getDescriptionSourceUrl() {
        return descriptionSourceUrl;
    }

    public void setDescriptionSourceUrl(String descriptionSourceUrl) {
        this.descriptionSourceUrl = descriptionSourceUrl;
    }

    public String getEmailSnippet() {
        return emailSnippet;
    }

    public void setEmailSnippet(String emailSnippet) {
        this.emailSnippet = emailSnippet;
    }

    public LocalDateTime getEmailReceivedAt() {
        return emailReceivedAt;
    }

    public void setEmailReceivedAt(LocalDateTime emailReceivedAt) {
        this.emailReceivedAt = emailReceivedAt;
    }

    public PostedDateSource getPostedAtSource() {
        return postedAtSource;
    }

    public void setPostedAtSource(PostedDateSource postedAtSource) {
        this.postedAtSource = postedAtSource;
    }

    public String getParseLayout() {
        return parseLayout;
    }

    public void setParseLayout(String parseLayout) {
        this.parseLayout = parseLayout;
    }

    public String getDescriptionSourcePostingId() {
        return descriptionSourcePostingId;
    }

    public void setDescriptionSourcePostingId(String descriptionSourcePostingId) {
        this.descriptionSourcePostingId = descriptionSourcePostingId;
    }

    public LocalDateTime getDescriptionRetrievedAt() {
        return descriptionRetrievedAt;
    }

    public void setDescriptionRetrievedAt(LocalDateTime descriptionRetrievedAt) {
        this.descriptionRetrievedAt = descriptionRetrievedAt;
    }

    public String getDescriptionMatchEvidence() {
        return descriptionMatchEvidence;
    }

    public void setDescriptionMatchEvidence(String descriptionMatchEvidence) {
        this.descriptionMatchEvidence = descriptionMatchEvidence;
    }
}
