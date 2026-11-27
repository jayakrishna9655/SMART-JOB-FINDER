-- Job links can be longer than 1000 characters (LinkedIn alert links carry long tracking codes),
-- so the URL columns become TEXT. TEXT holds every existing value, so nothing is shortened or deleted.
--
-- MySQL cannot index a whole TEXT column, so the index on normalized_url is replaced by an index on
-- normalized_url_hash (SHA-256 of the complete normalized URL), filled for existing jobs by V7_1.
-- Duplicate checks look up the hash and then compare the complete URL. No unique constraint is affected:
-- job_postings has none on these columns.

DROP INDEX idx_job_postings_normalized_url ON job_postings;

ALTER TABLE job_postings MODIFY COLUMN original_url TEXT NOT NULL;
ALTER TABLE job_postings MODIFY COLUMN normalized_url TEXT NOT NULL;
ALTER TABLE job_postings MODIFY COLUMN description_source_url TEXT NULL;

ALTER TABLE job_postings ADD COLUMN normalized_url_hash CHAR(64) NULL;
CREATE INDEX idx_job_postings_normalized_url_hash ON job_postings (normalized_url_hash);

ALTER TABLE scan_runs ADD COLUMN total_jobs_stored INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN total_jobs_awaiting_description INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN jobs_newly_pending INT DEFAULT 0;
ALTER TABLE scan_runs ADD COLUMN failed_job_saves INT DEFAULT 0;
