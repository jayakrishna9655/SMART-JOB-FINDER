# Smart Job Finder: Final Deployment Audit

Date: 2 November 2026. Build checked on the development PC; not yet run on the deployment laptop.

## Results at a glance

| Check | Result | What it is based on |
|---|---|---|
| `mvn clean verify` | **Passed: 156 tests, 0 failures, 0 errors, 0 skipped** | Final run after all changes, 1 min 43 s |
| Migration on real MySQL 8 | **Not run** | This PC has no MySQL or Docker, and WSL is not installed. Run `test-migration.bat` on the laptop (see below) |
| Migration on H2 (MySQL mode) | Passed (3 tests) | Not MySQL. Shows the SQL runs in order and keeps old rows |
| Gmail integration | Passed (14 tests), **mocked only** | No real Gmail account was used |
| Greenhouse integration | Passed, **mocked only** | Mock board data; no real board was contacted |
| Lever integration | Passed, **mocked only** | Mock site data; no real site was contacted |
| Scheduler | Passed (5 tests) | Unit tests of the 8 AM / 8 PM schedule and the startup catch-up scan |
| Live end-to-end scan | **Not run** | Needs the laptop's MySQL, Gmail sign-in and alert emails |

No live integration has been tested. Every Gmail, Greenhouse and Lever result above comes from mock data.

---

## 1. Posting date and the age limit

**Problem found:** the previous version rejected a job when its alert email had arrived more than 72 hours ago. An email's arrival time is not the job's posting date.

**Corrected:**
- `emailReceivedAt` is stored on its own and is never used as the posting date or for the age check.
- Each posting date now records where it came from, in the new column `posted_at_source`:

| Value | Meaning |
|---|---|
| `EMAIL_TEXT` | "Posted 3 hours ago" written in the alert email, counted from when that email arrived. The old code counted it from the scan time, which was wrong; this is fixed |
| `GREENHOUSE`, `LEVER` | The date the board states |
| `MANUAL` | Entered by you with a pasted description or a manual job |
| `UNVERIFIED` | A date set by an older version, which could fill in a guess; treated as unknown |

- The age limit only uses a stated date. A job with no date, or an `UNVERIFIED` one, goes to `NEEDS_MANUAL_REVIEW` with the reason, and it is not rejected.
- The dashboard's **Add Description** form and `POST /api/jobs/{id}/description` take the real posting date (`postedAt`), saved as `MANUAL`.
- A stated date is never replaced by an unverified one.

**Decision on the limit itself:** the brief says "24-hour rule", but the limit stays the existing setting `MAX_JOB_AGE_HOURS`. The default is 72, which you chose earlier, and your `.env` sets 72. Set `MAX_JOB_AGE_HOURS=24` to use 24 hours.

Files: `PostedDateSource.java` (new), `JobFreshnessEvaluator`, `MandatoryGatesChecker`, `LinkedInEmailParser`, `GreenhouseJobSource`, `LeverJobSource`, `ManualJobSource`, `JobEnrichmentService`, `DescriptionMatch`, the three description providers, `PendingJobRecoveryService`, `JobStorageService`, `JobPostingMapper`, `JobPosting`, `DiscoveredJobDto`.

## 2. Recovering the 65 waiting jobs

**What was checked:** the waiting jobs are not in the database. They sit in Gmail alert emails that were never marked as processed, because their descriptions could not be fetched. Recovering them means reading those emails again.

**Problem found:** Gmail was asked for only the newest 100 alert emails, as one page. With more than 100 alert emails, older unprocessed ones could be missed.

**Corrected:**
- Gmail listing now follows Gmail's page tokens (500 IDs per page), up to 5,000 alert email IDs. Listing returns IDs only, so it is cheap.
- Already processed emails are skipped using the stored Gmail message IDs (`processed_emails`).
- At most 300 new emails are opened per scan. Any beyond that stay unprocessed, are reported as "N more LinkedIn alert emails will be read on the next scan", and are read then.
- The query no longer has a date limit, so old unprocessed emails are reached.
- Each job keeps its Gmail message ID (`source_email_id`), link, title, company, location, preview and email arrival time.
- Duplicates are prevented by source and job ID, then by link, then by company, title and location. A job seen again is updated in place.
- The Gmail permission is read-only (`gmail.readonly`), so the app cannot delete, label or change your emails.

