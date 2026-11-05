# Gmail Quota Fix Report

Date: 2 November 2026. Built and tested on the development PC with mock Gmail data. Not yet run against your real Gmail.

## The cause

The last scan read 102 full emails, about as fast as Gmail would answer them. At roughly 60 quota units per full read, 102 reads cost about 6,120 units in under a minute, just over the `totalQueryCostPerMinutePerUser` limit of 6,000. Gmail then answered **HTTP 403 `RATE_LIMIT_EXCEEDED`**.

The old code treated that 403 like a sign-in failure. It discarded the Gmail client and printed "If the token expired or was revoked: call /api/gmail/authorize". Your sign-in was never the problem.

**What the old code already did right:** emails were marked done only after their jobs were saved. So the 102 emails read before the error, and their 575 jobs, are safe, and the remaining emails were left unread for the next scan.

**About the 570 jobs in manual review:** this is expected. LinkedIn alert emails give only a preview, and no Greenhouse or Lever boards are listed in `.env`. Those jobs wait for a description you paste, or for their companies' boards to be added.

## What changed

### 1. Gmail rate limiting
- **One shared limiter:** `GmailRateLimiter` paces every full message read (`messages.get`, format `full`), whichever thread asks.
- **One at a time:** reads are also behind a lock, so two never run together.
- **Pace:** reads are spaced by the stricter of `minimum-interval-ms` (1200) and `60000 / max-messages-per-minute` (50 a minute), so one every 1.2 seconds. That costs about 3,000 units a minute, half of Gmail's limit.
- **Listing:** listing message IDs (`messages.list`, about 5 units a page) is not paced, but it is blocked during a quota cooldown.
- **Settings:** in `application.yml` under `jobfinder.gmail.rate-limit`, and in `.env` as `GMAIL_MIN_INTERVAL_MS`, `GMAIL_MAX_MESSAGES_PER_MINUTE` and `GMAIL_QUOTA_COOLDOWN_SECONDS`.
- **Time:** a scan of the maximum 300 new emails now takes about 6 minutes. `run-scan.bat` waits up to 15 minutes.

### 2. Gmail quota errors
**A quota error is:**
- HTTP 429, or
- HTTP 403 whose error reasons, nested details or raw response contain `rateLimitExceeded`, `userRateLimitExceeded`, `RATE_LIMIT_EXCEEDED`, `quotaExceeded`, `dailyLimitExceeded` or `totalQueryCostPerMinutePerUser`.

**When one happens, the app:**
- Throws `GmailQuotaException`. It doesn't ask you to sign in again, and it keeps the Gmail client and token.
- Stops reading more emails in this scan, and doesn't retry in a loop.
- Keeps everything read so far. The scan still saves those jobs and marks their emails done.
- Starts a cooldown of at least 60 seconds, or the `Retry-After` time if longer. The cooldown doubles for each quota error in a row, up to 15 minutes, plus up to 20% random jitter. During it, no Gmail request is made, and a successful read resets the growth.
- Shows the reason in the scan's problems, for example: "Gmail quota reached, so reading emails paused until 2 Nov 5:42 PM. 102 emails were read and are kept; about 180 are left for the next scan."

**Other errors are handled as before:**
- **Sign-in problems:** an expired token (401) or missing permission (403 `insufficientPermissions`) is still reported as a sign-in problem, with the sign-in hint.
- **Deleted emails:** an email that no longer exists (404) is marked `FAILED_PERMANENT`.
- **Network and server errors:** these still use the bounded retry policy from the last audit.

### 3. Saved progress for each Gmail email
The existing `processed_emails` table now holds a status for every alert email, so its history is kept. Migration V6 marks all existing rows `PROCESSED`, because each was written only after its jobs were saved.

| Status | Meaning | Read again? |
|---|---|---|
| `DISCOVERED` | Listed by Gmail and saved, not opened yet | Yes |
| `FETCHED` | Opened, but its jobs are not saved yet | Yes, for example after a crash |
| `PROCESSED` | Its jobs are saved | Never |
| `FAILED_RETRYABLE` | A job could not be saved, Gmail failed, or no jobs were found | Yes |
| `FAILED_PERMANENT` | Deleted from Gmail, or no jobs after 3 reads | Never |

- **Saved promptly:** new IDs are saved as `DISCOVERED` straight after listing. Each email becomes `FETCHED` as soon as it is read, and `PROCESSED` only after the scan has saved its jobs.
- **Nothing lost:** a scan stopped by a quota, an error or a restart resumes with the emails still waiting.
- **No duplicates:** jobs from an email read again are matched to the existing records.
- **Same email history:** the Gmail message ID and an attempt count are kept per email.

### 4. Overlapping scans
- **Scan lock:** manual scans, scheduled scans, the catch-up scan and the retry button all use the existing single scan lock. A second one is refused.
- **No bypass:** no background thread reads Gmail outside a scan, and every full read goes through the one limiter and lock.

### 5. Gmail processing
- **Listing:** Gmail's page tokens are followed, up to 5,000 IDs. Emails already `PROCESSED` or `FAILED_PERMANENT` are skipped without opening them.
- **Once per scan:** each email is read at most once per scan. Duplicate IDs in a listing are removed, and the stored state is looked up in batches of 500.
- **Limit kept:** at most 300 new emails are read per scan, at the safe pace. The rest stay waiting.
- **Job data:** job links, descriptions and existing records are not changed by this fix.

### 6. Scan report
`run-scan.bat`, `POST /api/scan/run` and `output\scan_summary.txt` now show:
- Gmail IDs listed
- Emails skipped, because they were already done
- Emails fetched and emails processed
- Emails still waiting
- Full-message requests made
- Estimated quota units used
- Rate-limit errors
- The pause reason, when a quota stopped the scan

