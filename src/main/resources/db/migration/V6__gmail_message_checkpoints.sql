-- Every Gmail alert email gets a processing state, so a scan that stops halfway loses nothing.
-- All existing rows were written after their jobs were saved, so they are PROCESSED. No rows are deleted.

ALTER TABLE processed_emails ADD COLUMN status VARCHAR(30) NOT NULL DEFAULT 'PROCESSED';
ALTER TABLE processed_emails ADD COLUMN attempt_count INT NOT NULL DEFAULT 0;
ALTER TABLE processed_emails ADD COLUMN last_error VARCHAR(1000) NULL;
ALTER TABLE processed_emails ADD COLUMN updated_at TIMESTAMP NULL;
CREATE INDEX idx_processed_emails_status ON processed_emails (status);

ALTER TABLE scan_runs ADD COLUMN gmail_ids_discovered INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN gmail_messages_fetched INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN gmail_messages_processed INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN gmail_messages_skipped INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN gmail_messages_pending INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN gmail_full_requests INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN gmail_quota_units INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN gmail_rate_limit_errors INT DEFAULT 0;