**Counts reported by each scan** (in `run-scan.bat`, the dashboard and `output\scan_summary.txt`): Gmail emails read, jobs discovered, descriptions found through Greenhouse and Lever, recovered jobs, jobs waiting for a description, qualified, near misses, manual review, rejected, duplicates skipped and source errors.

**What to expect on the laptop:** the first scan stores each job from the unprocessed alert emails. Jobs whose company board you have listed get their full description and a score. The rest wait in manual review. Jobs are no longer rejected for an old email; they are rejected only for a clear reason, such as a front-end title or a stated date older than the limit.

Files: `GmailClientService`, `LinkedInEmailJobSource`.

## 3. Company careers feeds

**Problem found:** the `COMPANY_CAREERS_FEEDS` provider could read any address you configured, with only `robots.txt` as a check. `robots.txt` does not grant permission to reuse a site's content, and the app cannot check each site's terms.

**Corrected:** the provider and its `robots.txt` reader were removed, along with the setting. No arbitrary website is read. The remaining description sources are:
- Greenhouse's public Job Board API and Lever's public Postings API. Both are published for reading job postings. You still need to choose only companies whose boards you are happy to read.
- Descriptions you paste yourself.

`DescriptionSource.COMPANY_CAREERS` stays in the code only as a reserved value, and its counter always shows 0.

Files: `CompanyCareersJobDescriptionProvider.java` and `RobotsRules.java` (deleted), `DescriptionSource`, `application.yml`, `application-test.yml`, `.env.example`, `run-scan.bat`, `OutputFileService`, documents.

## 4. Retry behaviour

**Problems found:** retries waited 1 s, then 2 s, and ignored `Retry-After`. A Greenhouse board or Lever site that failed was asked again for every job in the same scan.

**Corrected:** a shared `RetryPolicy` is now used by the job board client and by Gmail:

| Situation | Behaviour |
|---|---|
| Network failure or HTTP 5xx | Up to 3 attempts. The waits are 1 s, then 2 s, at most 8 s, or the `Retry-After` time when it is 30 s or less |
| HTTP 429 with `Retry-After` of 30 s or less | Waits that long, then tries again, within the 3 attempts |
| HTTP 429 without `Retry-After`, or asking for longer | Not asked again in this scan |
| Other 4xx, such as an expired Gmail sign-in | Not retried |
| A board or site that failed | Not asked again in the same scan, and the failure is reported once |

- Every failed request is logged with the host, status, attempt and decision. Source failures appear in the scan's problems list.
- Each source is isolated: a failed Greenhouse board does not stop Lever or the other boards.
- LinkedIn is never requested, so it is never retried. The client refuses LinkedIn addresses and redirects to them.

Files: `RetryPolicy.java` (new), `GuardedJobBoardHttpClient`, `GmailClientService`, `GreenhouseJobDescriptionProvider`, `LeverJobDescriptionProvider`.

## 5. Database migration

**Review of V4** (`V4__description_enrichment.sql`):
- **Compatible with V1 to V3:** it adds columns and renames status values, and it does not drop or recreate anything. `processed_emails` is not touched, so waiting emails stay unprocessed and recoverable.
- **Old records kept:** no `DELETE` statements. `COMPLETE` becomes `DESCRIPTION_AVAILABLE`, `PARTIAL` becomes `PARTIAL_DESCRIPTION`, and `UNAVAILABLE` becomes `SOURCE_UNAVAILABLE`.
- **Pasted descriptions:** none existed before V4, so none can be overwritten.
- **Not edited in this review:** it may already have run on the laptop, and Flyway would refuse to start if its checksum changed. Its first comment still mentions company feeds.

**New migration V5** (`V5__posted_date_source.sql`):
- Adds `posted_at_source`.
- Marks Greenhouse and Lever dates with their source, and older email and manual dates as `UNVERIFIED`.
- Returns jobs that V4 rejected only for an old alert email to `NEEDS_MANUAL_REVIEW` and `PENDING_ENRICHMENT`, so they are checked again. Jobs with a full description, including pasted ones, are excluded.
- No rows are deleted.

