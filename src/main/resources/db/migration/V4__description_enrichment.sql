-- Job descriptions now come from Greenhouse, Lever, company feeds or a pasted copy, never from LinkedIn pages.
-- Existing jobs are kept; only their status names change.

UPDATE job_postings SET description_status = 'DESCRIPTION_AVAILABLE' WHERE description_status = 'COMPLETE';
UPDATE job_postings SET description_status = 'PARTIAL_DESCRIPTION' WHERE description_status = 'PARTIAL';
UPDATE job_postings SET description_status = 'SOURCE_UNAVAILABLE' WHERE description_status = 'UNAVAILABLE';
ALTER TABLE job_postings ALTER COLUMN description_status SET DEFAULT 'PENDING_ENRICHMENT';

ALTER TABLE job_postings ADD COLUMN description_source VARCHAR(50) NULL;
ALTER TABLE job_postings ADD COLUMN description_source_url VARCHAR(1000) NULL;
ALTER TABLE job_postings ADD COLUMN email_snippet TEXT NULL;
ALTER TABLE job_postings ADD COLUMN email_received_at TIMESTAMP NULL;
ALTER TABLE job_postings ADD COLUMN source_email_id VARCHAR(255) NULL;

UPDATE job_postings SET description_source = source
    WHERE description_status = 'DESCRIPTION_AVAILABLE' AND source IN ('GREENHOUSE', 'LEVER', 'MANUAL');
UPDATE job_postings SET description_source = 'LINKEDIN_PAGE'
    WHERE description_status = 'DESCRIPTION_AVAILABLE' AND source = 'LINKEDIN_EMAIL';

ALTER TABLE scan_runs ADD COLUMN emails_retrieved INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN jobs_enriched_greenhouse INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN jobs_enriched_lever INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN jobs_enriched_company INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN jobs_recovered INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN jobs_awaiting_description INT DEFAULT 0;
