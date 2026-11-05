-- =====================================================================================
-- Smart Job Finder: read-only live scan investigation
--
-- Every statement is a SELECT (some use WITH ... SELECT). Nothing is inserted, updated,
-- deleted or created, and no session setting is changed.
--
-- Written for the schema after Flyway migrations V1 to V7.1. Tables and columns used:
--   scan_runs        (V1, V2, V4, V6, V7)
--   job_postings     (V1, V4, V5, V7)
--   processed_emails (V1, V6)
--
-- Run on the home laptop, from C:\Credo System\AIautoJobFinder:
--   "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" --default-character-set=utf8mb4 -u root -p -t smart_job_finder < live-scan-investigation.sql > live-scan-investigation-result.txt
--
-- Gmail message IDs are masked as the first 4 and last 4 characters, e.g. 18f3...a9c2.
-- "Latest scan" means the most recent scan that has finished (status COMPLETED or FAILED).
-- =====================================================================================


-- -------------------------------------------------------------------------------------
-- 1. Emails fetched but not processed in the latest scan
--    An email read in a scan but not PROCESSED is FAILED_RETRYABLE, FAILED_PERMANENT, or
--    FETCHED (read, but the scan stopped before its jobs were saved).
--    last_error 'No jobs found in this email' means the parser found no job cards.
--    The links the parser saw are in logs\application.log ("No jobs found in LinkedIn email").
-- -------------------------------------------------------------------------------------
SELECT '1. Emails fetched but not processed in the latest scan' AS section;

WITH latest AS (
    SELECT id, started_at, completed_at FROM scan_runs
    WHERE status <> 'IN_PROGRESS' ORDER BY id DESC LIMIT 1
)
SELECT CONCAT(LEFT(e.message_id, 4), '...', RIGHT(e.message_id, 4)) AS gmail_message_id,
       e.subject,
       e.sender,
       e.status,
       e.attempt_count,
       e.jobs_extracted_count,
       e.last_error,
       e.received_at,
       e.updated_at
FROM processed_emails e
JOIN latest l ON e.updated_at BETWEEN l.started_at AND l.completed_at
WHERE e.status IN ('FAILED_RETRYABLE', 'FAILED_PERMANENT', 'FETCHED')
ORDER BY e.updated_at;

-- Every email not yet done, whichever scan touched it last, in case the times above do not line up
SELECT '1b. All emails in FAILED_RETRYABLE, FAILED_PERMANENT or FETCHED' AS section;

SELECT CONCAT(LEFT(message_id, 4), '...', RIGHT(message_id, 4)) AS gmail_message_id,
       subject, sender, status, attempt_count, last_error, received_at, updated_at
FROM processed_emails
WHERE status IN ('FAILED_RETRYABLE', 'FAILED_PERMANENT', 'FETCHED')
ORDER BY updated_at DESC
LIMIT 50;


-- -------------------------------------------------------------------------------------
-- 2. Job count reconciliation (the 48-job difference)
--    Each job the scan discovers is either inserted as a new row or updates an existing row
--    (same LinkedIn job ID seen in an earlier scan). Both are linked to the scan through
--    scan_run_id. created_at tells them apart: rows created before the scan started existed already.
--    Note: created_at and started_at are both written in the laptop's own time zone.
-- -------------------------------------------------------------------------------------
SELECT '2a. Latest scan record' AS section;

SELECT id, trigger_type, status, started_at, completed_at,
       jobs_discovered, jobs_newly_pending, jobs_rejected, jobs_qualified, jobs_near_miss, jobs_manual_review,
       duplicates_skipped, failed_job_saves, jobs_recovered, jobs_awaiting_description,
       total_jobs_stored, total_jobs_awaiting_description
FROM scan_runs
WHERE status <> 'IN_PROGRESS'
ORDER BY id DESC
LIMIT 1;

-- inserted + existing_updated should equal jobs_discovered when no older job was re-scored
SELECT '2b. Inserted vs existing jobs updated by the latest scan' AS section;

WITH latest AS (
    SELECT id, started_at, completed_at, jobs_discovered FROM scan_runs
    WHERE status <> 'IN_PROGRESS' ORDER BY id DESC LIMIT 1
)
SELECT l.jobs_discovered                                       AS jobs_discovered_in_scan,
       SUM(j.created_at >= l.started_at)                       AS jobs_inserted_by_scan,
       SUM(j.created_at < l.started_at)                        AS existing_jobs_updated_by_scan,
       l.jobs_discovered - SUM(j.created_at >= l.started_at)   AS discovered_minus_inserted,
       MIN(j.created_at)                                       AS oldest_linked_job_created,
       MAX(j.created_at)                                       AS newest_linked_job_created
