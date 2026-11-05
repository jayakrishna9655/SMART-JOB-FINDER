package com.smartjobfinder.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "processed_emails")
public class ProcessedEmail {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "message_id", nullable = false, unique = true)
    private String messageId;

    @Column(name = "subject", length = 500)
    private String subject;

    @Column(name = "sender")
    private String sender;

    @Column(name = "received_at")
    private LocalDateTime receivedAt;

    /** Set when the email's jobs were saved. */
    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    @Column(name = "jobs_extracted_count")
    private Integer jobsExtractedCount = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private com.smartjobfinder.enums.GmailMessageStatus status = com.smartjobfinder.enums.GmailMessageStatus.DISCOVERED;

    @Column(name = "attempt_count", nullable = false)
    private Integer attemptCount = 0;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public ProcessedEmail() {
    }

    public ProcessedEmail(String messageId, String subject, String sender, LocalDateTime receivedAt, Integer jobsExtractedCount) {
        this.messageId = messageId;
        this.subject = subject;
        this.sender = sender;
        this.receivedAt = receivedAt;
        this.jobsExtractedCount = jobsExtractedCount;
        this.processedAt = LocalDateTime.now();
        this.status = com.smartjobfinder.enums.GmailMessageStatus.PROCESSED;
    }

    /** A message Gmail listed that has not been opened yet. */
    public static ProcessedEmail discovered(String messageId) {
        ProcessedEmail email = new ProcessedEmail();
        email.messageId = messageId;
        email.status = com.smartjobfinder.enums.GmailMessageStatus.DISCOVERED;
        email.updatedAt = LocalDateTime.now();
        return email;
    }

    public void moveTo(com.smartjobfinder.enums.GmailMessageStatus newStatus, String error) {
        this.status = newStatus;
        this.lastError = error != null && error.length() > 1000 ? error.substring(0, 1000) : error;
        this.updatedAt = LocalDateTime.now();
        if (newStatus == com.smartjobfinder.enums.GmailMessageStatus.PROCESSED) {
            this.processedAt = this.updatedAt;
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getMessageId() {
        return messageId;
    }

    public void setMessageId(String messageId) {
        this.messageId = messageId;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getSender() {
        return sender;
    }

    public void setSender(String sender) {
        this.sender = sender;
    }

    public LocalDateTime getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(LocalDateTime receivedAt) {
        this.receivedAt = receivedAt;
    }

    public LocalDateTime getProcessedAt() {
        return processedAt;
    }

    public void setProcessedAt(LocalDateTime processedAt) {
        this.processedAt = processedAt;
    }

    public Integer getJobsExtractedCount() {
        return jobsExtractedCount;
    }

    public void setJobsExtractedCount(Integer jobsExtractedCount) {
        this.jobsExtractedCount = jobsExtractedCount;
    }

    public com.smartjobfinder.enums.GmailMessageStatus getStatus() {
        return status;
    }

    public void setStatus(com.smartjobfinder.enums.GmailMessageStatus status) {
        this.status = status;
    }

    public Integer getAttemptCount() {
        return attemptCount;
    }

    public void setAttemptCount(Integer attemptCount) {
        this.attemptCount = attemptCount;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
