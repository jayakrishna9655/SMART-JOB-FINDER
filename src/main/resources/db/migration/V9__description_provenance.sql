-- Where each full description came from, for checking that it belongs to the right job, and the SmartRecruiters
-- scan figure. Only columns are added; no existing data is changed.

ALTER TABLE job_postings ADD COLUMN description_source_posting_id VARCHAR(100) NULL;
ALTER TABLE job_postings ADD COLUMN description_retrieved_at TIMESTAMP NULL;
ALTER TABLE job_postings ADD COLUMN description_match_evidence VARCHAR(255) NULL;

ALTER TABLE scan_runs ADD COLUMN jobs_enriched_smartrecruiters INT DEFAULT 0;