FROM latest l
JOIN job_postings j ON j.scan_run_id = l.id
GROUP BY l.id, l.started_at, l.jobs_discovered;

-- The existing jobs this scan updated, to see why they were seen again
SELECT '2c. Existing jobs updated by the latest scan' AS section;

WITH latest AS (
    SELECT id, started_at FROM scan_runs
    WHERE status <> 'IN_PROGRESS' ORDER BY id DESC LIMIT 1
)
SELECT j.id, j.source, j.external_job_id, j.title, j.company,
       j.created_at, j.updated_at, j.match_status, j.description_status,
       CONCAT(LEFT(j.source_email_id, 4), '...', RIGHT(j.source_email_id, 4)) AS first_seen_in_email
FROM job_postings j
JOIN latest l ON j.scan_run_id = l.id
WHERE j.created_at < l.started_at
ORDER BY j.created_at
LIMIT 100;

-- Jobs listed by the processed emails before repeats across emails were removed
SELECT '2d. Jobs listed by the emails processed in the latest scan' AS section;

WITH latest AS (
    SELECT id, started_at, completed_at, jobs_discovered FROM scan_runs
    WHERE status <> 'IN_PROGRESS' ORDER BY id DESC LIMIT 1
)
SELECT COUNT(*)                     AS emails_processed,
       SUM(e.jobs_extracted_count)  AS jobs_listed_in_those_emails,
       MAX(l.jobs_discovered)       AS jobs_discovered_after_removing_repeats
FROM processed_emails e
JOIN latest l ON e.processed_at BETWEEN l.started_at AND l.completed_at
WHERE e.status = 'PROCESSED';

-- Database size before and after the latest scan
SELECT '2e. Jobs stored before and after the latest scan' AS section;

WITH latest AS (
    SELECT started_at FROM scan_runs
    WHERE status <> 'IN_PROGRESS' ORDER BY id DESC LIMIT 1
)
SELECT SUM(j.created_at < l.started_at)                 AS stored_before_scan,
       COUNT(*)                                         AS stored_now,
       COUNT(*) - SUM(j.created_at < l.started_at)      AS added_since_scan_started
FROM job_postings j
CROSS JOIN latest l;


-- -------------------------------------------------------------------------------------
-- 3. Total jobs by description status
--    DESCRIPTION_AVAILABLE = full description stored; the others wait for one.
-- -------------------------------------------------------------------------------------
SELECT '3. Jobs by description status' AS section;

SELECT description_status, COUNT(*) AS jobs
FROM job_postings
GROUP BY description_status
ORDER BY jobs DESC;


-- -------------------------------------------------------------------------------------
-- 4. Total jobs by match status, and both statuses together
-- -------------------------------------------------------------------------------------
SELECT '4. Jobs by match status' AS section;

SELECT match_status, COUNT(*) AS jobs
FROM job_postings
GROUP BY match_status
ORDER BY jobs DESC;

SELECT '4b. Jobs by match status and description status' AS section;

SELECT match_status, description_status, COUNT(*) AS jobs
FROM job_postings
GROUP BY match_status, description_status
ORDER BY jobs DESC;


-- -------------------------------------------------------------------------------------
-- 5. Top 60 companies with jobs awaiting descriptions
--    Rejected jobs are left out. Use this list to look for companies whose Apply link goes
--    to boards.greenhouse.io, job-boards.greenhouse.io or jobs.lever.co.
-- -------------------------------------------------------------------------------------
SELECT '5. Top 60 companies with jobs awaiting descriptions' AS section;

SELECT company,
       COUNT(*)           AS jobs_awaiting_description,
       MIN(title)         AS example_title,
       MAX(created_at)    AS newest_job_stored
FROM job_postings
WHERE description_status <> 'DESCRIPTION_AVAILABLE'
  AND match_status <> 'REJECTED'
GROUP BY company
ORDER BY jobs_awaiting_description DESC
LIMIT 60;

-- Jobs whose company the email parser could not read can never match a company board
SELECT '5b. Waiting jobs without a usable company name' AS section;

SELECT COUNT(*) AS jobs_without_company
FROM job_postings
WHERE company IN ('Unknown Company', '')
  AND description_status <> 'DESCRIPTION_AVAILABLE';


-- -------------------------------------------------------------------------------------
-- 6. Description sources
--    description_source is MANUAL, GREENHOUSE, LEVER, COMPANY_CAREERS (reserved) or LINKEDIN_PAGE
--    (read by an old version). 'none' means no full description yet.
-- -------------------------------------------------------------------------------------
SELECT '6. Description sources' AS section;

SELECT IFNULL(description_source, 'none') AS description_source,
       source                             AS job_source,
       COUNT(*)                           AS jobs