**Tested (H2 in MySQL mode only):**
- All 5 migrations run in order on an empty database.
- **Upgrade from V3:** old jobs and processed emails are all kept. Statuses are renamed correctly, and the LinkedIn-page description is kept as `LINKEDIN_PAGE`.
- **Upgrade from V4:** an email-age rejection is reset, and a pasted description with `QUALIFIED` status is left unchanged.

**Not tested on MySQL 8.** Run this on the laptop before deploying:
```bat
stop.bat
test-migration.bat
```
1. Your MySQL password is read from `.env` and placed in a temporary file that is deleted at the end.
2. Your database is copied with `mysqldump` into a throwaway database called `smart_job_finder_migration_test`.
3. The new jar starts against the copy on port 18080, with scheduled and catch-up scans switched off, so it contacts no outside service.
4. The migration history and the job and email counts before and after are shown.
5. The result is `[PASS]` or `[FAIL]`, and the throwaway database is deleted.

Your real database is not changed by this test. The script's syntax was checked, but it has not been run, because no MySQL is available here.

## 6. Remaining manual setup

1. **Copy files to the laptop:** `target\smart-job-finder-1.0.0.jar`, `run-scan.bat`, `test-migration.bat` and `test-migration.ps1`. Do not copy `.env` or `credentials`.
2. **Test the migration:** run `stop.bat`, then `test-migration.bat`. Continue only on `[PASS]`.
3. **Remove old settings (optional):** delete the unused `LINKEDIN_FETCH_DETAILS`, `LINKEDIN_REQUEST_DELAY_MS` and `LINKEDIN_MAX_FETCHES_PER_SCAN` lines from `.env`. Delete `COMPANY_CAREERS_FEEDS` if you added it.
4. **Choose the age limit:** set `MAX_JOB_AGE_HOURS=24` if you want 24 hours instead of 72.
5. **Add company boards (optional):** list companies' boards in `GREENHOUSE_BOARDS` and `LEVER_SITES`. For Lever, add `=Company Name` as LinkedIn writes it. Without boards, every LinkedIn job needs a pasted description.
6. **First live run:** run `start.bat`, then `run-scan.bat`, and keep the output. This is the first live test of Gmail paging, recovery of the waiting emails, and the new counts.
7. **Score waiting jobs:** on the dashboard, use **Add Description** on the jobs you want scored, and enter the posting date shown on the job page.
8. **Gmail sign-in:** while the Google app is in Testing mode, the sign-in expires after 7 days (SETUP_GUIDE Part 7, Step 7).

## Files changed in this review

- **New:**
  - `PostedDateSource.java`
  - `RetryPolicy.java`
  - `V5__posted_date_source.sql`
  - `GuardedJobBoardHttpClientTest.java`
  - `test-migration.bat` and `test-migration.ps1`
  - this file
- **Deleted:** `CompanyCareersJobDescriptionProvider.java`, `RobotsRules.java`.
- **Changed, main code:**
  - Model: `DiscoveredJobDto`, `JobPosting`, `DescriptionSource`
  - Description lookup: `DescriptionMatch`, the Greenhouse, Lever and manual description providers, `JobEnrichmentService`
  - Gmail and job boards: `GmailClientService`, `LinkedInEmailJobSource`, `LinkedInEmailParser`, `GreenhouseJobSource`, `GuardedJobBoardHttpClient`, `LeverJobSource`, `ManualJobSource`
  - Jobs and storage: `JobPostingMapper`, `PendingJobRecoveryService`, `JobStorageService`, `OutputFileService`
  - Matching: `JobFreshnessEvaluator`, `MandatoryGatesChecker`
  - Settings: `application.yml`
- **Changed, tests:** `DescriptionProvidersTest`, `GmailClientServiceTest`, `LinkedInEmailJobSourceTest`, `LinkedInEmailParserTest`, `FlywayMigrationTest`, `ResumeMatchingServiceTest`, `application-test.yml`.
- **Changed, documents and scripts:** `ARCHITECTURE.md`, `USER_GUIDE.md`, `README.md`, `SETUP_GUIDE.md`, `.env.example`, `run-scan.bat`.
- **Unrelated files:** none.
