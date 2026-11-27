-- Audit trail for the email reprocessing that corrects job titles, companies and locations read by the
-- old parser, and the new extraction figures in the scan report. No existing data is changed.

CREATE TABLE IF NOT EXISTS job_correction_audit (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    run_id VARCHAR(40) NOT NULL,
    job_posting_id BIGINT NOT NULL,
    message_id VARCHAR(255) NULL,
    field_name VARCHAR(50) NOT NULL,
    old_value TEXT NULL,
    new_value TEXT NULL,
    corrected_at TIMESTAMP NULL
);

CREATE INDEX idx_job_correction_audit_job ON job_correction_audit (job_posting_id);
CREATE INDEX idx_job_correction_audit_run ON job_correction_audit (run_id);

ALTER TABLE scan_runs ADD COLUMN emails_ignored_non_job INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN jobs_with_company INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN jobs_unknown_company INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN jobs_title_separated INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN jobs_with_location INT DEFAULT 0;