FROM job_postings
GROUP BY description_source, source
ORDER BY jobs DESC;


-- -------------------------------------------------------------------------------------
-- 7. Rejection reasons
--    The first reason is taken from the stored explanation, in either of its two formats:
--      scored jobs:     "--- MANDATORY GATE FAILURES ---" then a line per reason
--      not scored jobs: "Rejected because:" then "- reason" lines
--    Numbers are replaced with N so similar reasons group together.
-- -------------------------------------------------------------------------------------
SELECT '7a. Rejection reasons, latest scan' AS section;

WITH latest AS (
    SELECT id FROM scan_runs
    WHERE status <> 'IN_PROGRESS' ORDER BY id DESC LIMIT 1
),
reasons AS (
    SELECT CASE
               WHEN LOCATE('MANDATORY GATE FAILURES ---', j.match_explanation) > 0 THEN
                   TRIM(SUBSTRING(SUBSTRING_INDEX(SUBSTRING_INDEX(j.match_explanation, 'MANDATORY GATE FAILURES ---\n', -1), '\n', 1), 3))
               WHEN LOCATE('Rejected because:', j.match_explanation) > 0 THEN
                   TRIM(SUBSTRING(SUBSTRING_INDEX(SUBSTRING_INDEX(j.match_explanation, 'Rejected because:\n', -1), '\n', 1), 3))
               ELSE '(no reason recorded)'
           END AS first_reason
    FROM job_postings j
    JOIN latest l ON j.scan_run_id = l.id
    WHERE j.match_status = 'REJECTED'
)
SELECT LEFT(REGEXP_REPLACE(first_reason, '[0-9]+', 'N'), 200) AS reason_pattern,
       COUNT(*)                                                AS jobs
FROM reasons
GROUP BY reason_pattern
ORDER BY jobs DESC
LIMIT 25;

SELECT '7b. Rejection reasons, all stored jobs' AS section;

WITH reasons AS (
    SELECT CASE
               WHEN LOCATE('MANDATORY GATE FAILURES ---', match_explanation) > 0 THEN
                   TRIM(SUBSTRING(SUBSTRING_INDEX(SUBSTRING_INDEX(match_explanation, 'MANDATORY GATE FAILURES ---\n', -1), '\n', 1), 3))
               WHEN LOCATE('Rejected because:', match_explanation) > 0 THEN
                   TRIM(SUBSTRING(SUBSTRING_INDEX(SUBSTRING_INDEX(match_explanation, 'Rejected because:\n', -1), '\n', 1), 3))
               ELSE '(no reason recorded)'
           END AS first_reason
    FROM job_postings
    WHERE match_status = 'REJECTED'
)
SELECT LEFT(REGEXP_REPLACE(first_reason, '[0-9]+', 'N'), 200) AS reason_pattern,
       COUNT(*)                                                AS jobs
FROM reasons
GROUP BY reason_pattern
ORDER BY jobs DESC
LIMIT 25;


-- -------------------------------------------------------------------------------------
-- 8. Last 10 scans
--    error_message holds the scan's problems and notes; line breaks are shown as ' | '.
-- -------------------------------------------------------------------------------------
SELECT '8. Last 10 scans' AS section;

SELECT id, trigger_type, status, started_at, completed_at,
       gmail_ids_discovered, gmail_messages_skipped, gmail_messages_fetched, gmail_messages_processed, gmail_messages_pending,
       gmail_full_requests, gmail_quota_units, gmail_rate_limit_errors,
       jobs_discovered, jobs_qualified, jobs_near_miss, jobs_manual_review, jobs_rejected, duplicates_skipped,
       failed_job_saves, jobs_enriched_greenhouse, jobs_enriched_lever, jobs_recovered,
       total_jobs_stored, total_jobs_awaiting_description,
       LEFT(REPLACE(REPLACE(IFNULL(error_message, ''), '\r', ''), '\n', ' | '), 400) AS problems
FROM scan_runs
ORDER BY id DESC
LIMIT 10;


-- -------------------------------------------------------------------------------------
-- 9. Gmail email processing statuses
--    DISCOVERED = listed, not opened yet; FETCHED = read, jobs not saved yet;
--    PROCESSED = done; FAILED_RETRYABLE = read again next scan; FAILED_PERMANENT = given up.
-- -------------------------------------------------------------------------------------
SELECT '9. Gmail email processing statuses' AS section;

SELECT status,
       COUNT(*)                    AS emails,
       SUM(attempt_count)          AS total_attempts,
       SUM(jobs_extracted_count)   AS jobs_listed,
       MIN(received_at)            AS oldest_email,
       MAX(received_at)            AS newest_email
FROM processed_emails
GROUP BY status
ORDER BY emails DESC;
