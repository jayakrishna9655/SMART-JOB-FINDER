package com.smartjobfinder.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "job_correction_audit")
public class JobCorrectionAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false, length = 40)
    private String runId;

    @Column(name = "job_posting_id", nullable = false)
    private Long jobPostingId;

    @Column(name = "message_id")
    private String messageId;

    @Column(name = "field_name", nullable = false, length = 50)
    private String fieldName;

    @Lob
    @Column(name = "old_value", columnDefinition = "TEXT")
    private String oldValue;

    @Lob
    @Column(name = "new_value", columnDefinition = "TEXT")
    private String newValue;

    @Column(name = "corrected_at")
    private LocalDateTime correctedAt = LocalDateTime.now();

    public JobCorrectionAudit() {
    }

    public JobCorrectionAudit(String runId, Long jobPostingId, String messageId,
                              String fieldName, String oldValue, String newValue) {
        this.runId = runId;
        this.jobPostingId = jobPostingId;
        this.messageId = messageId;
        this.fieldName = fieldName;
        this.oldValue = oldValue;
        this.newValue = newValue;
    }

    public Long getId() {
        return id;
    }

    public String getRunId() {
        return runId;
    }

    public Long getJobPostingId() {
        return jobPostingId;
    }

    public String getMessageId() {
        return messageId;
    }

    public String getFieldName() {
        return fieldName;
    }

    public String getOldValue() {
        return oldValue;
    }

    public String getNewValue() {
        return newValue;
    }

    public LocalDateTime getCorrectedAt() {
        return correctedAt;
    }
}
