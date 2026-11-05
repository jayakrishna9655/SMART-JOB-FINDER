package com.smartjobfinder.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.enums.PostedDateSource;
import com.smartjobfinder.enums.WorkMode;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "job_postings")
public class JobPosting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "external_job_id")
    private String externalJobId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "company", nullable = false)
    private String company;

    @Column(name = "location")
    private String location;

    @Enumerated(EnumType.STRING)
    @Column(name = "work_mode")
    private WorkMode workMode = WorkMode.UNKNOWN;

    @Column(name = "experience_required")
    private String experienceRequired;

    @Column(name = "min_experience_years")
    private BigDecimal minExperienceYears;

    @Column(name = "max_experience_years")
    private BigDecimal maxExperienceYears;

    @Column(name = "salary_information")
    private String salaryInformation;

    @Lob
    @Column(name = "job_description", columnDefinition = "LONGTEXT")
    private String jobDescription;

    @Column(name = "posted_at")
    private LocalDateTime postedAt;

    @Column(name = "original_url", nullable = false, length = 1000)
    private String originalUrl;

    @Column(name = "normalized_url", nullable = false, length = 500)
    private String normalizedUrl;

    @Column(name = "source", nullable = false)
    private String source;

    @Enumerated(EnumType.STRING)
    @Column(name = "description_status", nullable = false)
    private DescriptionStatus descriptionStatus = DescriptionStatus.PENDING_ENRICHMENT;

    @Enumerated(EnumType.STRING)
    @Column(name = "description_source", length = 50)
    private DescriptionSource descriptionSource;

    @Column(name = "description_source_url", length = 1000)
    private String descriptionSourceUrl;

    /** The job preview from the alert email; never treated as the full description. */
    @Lob
    @Column(name = "email_snippet", columnDefinition = "TEXT")
    private String emailSnippet;

    /** When the alert email arrived. Never used as the posting date. */
    @Column(name = "email_received_at")
    private LocalDateTime emailReceivedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "posted_at_source", length = 30)
    private PostedDateSource postedAtSource;

    @Column(name = "source_email_id")
    private String sourceEmailId;

    @Column(name = "match_score")
    private BigDecimal matchScore = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "match_status", nullable = false)
    private MatchStatus matchStatus = MatchStatus.NEEDS_MANUAL_REVIEW;

    @Lob
    @Column(name = "match_explanation", columnDefinition = "TEXT")
    private String matchExplanation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "scan_run_id")
    @JsonIgnore
    private ScanRun scanRun;

    @OneToMany(mappedBy = "jobPosting", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<JobSkillMatch> skillMatches = new ArrayList<>();

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();

    public JobPosting() {
    }

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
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

    public BigDecimal getMinExperienceYears() {
        return minExperienceYears;
    }

    public void setMinExperienceYears(BigDecimal minExperienceYears) {
        this.minExperienceYears = minExperienceYears;
    }

    public BigDecimal getMaxExperienceYears() {
        return maxExperienceYears;
    }

    public void setMaxExperienceYears(BigDecimal maxExperienceYears) {
        this.maxExperienceYears = maxExperienceYears;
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

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public DescriptionStatus getDescriptionStatus() {
        return descriptionStatus;
    }

    public void setDescriptionStatus(DescriptionStatus descriptionStatus) {
        this.descriptionStatus = descriptionStatus;
    }

    public BigDecimal getMatchScore() {
        return matchScore;
    }

    public void setMatchScore(BigDecimal matchScore) {
        this.matchScore = matchScore;
    }

    public MatchStatus getMatchStatus() {
        return matchStatus;
    }

    public void setMatchStatus(MatchStatus matchStatus) {
        this.matchStatus = matchStatus;
    }

    public String getMatchExplanation() {
        return matchExplanation;
    }

    public void setMatchExplanation(String matchExplanation) {
        this.matchExplanation = matchExplanation;
    }

    public ScanRun getScanRun() {
        return scanRun;
    }

    public void setScanRun(ScanRun scanRun) {
        this.scanRun = scanRun;
    }

    public List<JobSkillMatch> getSkillMatches() {
        return skillMatches;
    }

    public void setSkillMatches(List<JobSkillMatch> skillMatches) {
        this.skillMatches = skillMatches;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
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

    public String getSourceEmailId() {
        return sourceEmailId;
    }

    public void setSourceEmailId(String sourceEmailId) {
        this.sourceEmailId = sourceEmailId;
    }

    public PostedDateSource getPostedAtSource() {
        return postedAtSource;
    }

    public void setPostedAtSource(PostedDateSource postedAtSource) {
        this.postedAtSource = postedAtSource;
    }
}