The quota estimate uses 60 units per full read and 5 per listing page, set in `application.yml`. It's an estimate, not Google's own count.

### 7. Existing job records
- **No changes to job records:** this fix changes no stored job, description or score, and migration V6 only adds columns.
- **Pasted descriptions:** reading an email again never replaces a pasted description or its score. A test reads an email again after a description was pasted and confirms the description, score and status are unchanged, with no new job created.
- **Your 102 read emails:** they become `PROCESSED`, so the next scan skips them and reads only the remaining emails.

## Classes and files changed

| File | Change |
|---|---|
| `integration/gmail/GmailRateLimiter.java` | **New.** Shared pace and quota cooldown |
| `integration/gmail/GmailQuotaException.java` | **New.** Quota error, with the time to resume |
| `integration/gmail/GmailMessageGoneException.java` | **New.** An email no longer exists in Gmail |
| `enums/GmailMessageStatus.java` | **New.** The five email states |
| `db/migration/V6__gmail_message_checkpoints.sql` | **New.** Email status columns and scan report columns |
| `integration/gmail/GmailClientService.java` | Limiter and lock, quota detection, request counts, 404 handling |
| `integration/gmail/LinkedInEmailJobSource.java` | Rewritten around the email states; pauses on quota errors |
| `entity/ProcessedEmail.java` | Status, attempt count, last error, time of last change |
| `repository/ProcessedEmailRepository.java` | Look-up by a list of IDs; count by status |
| `entity/ScanRun.java` | Eight Gmail report fields |
| `integration/JobSourceProvider.java` | `contributeTo(ScanRun)` for a source's own report figures |
| `service/job/ScanExecutionService.java` | Calls `contributeTo` |
| `integration/http/RetryPolicy.java` | Public `parseRetryAfterMillis` |
| `config/JobFinderProperties.java` | `gmail.rate-limit` settings |
| `controller/ApiController.java` | Gmail figures in the scan response |
| `service/storage/OutputFileService.java` | Gmail figures in `scan_summary.txt` |
| `application.yml`, `.env.example`, `run-scan.bat` | Settings and report lines |
| `test-migration.ps1` | Now expects V6, and checks that existing email records become `PROCESSED` |
| `docs/ARCHITECTURE.md`, `SETUP_GUIDE.md` | Rate limit, email states and a troubleshooting row |

**Tests:**
- **New:** `GmailRateLimiterTest` (5 tests) and `GmailCheckpointIntegrationTest` (3 tests).
- **Rewritten:** `LinkedInEmailJobSourceTest`, now 10 tests.
- **Extended:** `GmailClientServiceTest`, `ScanExecutionServiceTest` and `FlywayMigrationTest`.

## Test results
`mvn clean verify`: **170 tests, 0 failures, 0 errors, 0 skipped. BUILD SUCCESS** in 1 min 38 s.

| Required test | Where | Result |
|---|---|---|
| 1. 1200 ms rate limit | `GmailRateLimiterTest.testDefaultInterval`, `testStricterSettingWins` | Passed |
| 2. Sequential fetching | `LinkedInEmailJobSourceTest.testSequentialFetching`, `GmailRateLimiterTest.testSharedAcrossThreads` | Passed |
| 3. Rate-limit HTTP 403 | `GmailClientServiceTest.testQuotaErrorsRecognised`, `testQuotaErrorPausesGmail` | Passed |
| 4. Normal sign-in and permission failures | `GmailClientServiceTest.testAuthFailuresUnchanged` | Passed |
| 5. Saved email states | `LinkedInEmailJobSourceTest` (processed only after save, retry, skip, quota, no jobs, deleted) | Passed |
| 6. Recovery after a restart | `GmailCheckpointIntegrationTest.testRecoveryAfterRestart` | Passed |
| 7. Duplicate email prevention | `LinkedInEmailJobSourceTest.testProcessedEmailsAreSkipped` | Passed |
| 8. Several scans without duplicate jobs | `GmailCheckpointIntegrationTest.testResumeAfterQuotaInterruption` (3 scans, 6 jobs) | Passed |
| 9. Concurrent manual and scheduled scans | `ScanExecutionServiceTest.testConcurrentScansAreRefused` | Passed |
| 10. Finishing after a quota interruption | `GmailCheckpointIntegrationTest.testResumeAfterQuotaInterruption` | Passed |
| Existing jobs protected | `GmailCheckpointIntegrationTest.testExistingJobsAreProtected` | Passed |
| Migration keeps old email records | `FlywayMigrationTest` (H2, MySQL mode) | Passed |

All Gmail behaviour above was tested with a **mocked Gmail**. The database tests use H2, not MySQL.

## Remaining limitations
1. **Not run against real Gmail.** The pace and quota handling follow the error you saw, but only a real scan shows whether 50 emails a minute stays under your account's limit. If quota errors continue, raise `GMAIL_MIN_INTERVAL_MS`, for example to 2000.
2. **Quota cost is estimated.** 60 units per full read fits your error: 102 reads hit a 6,000 limit. Google's own figures may differ, so the reported units are an estimate.
3. **The cooldown is kept in memory.** Restarting the app clears it, so the first request after a restart may hit the limit once more. That request is stopped and the cooldown starts again, so nothing is lost.
4. **Migration V6 hasn't run on MySQL here.** Run `test-migration.bat` on the laptop first. It now checks V6 and confirms every existing email record becomes `PROCESSED`.
5. **Scans are longer.** A scan with 300 new emails takes about 6 minutes, and a backlog of more than 300 emails takes more than one scan.
6. **Descriptions are still the main gap.** This fix doesn't change how descriptions are found, so most LinkedIn jobs still need a pasted description or a listed company board.

No LinkedIn page is requested and no access control is bypassed.
