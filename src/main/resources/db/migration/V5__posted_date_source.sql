-- Posting dates now record where they came from. Only a date the job's source states counts for the age limit.
-- No rows are deleted.

ALTER TABLE job_postings ADD COLUMN posted_at_source VARCHAR(30) NULL;

UPDATE job_postings SET posted_at_source = source
    WHERE posted_at IS NOT NULL AND source IN ('GREENHOUSE', 'LEVER');

-- Older versions filled in a guessed date for email and manual jobs, so those dates are not trusted
UPDATE job_postings SET posted_at_source = 'UNVERIFIED'
    WHERE posted_at IS NOT NULL AND posted_at_source IS NULL;

-- Jobs rejected only because their alert email was old go back to the waiting list, to be checked again
UPDATE job_postings SET match_status = 'NEEDS_MANUAL_REVIEW', description_status = 'PENDING_ENRICHMENT'
    WHERE match_status = 'REJECTED'
      AND description_status <> 'DESCRIPTION_AVAILABLE'
      AND match_explanation LIKE '%alert email for this job arrived%';
