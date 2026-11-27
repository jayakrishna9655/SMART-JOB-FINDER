# Smart Job Finder — Project Audit and Finish-Today Plan

**Audit Date:** November 26, 2026 (IST)  
**Workspace:** `C:\Credo System\AIautoJobFinder`  
**Environment:** Windows 11 HOME laptop (local execution, no remote office laptop handoff)  
**Coding Agent:** Antigravity (sole owner of audit, implementation, testing, deployment, and verification)  
**Audit Mode:** Strictly read-only inspection (no source edits, no DB writes, no app start/stop, no scan/reprocessing triggered, no JAR replaced, no secrets printed)

---

## Executive Summary & Critical Finding

Before modifying a single line of code, this audit uncovered a **repository vs. production divergence** that would break the live MySQL database and silently erase working features if an unverified build were deployed:

1. **Workspace `src/` is stuck at Flyway `V6` (`170` tests)**, committed in Git (`8557f7b` on Nov 5, 2026), while **`target/smart-job-finder-1.0.0.jar` (`92,525,273` bytes, built Nov 2, 2026 21:07) is at `V9`**, and **production MySQL 8 is also at `V9`** (`5,979` jobs, `2,142` emails, `89` `SMARTRECRUITERS` jobs).
2. **`README.md` (committed Nov 5, 2026) documents a `V10` release (`243` tests in `36` classes, `last_heartbeat_at` scan recovery, `.github/workflows/build.yml`, and 5 additional report `.md` files) that does NOT exist** in either `src/` or `target/smart-job-finder-1.0.0.jar` or production MySQL.
3. **Production app is currently stopped**, **Scan #16 (`2026-11-02 21:12:00`) is still stuck as `IN_PROGRESS`**, **`833` Gmail alert emails remain unread (`DISCOVERED`)**, the Nov 3 OAuth `StoredCredential` is 23 days old (likely expired under Google's 7-day Testing policy), and **`5,083` (`85.0%`) stored jobs wait in `NEEDS_MANUAL_REVIEW` with `0` qualified jobs** — primarily because LinkedIn pages are compliantly never fetched and no ATS boards matching the user's top Java employers are configured in `.env`.

> **WARNING:** Never run `mvn clean` or `mvn package` before recovering/restoring V7–V9 source parity from `target/smart-job-finder-1.0.0.jar` and backing up that JAR. Overwriting the JAR with current `src/` would destroy V7–V9 (`AdminController`, `EmailReprocessingService`, `SmartRecruitersJobDescriptionProvider`, `JobCardLines`, `GmailMessageBodies`, `V7_1`, `V7–V9` SQL) and fail at runtime on existing `SMARTRECRUITERS` enum rows and `TEXT` URLs.

---

## 1. Current Verified Project Status

### 1.1 Environment, Build Tools, and Git State
| Check | Observed Value | Evidence |
|---|---|---|
| Operating System | Windows 11 (`amd64`) | `mvn -version` output |
| Java Runtime / JDK | `17.0.16` (`C:\Program Files\Java\jdk-17`) | `mvn -version` |
| Apache Maven | `3.9.11` | `mvn -version` |
| Spring Boot | `3.5.16` | `pom.xml` line 10 |
| Git Branch & Head | `main` up to date with `origin/main`, commit `8557f7b` (`"full code"`, Nov 5, 2026 23:53:09) | `git branch -a`, `git log` |
| Previous Commit | `5dcb823` (`"first commit"`, Nov 5, 2026 23:48:16, initial `README.md`) | `git show --stat 5dcb823` |
| Working Tree | Clean prior to creating this report (`nothing to commit`) | `git status -uall` |
| Java Source Counts (`src/`) | **86** main `.java` files, **28** test `.java` files | Directory count on `src/main/java`, `src/test/java` |
| Migrations in `src/` | `V1`–`V6` SQL only (`V1` through `V6`) | `src/main/resources/db/migration/` |
| Automated Tests (`mvn test`) | **Tests run: 170, Failures: 0, Errors: 0, Skipped: 0** (`20.79 s`, H2 in-memory + mocks) | Direct execution on Nov 26, 2026 (`BypassSandbox` needed on Windows because sandboxed loopback socket blocks `java.net.http.HttpClient` selector pipe in `ApiControllerTest`) |
| Workspace Clutter (Untracked / Git-ignored) | `oldbackup.env.zip` (163.8 MB, Oct 31), `sodaAij.rar` (165.4 MB, Nov 2), 4 `.sql` DB backups (~32 MB total), `bin/` (stale Oct 31 Eclipse build) | Root listing; note `make-clean-zip.bat` excludes `*.zip` and `.env`, **not** `*.rar` or `*backup*.sql` |

### 1.2 Production JAR vs. Source Code (`src/`) Verification
| Artifact | Observed Details |
|---|---|
| Production JAR Path | `C:\Credo System\AIautoJobFinder\target\smart-job-finder-1.0.0.jar` |
| File Size & Timestamp | `92,525,273` bytes (`88.24 MB`), last modified `2026-11-02 21:07:15 IST` |
| JAR SHA-256 | `603887873743C85A423D3941FC6D4F6307084BC402B41DB8312387196132C880` |
| JAR Flyway Schema Version | **V1–V9** (`V7__long_url_storage.sql`, `db/migration/V7_1__Backfill_normalized_url_hash.class`, `V8__job_correction_audit.sql`, `V9__description_provenance.sql`) |
| `src/` Flyway Schema Version | **V1–V6** only (`V7`, `V7_1`, `V8`, `V9`, `V10` all missing) |
| Exact Compiled Entries in V9 JAR Missing from `src/` | `AdminController.class`, `JobCorrectionAudit.class`, `JobCorrectionAuditRepository.class`, `EmailReprocessingService.class` (+ `$FieldChange`, `$ReprocessReport`), `SmartRecruitersJobDescriptionProvider.class` (+ `$Posting`, `$Sleeper`), `JobCardLines.class` (+ `$1`), `GmailMessageBodies.class`, `LinkedInEmailParser$CardFields.class`, `PendingJobRecoveryService$StoredJobCounts.class`, `DescriptionSource.SMARTRECRUITERS`, `GmailMessageStatus.IGNORED_NON_JOB_ALERT`, plus V7–V9 SQL/JDBC migrations |
| Updated Classes in V9 JAR Differing from `src/` | `JobPosting`, `ScanRun`, `JobPostingRepository`, `JobDeduplicationService`, `ScanExecutionService`, `PendingJobRecoveryService`, `LinkedInEmailJobSource`, `LinkedInEmailParser`, `ApiController`, `OutputFileService`, `DescriptionSource`, `GmailMessageStatus`, `application.yml` (`jobfinder.smartrecruiters.companies`) |
| Missing `V10` / `README.md` Claims | `last_heartbeat_at`, `INTERRUPTED` status in `ScanStatus`, `StaleScanRecovery`, `243` tests across `36` classes, `.github/workflows/build.yml`, and 5 report `.md` files (`URL_STORAGE_FIX_REPORT.md`, `PARSER_ROOT_CAUSE_REPORT.md`, `LIVE_SCAN_INVESTIGATION.md`, `SMARTRECRUITERS_FINAL_REVIEW.md`, `SCAN_RECOVERY_FIX_REPORT.md`, plus `docs/ATS_PROVIDER_FEASIBILITY.md`, `docs/ATS_REMAINING_COMPANIES.md`) do **not** exist in either `src/` or the JAR |

---

## 2. Production Application & Database Status (Read-Only Inspection)

### 2.1 Application Runtime & Configuration State
- **Process / Health Status:** No `java.exe` running; `http://127.0.0.1:8080/api/health` unreachable (stopped). Last runtime activity in `logs/job-scan.log` and `output/scan_summary.txt` was Scan #18 on **Nov 3, 2026 at 23:06:37 IST**.
- **MySQL Server:** `mysqld.exe` running (`PID 5372`, `PID 7628`) on `localhost:3306`, schema `smart_job_finder`.
- **Non-Secret `.env` Settings Observed:**
  - `PORT=8080`, `SERVER_ADDRESS=127.0.0.1`
  - `SCHEDULE_ENABLED=true`, `SCHEDULE_CRON=0 0 8,20 * * *`, `SCHEDULE_TIMEZONE=Asia/Kolkata`, `SCHEDULE_CATCH_UP_HOURS=12`
  - `MINIMUM_MATCH_SCORE=90`, `NEAR_MISS_SCORE=75`, `MAX_JOB_AGE_HOURS=72`
  - `GREENHOUSE_BOARDS=` (empty), `LEVER_SITES=` (empty), `SMARTRECRUITERS_COMPANIES=Freshworks`
  - `TELEGRAM_BOT_TOKEN=` (empty), `TELEGRAM_CHAT_ID=` (empty)
  - Obsolete unused properties still present in `.env`: `LINKEDIN_FETCH_DETAILS`, `LINKEDIN_MAX_FETCHES_PER_SCAN`, `LINKEDIN_REQUEST_DELAY_MS`
- **Credentials & Resume Files on Disk:**
  - `./credentials/credentials.json` (`410` bytes, Nov 1, 2026) and `./credentials/tokens/StoredCredential` (`1,162` bytes, Nov 3, 2026 22:42:50 IST — 23 days old).
  - Active resume files in `./data/resume/` (`Jayakrishna_T_Resume_v.pdf`, uploaded Nov 1, 2026).

### 2.2 Production Database Status (MySQL `smart_job_finder`)

#### Flyway Migration History (`flyway_schema_history`)
All 10 executed migrations (`V1` through `V9`, including `7.1`) succeeded (`success = 1`). **`V10` is NOT present.**
- `1` (`init schema`, `V1__init_schema.sql`, checksum `1625093197`, Oct 31)
- `2` (`add near miss count`, `V2__add_near_miss_count.sql`, checksum `737832723`, Oct 31)
- `3` (`retry emails without jobs`, `V3__retry_emails_without_jobs.sql`, checksum `-1040942078`, Nov 2)
- `4` (`description enrichment`, `V4__description_enrichment.sql`, checksum `-1304081835`, Nov 2)
- `5` (`posted date source`, `V5__posted_date_source.sql`, checksum `-213583716`, Nov 2)
- `6` (`gmail message checkpoints`, `V6__gmail_message_checkpoints.sql`, checksum `-1862190241`, Nov 2)
- `7` (`long url storage`, `V7__long_url_storage.sql`, checksum `-1997864402`, Nov 2)
- `7.1` (`Backfill normalized url hash`, `db.migration.V7_1__Backfill_normalized_url_hash`, JDBC, Nov 2)
- `8` (`job correction audit`, `V8__job_correction_audit.sql`, checksum `-32309182`, Nov 2)
- `9` (`description provenance`, `V9__description_provenance.sql`, checksum `1303575215`, Nov 2)

#### Schema & Table Counts
| Table | Present | Key Facts |
|---|---|---|
| `job_postings` | Yes | **5,979 rows**; `original_url`/`normalized_url`/`description_source_url` are `TEXT`; `normalized_url_hash CHAR(64)` populated on all rows (`0` missing); `max_orig_len = 1101`, `16` URLs > 1000 chars |
| `scan_runs` | Yes | **18 runs** (`id` 1–18); ends at `jobs_enriched_smartrecruiters` (`V9`); **`last_heartbeat_at` column does NOT exist** |
| `processed_emails` | Yes | **2,142 rows**: `1,300 PROCESSED`, `833 DISCOVERED` (pending), `9 IGNORED_NON_JOB_ALERT`; email received dates span `2025-06-05` to `2026-11-03` |
| `job_correction_audit` | Yes | **9,147 rows** across **3,837 jobs** in 7 reprocessing runs (Nov 2, 2026) |
| `resume_profiles` | Yes | 2 versions (`v1` inactive, `v2` active: `Jayakrishna_T_Resume_v.pdf`, `1.50` yrs, Nov 1, 2026) |
| `resume_skills` | Yes | **23 skills** confirmed on active profile `v2` (`Java`, `Spring Boot`, `Spring Framework`, `Spring MVC`, `Spring Data JPA`, `Spring Security`, `Spring Cloud`, `Hibernate`, `REST APIs`, `Microservices`, `OpenFeign`, `MySQL`, `PostgreSQL`, `SQL`, `OOP`, `JWT`, `JUnit`, `Mockito`, `Git`, `Maven`, `Angular`, `JavaScript`, `TypeScript`) |
| `job_skill_matches` | Yes | **182 rows** |
| `job_sources` | Yes | `0 rows` |

#### Job Distribution & Recent Scan Runs
- **Match Status (`5,979` total, all `source = 'LINKEDIN_EMAIL'`):**
  - `NEEDS_MANUAL_REVIEW`: **5,083** (`85.0%`)
  - `REJECTED`: **896** (`15.0%`)
  - `QUALIFIED`: **0**
  - `NEAR_MISS`: **0**
  - `NOT_QUALIFIED`: **0**
- **Description Status & Source:**
  - `NEEDS_MANUAL_REVIEW` (`description_source = NULL`): **5,889** (5,083 pending + 806 title/frontend rejected)
  - `DESCRIPTION_AVAILABLE` (`SMARTRECRUITERS`): **89** (score min `26.00`, max `83.00`, avg `51.88` — all 89 `REJECTED`)
  - `DESCRIPTION_AVAILABLE` (`LINKEDIN_PAGE` legacy Nov 1): **1** (`id=1`, score `58.50`, `REJECTED` due to `UNVERIFIED` date & gates)
- **Scan Runs & Scan #16 Status:**
  - **Scan #16** (`2026-11-02 21:12:00`, `MANUAL`): **Still `IN_PROGRESS`**, `completed_at = NULL`, `0` counts. Not repaired.
  - **Scan #17** (`2026-11-03 22:42:50`–`22:52:36`, `SCHEDULED` startup catch-up): `COMPLETED` — listed `2,142` emails, skipped `709`, fetched/processed `300`, `1,133` pending; discovered `1,164` jobs (`0 Unknown Company`), recovered `87` (`jobs_enriched_smartrecruiters = 89`), `0` qualified/near miss, `904` manual review, `260` rejected.
  - **Scan #18** (`2026-11-03 22:57:44`–`23:06:37`, `MANUAL`): `COMPLETED` — listed `2,142`, skipped `1,009`, fetched/processed `300`, `833` pending (`DISCOVERED`); discovered `1,121` jobs (`0 Unknown Company`), recovered `0`, SmartRecruiters listed `123` Freshworks postings but matched `0`, `754` manual review, `367` rejected.

---

## 3. Feature-by-Feature Technical Audit

Classification key:
1. **Implemented and verified** | 2. **Implemented but not verified** | 3. **Partially implemented** | 4. **Not implemented** | 5. **Blocked by external API/access limitations**

| # | Feature | Classification | Evidence (Source / Tests / DB / Runtime) | Gaps, Weaknesses & Risks |
|---|---|---|---|---|
| 1 | Gmail job-alert ingestion | **Implemented and verified** *(with `src/` parity & token caveats)* | `GmailClientService.java` (1–372), `GmailRateLimiter.java` (1–96), `LinkedInEmailJobSource.java` (1–335). Live Scans 14–18 ingested `1,300` emails (`0` quota errors). 27 mock/H2 tests pass (`GmailClientServiceTest`, `GmailRateLimiterTest`, `LinkedInEmailJobSourceTest`, `GmailCheckpointIntegrationTest`). | `V8`'s `IGNORED_NON_JOB_ALERT` status & `GmailMessageBodies` missing from `src/`. `833` emails still waiting in `DISCOVERED`. Saved Nov 3 OAuth token likely expired (>7 days in Testing mode). |
| 2 | LinkedIn email extraction | **Partially implemented** | Production V9 JAR contains `JobCardLines`, `GmailMessageBodies`, and rewritten `LinkedInEmailParser`; Scans 17–18 extracted `1,121/1,121` cards cleanly (`logs/job-scan.log`). | **`src/` (`LinkedInEmailParser.java`) contains the pre-V8 broken parser** (causes `Unknown Company` & merged card titles). `LinkedInEmailParserTest` (5 tests) passes only on synthetic HTML, not real digest fixtures. `0/5,979` DB rows got a `EMAIL_TEXT` relative date. |
| 3 | Company, title & location extraction | **Partially implemented** | Production MySQL proves `0` `unknown_company`, `0` `unknown_location`, `9,147` audit fixes via `V8` `EmailReprocessingService`. | Fixed parser, `AdminController`, `EmailReprocessingService`, `JobCorrectionAudit` exist **only in Nov 2 JAR**, missing from `src/`. |
| 4 | Duplicate prevention | **Partially implemented** | `JobDeduplicationService.java` (1–76) checks 3 tiers. DB has `0` duplicate `(source, external_job_id)` groups across `5,979` rows; `missing_url_hash = 0`. `JobDeduplicationServiceTest` (5 tests) uses mocked repo; `UrlNormalizationUtilsTest` (7 tests) passes. | `src/` queries `findByNormalizedUrl` on `VARCHAR(500)` entity mapping instead of V9 JAR's `findByNormalizedUrlHash` on `TEXT` + `CHAR(64)` index. Tier 2 & 3 fallback not tested against real MySQL constraints in integration tests. |
| 5 | Resume PDF/DOCX parsing | **Implemented and verified** | `PdfBoxResumeParser.java` (1–54), `PoiDocxResumeParser.java` (1–50), `SkillDictionary.java` (1–88), `SkillExtractionService.java` (1–120), `ResumeProfileServiceImpl.java` (1–175). Live DB holds `profile_id = 2` (`1.50` yrs, `23` accurate skills). `10` tests pass across PDF/DOCX/corrupt/word-boundary cases. | `skills-dictionary.yml` covers 36 skills; `addOrUpdateSkill` / `removeSkill` exist in service layer but have no REST controller or dashboard UI for manual skill correction. |
| 6 | Resume-to-job matching & mandatory gates | **Implemented but not verified** *(never exercised on a qualifying live job)* | `MandatoryGatesChecker.java` (1–100), `JobFreshnessEvaluator.java` (1–69), `MatchScoringEngine.java` (1–303), `MatchExplanationGenerator.java` (1–47), `ResumeMatchingServiceImpl.java` (1–140). `43` unit tests pass (`ResumeMatchingServiceTest` 23, `JobFreshnessEvaluatorTest` 4, `ExperienceRequirementParserTest` 13, `JobDescriptionSectionsTest` 3). Correctly rejected all `90` live `DESCRIPTION_AVAILABLE` rows. | Zero passing jobs tested in production. `evaluateWorkSchedule` gives `0/5` whenever `"5 days"` isn't stated (penalizing ~95% of real JDs). `MandatoryGatesChecker` line 65 rejects `"Java+React"` / `"Java Angular"` titles if literal `"full stack"` is absent. |
| 7 | 90% qualification threshold | **Implemented but not verified** | `ResumeMatchingServiceImpl.java` line 59–76 enforces `>= 90` (`QUALIFIED`) and `75–89` (`NEAR_MISS`), unit-tested (`testThresholdIsEnforced`, `testNearMiss`). | Never triggered on live DB data (`0 QUALIFIED`, `0 NEAR_MISS`). |
| 8 | Full job-description retrieval | **Blocked by external API/access limitations** *(and Partially implemented)* | `GuardedJobBoardHttpClient.java` (1–125), `JobEnrichmentService.java` (1–119). LinkedIn is compliantly never fetched (`TestClientRefusesLinkedIn` passes). | `5,083` of `5,979` (`85.0%`) jobs have no JD. Top inbox employers (Guidehouse `789`, Citi `172`, Accenture `171`, UPS `154`, Virtusa `138`, Hexaware `130`, TCS `100`, BNP Paribas `90`) mostly use Workday/enterprise portals without public unauthenticated APIs, and `GREENHOUSE_BOARDS`/`LEVER_SITES` are empty. |
| 9 | Greenhouse integration | **Implemented but not verified** | `GreenhouseJobSource.java` (1–172), `GreenhouseJobDescriptionProvider.java` (1–120). Passes `FakeJobBoards` / payload tests in `AtsIntegrationTest` & `DescriptionProvidersTest`. | `GREENHOUSE_BOARDS` is empty in `.env`; `0` jobs fetched or enriched in production. Never tested against live `boards-api.greenhouse.io`. |
| 10 | Lever integration | **Implemented but not verified** | `LeverJobSource.java` (1–159), `LeverJobDescriptionProvider.java` (1–110). Passes mocked tests. | `LEVER_SITES` is empty in `.env`; `0` jobs fetched or enriched in production. Never tested against live `api.lever.co`. |
| 11 | SmartRecruiters / Freshworks integration | **Partially implemented** *(missing from `src/`!)* | Live V9 JAR queried `api.smartrecruiters.com` for `Freshworks`, listed `123` postings (`logs/job-scan.log`), enriched `89` jobs in Scan 17 (`87` recovered + `2` new). | **`SmartRecruitersJobDescriptionProvider.java` & `V9` SQL do not exist in `src/`!** Remaining `363` Freshworks pending jobs did not match live postings (older closed roles / title differences). |
| 12 | Manual job description entry | **Implemented but not verified** *(live)* | `ApiController.addJobDescription` (lines 154–182), `PendingJobRecoveryService.applyManualDescription` (lines 168–203), `dashboard.html` modal (lines 460–518). Verified in `PendingJobRecoveryServiceTest` & `ApiControllerTest` (H2). | `0` rows in live DB have `description_source = 'MANUAL'`. Applying a pasted JD does **not** remove/update stale entries in `manual_review_jobs.txt` or `all_scanned_jobs.csv`. |
| 13 | Manual review queue | **Implemented and verified** | `PendingJobRecoveryService.java` (1–204), `ApiController` `/api/jobs/manual-review` & `/awaiting-description`, `dashboard.html` filter. Active in DB (`5,083` rows). | Checked every scan across all `5,083` historical rows; no age/staleness filter prevents endlessly re-checking 2025 postings. |
| 14 | TXT / CSV output | **Partially implemented** | `OutputFileService.java` (1–288); `OutputFileServiceTest` (5 tests) passes. `scan_summary.txt` written atomically (`Nov 3`); `manual_review_jobs.txt` (`5.21 MB`) & `all_scanned_jobs.csv` (`5,514` lines, `4.86 MB`) exist on disk. | **Bugs:** (a) `matched_jobs.txt` & `near_miss_jobs.txt` never generated/verified live; (b) **`3,837` stale `"Unknown Company"` / merged-title entries frozen permanently** in `manual_review_jobs.txt` & `all_scanned_jobs.csv` after reprocessing because files are append-only; (c) re-reads entire `5 MB` file per job (**O(N^2)** I/O); (d) CSV parser splits on `","`, fragile on quoted commas. |
| 15 | MySQL persistence & Flyway migrations | **Partially implemented** | Production MySQL 8 is healthy at **V9** (`9` tables, `0` failed migrations). `FlywayMigrationTest` (3 tests) passes V1–V6 on H2. | **`src/` only has `V1`–`V6` SQL and V6 JPA entities.** `test-migration.bat` only tested V8->V9 (`logs/migration-test-out.log`) on Nov 2, not V10, and hasn't run from `src/`. |
| 16 | API and dashboard | **Partially implemented** | `DashboardController.java` (1–104), `dashboard.html` (1–596), `ApiController.java` (1–321); `15` MockMvc tests pass on H2 (`ApiControllerTest`, `ApiDataSerializationTest`, `DashboardControllerTest`). `AdminController` works in V9 JAR. | `AdminController` + `ApiController` V8/V9 metrics missing from `src/`. **`DashboardController` & `GET /api/jobs` load and render all `5,979+` rows without pagination**, risking browser/heap slowdowns. `postedWithin24h` hardcodes 24h vs `72h` config. `uploadResume` throws unhandled `InvalidFileException` -> HTTP 500 instead of 400. |
| 17 | 8 AM / 8 PM scheduling (`Asia/Kolkata`) | **Implemented and verified** *(catch-up live; cron unit-tested)* | `SchedulerConfig.java`, `JobScanScheduler.java` (`0 0 8,20 * * *`, `Asia/Kolkata`), `JobScanSchedulerTest` (5 tests). Catch-up ran Scan 17 (`22:42:50 IST`). | Long-running unattended `08:00` / `20:00` cron firing not verified live on Windows; Windows Task Scheduler job is **not registered** (`schtasks` returned none). |
| 18 | Scan recovery & heartbeat (`V10`) | **Not implemented** | `ScanExecutionService.java` only has in-memory `AtomicBoolean isScanning` lock; `ScanStatus` has only `IN_PROGRESS, COMPLETED, FAILED`. | No `last_heartbeat_at` column, no `INTERRUPTED` enum, no `V10` migration, no startup stale-scan repair in either `src/` or V9 JAR. **Scan #16 remains permanently stuck as `IN_PROGRESS`**. |
| 19 | Windows `start`/`stop`/`run-scan` scripts | **Implemented and verified** *(broken if built from `src/`)* | `start.bat`, `stop.bat`, `run-scan.bat` executed successfully with Nov 2 JAR (`logs/startup.log`, Scans 17–18). | `run-scan.bat` & `reprocess-emails.ps1` depend on V8/V9 fields & `/api/admin/*` missing from `src/`. |
| 20 | Backup and recovery procedures | **Partially implemented** | 4 MySQL dump files on disk + `test-migration.bat`/`.ps1` throwaway DB migration harness (`logs/migration-test-out.log` PASS on V9). | `test-migration.ps1` checks `version = '9'` only (needs update to latest V10). No pre-deploy backup wrapper script; `make-clean-zip.bat` fails to exclude `*.rar` (`sodaAij.rar`) and `*backup*.sql`. |

---

## 4. Deep-Dive Investigation: Biggest Remaining Problems

1. **Why `src/` vs. JAR vs. DB Divergence Is the #1 Risk (`CRITICAL`):**
   Someone merged an older `V6` snapshot of `src/` (`git commit 8557f7b`, Nov 5) together with a `README.md` from a planned `V10` release, leaving the production `V9` source files (`V7`, `V7_1`, `V8`, `V9`, `AdminController`, `SmartRecruitersJobDescriptionProvider`, `EmailReprocessingService`, `JobCardLines`, `GmailMessageBodies`, `JobCorrectionAudit`) compiled **only inside `target/smart-job-finder-1.0.0.jar`**. Without first backing up `target/smart-job-finder-1.0.0.jar` and restoring V7–V9 into `src/` (preserving exact Flyway checksums), any build or deployment from `src/` will fail or corrupt runtime behavior.

2. **Why 5,083 Jobs Are Waiting for Full Descriptions:**
   - **85.0% (`5,083 / 5,979`)** are LinkedIn email cards with title/company/location/snippet only.
   - `GuardedJobBoardHttpClient` strictly enforces compliance by blocking `linkedin.com`, `lnkd.in`, `licdn.com` (and redirects).
   - Meanwhile, `GREENHOUSE_BOARDS` and `LEVER_SITES` in `.env` are empty, and only `Freshworks` is set in `SMARTRECRUITERS_COMPANIES`. Most top Java employers in the inbox (Guidehouse `789`, Citi `172`, Accenture `171`, UPS `154`, Virtusa `138`, Hexaware `130`, TCS `100`, BNP Paribas `90`) use enterprise ATS portals without public APIs, OR simply haven't been checked/configured for Greenhouse/Lever/SmartRecruiters.
   - Compounding this, the inbox contained **2,142 alert emails dating back to June 2025**, so Scans 12–18 accumulated thousands of 2025/early-2026 expired LinkedIn postings (`5,894` of `5,979` jobs arrived before Nov 2026!) into `NEEDS_MANUAL_REVIEW`. Even if `PendingJobRecoveryService` checks Freshworks' 123 live postings, historical 2025 Freshworks postings are closed and will never match again.

3. **Why Recent Scans Produced `0` Qualified Jobs (`QUALIFIED = 0`, `NEAR_MISS = 0`):**
   - **Primary cause (85% of jobs):** Missing descriptions (`5,083` unscored by design — the engine rightly refuses to score snippets).
   - **Secondary cause (all `90` `DESCRIPTION_AVAILABLE` jobs were genuine mismatches):**
     - `89` came from SmartRecruiters (`Freshworks`) and `1` from an early `LINKEDIN_PAGE` capture (`id=1`, `UNVERIFIED` date).
     - Across those `90` jobs: **`84` did not mention Java**, **`89` did not mention Spring Boot/Spring**, **`74` required > 3 years experience** (mostly Staff / Lead / Principal roles requiring 12–18 years), and **`85` were posted > 72 hours earlier** (`oldest = 2026-04-18`, only 4 posted within 72h of Nov 3, of which the Nov 2 postings were Inside Sales).
     - Notice: The two `Lead Software Engineer - Full Stack` Freshworks jobs scored **`83.00%`**, yet were **rightly rejected** by mandatory gates (`>3 yrs` & stale `posted_at`).
   - **Matching nuance affecting genuine 1.5-yr Java jobs (Needs validation, DO NOT lower 90% blindly):**
     - In `Nov 2026` emails (`85` jobs), there **are** genuine non-senior Chennai Java roles (`Java Software Engineer` at Talentgigs/Synechron, `Java Spring boot Developer` at HYrEzy, `Java Full Stack` at Citi, plus `1,333` non-senior Java Chennai/Remote jobs across the backlog), **all stuck without JDs**.
     - Furthermore, checking `MatchScoringEngine.java` against the candidate's real resume (`23` skills; has Java/Spring/SQL/Angular/JUnit/Mockito/Git/Maven, does **not** list Docker/AWS/Kafka/Kubernetes): (a) `evaluateWorkSchedule` gives `0/5` pts unless `"5 days"` / `"Mon-Fri"` appears verbatim (rare in JDs, dropping the effective ceiling to **95**), and (b) `MandatoryGatesChecker` rejects `"Java+React"` or `"Java Angular Developer"` if `"full stack"` isn't literally in the title.

4. **Is SmartRecruiters Enrichment Working in Production?**
   - **Yes in the Nov 2 V9 JAR** (`jobs_enriched_smartrecruiters = 89` in Scan 17; `logs/job-scan.log` proves `api.smartrecruiters.com` listed `123` Freshworks postings in Scan 18).
   - **No in `src/`**, where `SmartRecruitersJobDescriptionProvider` is completely absent. And Scan 18 enriched `0` because all matching currently-open Freshworks roles were already enriched 5 minutes earlier in Scan 17.

5. **Is Gmail Backlog Processing Reliable, and Can Catch-Up & Shutdown Recovery Run Safely?**
   - **Gmail paging + rate limiting + checkpoints** in `GmailClientService` + `LinkedInEmailJobSource`: Reliable against quota limits (`50 req/min`, `1,200 ms`, `300` emails/scan cap, `DISCOVERED -> FETCHED -> PROCESSED` DB checkpoints). **`833` `DISCOVERED` emails remain**, needing ~3 scans (~18 minutes total at 300 emails/scan). However, **`StoredCredential` is from Nov 3** and will almost certainly need `POST /api/gmail/authorize` first.
   - **Catch-up scan risk:** Starting the app today will immediately launch `startup-catch-up-scan` (because Scan 18 was >12 hours ago) BEFORE the user re-authorizes Gmail or inspects pending jobs unless controlled.
   - **Forced-shutdown recovery (`V10`):** **Not safe at DB audit level today** — in-memory `AtomicBoolean` clears on reboot so scans aren't blocked, **but** Scan #16 remains permanently `IN_PROGRESS` (`completed_at = NULL`), there is no `last_heartbeat_at`, and `Interrupted` scans aren't automatically repaired.

---

## 5. V1 Completion Estimate (Honest, Evidence-Based)

**Genuine V1 Completion: ~60%** (`59.5 / 100` weighted across verified deployable workspace source + live production readiness)

| Area | Weight | Earned | Evidence Basis |
|---|---:|---:|---|
| 1. Build, `src/`-to-JAR Parity & Hygiene | 10% | **3.0%** | 170 `src/` tests pass, but `src/` is at V6 while prod DB/JAR are at V9; README claims non-existent V10/243 tests |
| 2. MySQL Persistence & Flyway Migrations | 10% | **7.5%** | Prod MySQL V9 healthy (`5,979` jobs, `0` failed migrations); missing V7–V9 in `src/` and V10 not built/tested |
| 3. Gmail OAuth, Pacing & Checkpointing | 12% | **10.0%** | Proven across Scans 14–18 (`1,300` emails, `0` quota failures); V8 `GmailMessageBodies`/enum missing in `src/`, token likely stale |
| 4. Email Parsing & Field Extraction | 8% | **4.0%** | `0 Unknown Company` in V9 JAR + DB; **fixed parser & reprocessing missing from `src/`** |
| 5. Deduplication & Long URLs | 8% | **5.0%** | `0` dup external IDs & `0` missing URL hashes in DB; `src/` lacks V7 `TEXT`/`normalized_url_hash` query |
| 6. Resume PDF/DOCX Parsing & Profile | 8% | **7.5%** | Verified on live resume (`23` skills, `1.50` yrs) + 10 unit/JPA tests |
| 7. Matching Engine, Gates & Threshold | 12% | **9.0%** | 43 unit tests + 90 real rejections verified; never verified on a live >=90% match + minor gate/schedule gaps |
| 8. ATS Integrations & Full JD Retrieval | 12% | **4.0%** | GH/Lever mock-only (empty `.env`); SmartRecruiters live in JAR only (`89` enriched), missing from `src/`; 85% pending |
| 9. Output Files, REST API & Dashboard | 10% | **5.5%** | Dashboard & 15 MockMvc tests work; stale TXT/CSV files, O(N^2) file scans, unpaginated 5,979-row UI/API, `AdminController` missing in `src/` |
| 10. Scheduling, Recovery (`V10`), Scripts & Ops | 10% | **4.0%** | Bat scripts & startup catch-up verified; **V10 heartbeat/Scan #16 repair absent**, Task Scheduler not registered |
| **Total Verified V1 Completion** | **100%** | **59.5% (~60%)** | Deployable end-to-end V1 requires closing source parity (`V7–V9`), `V10` crash recovery, critical output/UI bugs, and live verification |

---

## 6. Realistic Finish-Today Plan (November 26, 2026)

To deliver a genuinely verified, safe, personal-use **V1 today** without cutting corners on database safety:
- **Realistic today scope (~5–7 hours focused engineering + testing + live scan):** Complete **all `P0` tasks** plus targeted high-ROI **`P1`** tasks (real-JD matching validation, `"Java+React"` / work-schedule calibration check only with evidence, checking any Greenhouse/Lever/SmartRecruiters boards among user's top companies, dashboard pagination/usability).
- **Defer to `P2` (post-V1):** Enterprise Workday/SuccessFactors integrations (impossible without private APIs), full UI skill editor, auth/multi-user login, Telegram setup (optional `.env`), historical 2025 backlog scraping.

### Priority Matrix & Detailed Tasks

---

#### P0 — Essential for V1 (Must Complete & Verify Today)

##### P0-1: Preserve Production Artifacts & Restore V7–V9 Source Parity into `src/` (~90 min)
- **Exact Problem:** `src/` (`V6`) is missing all `V7`, `V7_1`, `V8`, and `V9` SQL/Java migrations, entities, repositories, services, and `AdminController`, preventing any safe Maven build or `V10` development.
- **Evidence:** `BOOT-INF/classes/` diff between `target/smart-job-finder-1.0.0.jar` (`60388787...`) and `target/classes` shows 18 JAR-only classes/migrations; `flyway_schema_history` shows `V7` (`-1997864402`), `V8` (`-32309182`), `V9` (`1303575215`) already applied in MySQL.
- **Exact Files/Classes to Create or Update:**
  - Copy exact SQL files `V7__long_url_storage.sql`, `V8__job_correction_audit.sql`, `V9__description_provenance.sql` from JAR into `src/main/resources/db/migration/` (**must keep byte-exact content so Flyway CRC32 checksums match!**).
  - Create `src/main/java/db/migration/V7_1__Backfill_normalized_url_hash.java`.
  - Restore/implement matching V7–V9 Java sources in `src/main/java`: `AdminController.java`, `EmailReprocessingService.java`, `SmartRecruitersJobDescriptionProvider.java`, `JobCardLines.java`, `GmailMessageBodies.java`, `JobCorrectionAudit.java`, `JobCorrectionAuditRepository.java`, plus V7–V9 updates to `JobPosting`, `ScanRun`, `JobPostingRepository`, `JobDeduplicationService`, `ScanExecutionService`, `PendingJobRecoveryService`, `LinkedInEmailJobSource`, `LinkedInEmailParser`, `ApiController`, `OutputFileService`, `DescriptionSource` (`SMARTRECRUITERS`), `GmailMessageStatus` (`IGNORED_NON_JOB_ALERT`), `JobFinderProperties`, and `application.yml`.
- **Implementation Steps:**
  1. First copy `target/smart-job-finder-1.0.0.jar` to a safe timestamped backup folder (outside `target/`, e.g., `backups/v9-prod-2026-11-02.jar`) and take a fresh `mysqldump` pre-work backup (`backups/smart_job_finder_backup_2026-11-26.sql`).
  2. Extract byte-exact `V7`, `V8`, `V9` SQL files from the backup JAR into `src/main/resources/db/migration/`.
  3. Inspect `javap -c` on the V9 JAR classes to reconstruct 100% compatible Java source for `V7_1` through `V9` features (matching DB schema and `run-scan.bat`/`reprocess-emails.ps1` contracts).
  4. Write/restore unit & integration tests for V7 (`>1000` char URLs & `normalized_url_hash`), V8 (`JobCardLines`, `EmailReprocessingService`, `AdminController`, `IGNORED_NON_JOB_ALERT`), and V9 (`SmartRecruitersJobDescriptionProvider`, provenance columns).
- **Tests Required:** `FlywayMigrationTest` verifying V1 -> V9 (matching production MySQL checksums) + H2 backfill test; `SmartRecruitersJobDescriptionProviderTest`; `EmailReprocessingServiceTest`; `AdminControllerTest`; updated `ApiControllerTest` & `LinkedInEmailParserTest`.
- **Dependencies:** None (must be Task #1).
- **Estimate:** 90 minutes.
- **Verification:** `mvn verify` passes all tests; `test-migration.bat` on throwaway MySQL copy starts new JAR cleanly with Flyway validating all V1–V9 checksums against production dump.

##### P0-2: Implement V10 Scan Heartbeat, Stale-Scan Recovery & Repair Scan #16 (~45 min)
- **Exact Problem:** No `last_heartbeat_at` column, no `ScanStatus.INTERRUPTED`, no startup stale-scan recovery; Scan #16 (`2026-11-02 21:12:00`) remains stuck `IN_PROGRESS` with `completed_at = NULL`.
- **Evidence:** `SHOW COLUMNS FROM scan_runs` ends at `jobs_enriched_smartrecruiters`; `ScanStatus.java` only has `IN_PROGRESS, COMPLETED, FAILED`; Scan #16 `IN_PROGRESS` row in MySQL.
- **Exact Files/Classes to Change:**
  - `src/main/resources/db/migration/V10__scan_heartbeat_and_recovery.sql` (new)
  - `src/main/java/com/smartjobfinder/enums/ScanStatus.java` (add `INTERRUPTED`)
  - `src/main/java/com/smartjobfinder/entity/ScanRun.java` (add `lastHeartbeatAt`)
  - `src/main/java/com/smartjobfinder/repository/ScanRunRepository.java` (conditional bulk/stale update query)
  - `src/main/java/com/smartjobfinder/service/job/ScanExecutionService.java` (60s scheduled heartbeat + `Throwable` / `Error` handling updating `FAILED`)
  - `src/main/java/com/smartjobfinder/service/job/StaleScanRecoveryService.java` (new, `@EventListener(ApplicationReadyEvent.class)` `@Order` before catch-up scan, conditional SQL marking stale `IN_PROGRESS` > 10 min without heartbeat — and Scan #16 where `last_heartbeat_at IS NULL` & `started_at < cutoff` — as `INTERRUPTED`)
  - `test-migration.ps1` (update expected latest migration check from `'9'` to `'10'`).
- **Implementation Steps:**
  1. Write `V10__scan_heartbeat_and_recovery.sql` adding `last_heartbeat_at TIMESTAMP NULL` to `scan_runs` (without mutating existing history destructively; let startup recovery repair Scan #16 via conditional `UPDATE` or explicit documented `V10` one-time repair for stale pre-V10 `IN_PROGRESS` scans older than 10 min!).
  2. Wire periodic 60s heartbeat updates while a scan runs and startup repair **before** `JobScanScheduler.onApplicationReady()` runs catch-up.
  3. Add UTF-8 byte-safe truncation for `ScanRun.errorMessage` (<65,535 bytes) and ensure `Error` (not just `Exception`) records `FAILED`.
- **Tests Required:** `StaleScanRecoveryServiceTest` (marks stale >10m / null-heartbeat Scan #16 as `INTERRUPTED`, leaves fresh <10m active scan untouched); `ScanExecutionServiceTest` (heartbeat updated, OOM/Error recorded as `FAILED` and lock released); `FlywayMigrationTest` V1–V10 + V9->V10 upgrade.
- **Dependencies:** `P0-1`.
- **Estimate:** 45 minutes.
- **Verification:** `mvn verify` passes; `test-migration.bat` shows `V10` applied on throwaway MySQL copy and Scan #16 cleanly repaired to `INTERRUPTED` without touching any job/email row.

##### P0-3: Fix `OutputFileService` Staleness, Performance (`O(N^2)` I/O), and Format Reliability (~45 min)
- **Exact Problem:** Output TXT/CSV files still contain `3,837` pre-V8 `"Unknown Company"` / merged-title entries, never remove/update rows when a manual-review job becomes `QUALIFIED` or is reprocessed, re-read `5 MB` files on every single job evaluated (`O(N^2)`), and split CSV lines naively with `split("\",\"")`.
- **Evidence:** `OutputFileService.java` lines 100–248; `output/manual_review_jobs.txt` line 8 (`Unknown Company`); `output/all_scanned_jobs.csv` lines 2–5.
- **Exact Files/Classes to Change:**
  - `src/main/java/com/smartjobfinder/service/storage/OutputFileService.java`
  - `src/main/java/com/smartjobfinder/service/job/ScanExecutionService.java`, `EmailReprocessingService.java`, `PendingJobRecoveryService.java`
- **Implementation Steps:**
  1. Keep in-scan URL sets in memory or add a fast atomic `syncOutputFilesFromDatabase()` / `rebuildOutputs(...)` step at the end of a scan, manual description paste, or email reprocessing apply — OR update/replace stale records by job URL/ID atomically (`.tmp` -> `ATOMIC_MOVE`, `REPLACE_EXISTING`) while preserving all previously qualified historical matches stored in MySQL (MySQL is the source of truth!). Note: verify Notepad-compatible CRLF/UTF-8 formatting in `matched_jobs.txt`.
  2. Replace fragile `line.split("\",\"")` CSV parsing with OpenCSV `CSVReader` (already on classpath!).
- **Tests Required:** Extend `OutputFileServiceTest` (updating a job from `NEEDS_MANUAL_REVIEW` -> `QUALIFIED` removes it from `manual_review_jobs.txt`, updates CSV status/score, preserves older `QUALIFIED` entries in `matched_jobs.txt`, prevents duplicate URLs, handles quoted commas).
- **Dependencies:** `P0-1`.
- **Estimate:** 45 minutes.
- **Verification:** Unit tests pass; after scan/sync, `matched_jobs.txt`, `near_miss_jobs.txt`, `manual_review_jobs.txt`, and `all_scanned_jobs.csv` match MySQL 1:1 with zero `"Unknown Company"` artifacts.

##### P0-4: Fix `ApiController` Validation & Reconcile Documentation / Security / `.gitignore` (~30 min)
- **Exact Problem:** `ApiController.uploadResume` throws `InvalidFileException` on empty file without a `@RestControllerAdvice` -> HTTP 500; `README.md` and `docs/` reference missing reports/V10/243 tests; `make-clean-zip.bat` leaks `*.rar` (`sodaAij.rar`) and `*backup*.sql` if executed; `.env` has dead legacy `LINKEDIN_*` properties.
- **Evidence:** `ApiController.java` line 260; `make-clean-zip.bat` line 10; `README.md` vs `src/`.
- **Exact Files/Classes to Change:**
  - `src/main/java/com/smartjobfinder/controller/ApiController.java` (or new `GlobalExceptionHandler.java`)
  - `make-clean-zip.bat` (add `--exclude=*.rar --exclude=*.sql --exclude=*backup* --exclude=*-result.txt --exclude=logs --exclude=backups`)
  - `README.md` (rewrite strictly to match verified implementation, actual test count, actual migration versions, actual endpoints, no fictional files).
- **Implementation Steps:**
  1. Add `@RestControllerAdvice` returning HTTP 400 JSON for `InvalidFileException`, `ResumeParsingException`, and validation errors.
  2. Fix `make-clean-zip.bat` exclusions.
  3. Update `README.md` and docs after all code/tests pass so every badge, endpoint, and test count is 100% factual.
- **Tests Required:** Add empty-file & invalid-extension MockMvc test in `ApiControllerTest` expecting `400`.
- **Dependencies:** `P0-1`, `P0-2`, `P1-3`.
- **Estimate:** 30 minutes.
- **Verification:** `mvn verify` passes; `README.md` links validated against actual files in repo.

##### P0-5: Safe Throwaway MySQL Migration Test, Pre-Deploy Backup & Production Rollout (~45 min)
- **Exact Problem:** Production MySQL & OAuth runtime must be safely upgraded from V9 to V10, Gmail OAuth re-authorized, `833` backlog emails drained cleanly, and Windows scheduled execution verified without data loss.
- **Evidence:** Scan #16 stuck, `833` `DISCOVERED` emails, Nov 3 `StoredCredential` likely expired, `schtasks` has no task registered.
- **Exact Files/Scripts Used:** `test-migration.bat`, `test-migration.ps1`, `start.bat`, `stop.bat`, `run-scan.bat`, `docs/WINDOWS_SCHEDULER_SETUP.md`.
- **Implementation Steps:**
  1. Ensure `mysqldump` pre-deploy backup succeeds (`backups/smart_job_finder_pre_v10_YYYY-MM-DD.sql`).
  2. Build new JAR cleanly (`mvn clean verify`) ONLY after preserving Nov 2 backup JAR.
  3. Run `test-migration.bat` against throwaway MySQL copy -> must print `[PASS]`.
  4. Temporarily or cleanly handle startup catch-up: start app (`start.bat`), verify `/api/health` (`UP`, schema V10, Scan #16 repaired to `INTERRUPTED`).
  5. Re-authorize Gmail OAuth via `POST /api/gmail/authorize` (interactive browser sign-in by user).
  6. Run `run-scan.bat` (and drain remaining `833` `DISCOVERED` emails cleanly across controlled scans) and verify DB counts, `scan_summary.txt`, and `output/*`.
  7. Register & test Windows Task Scheduler (`SmartJobFinder-BackgroundDaemon`) at logon/startup so 8 AM / 8 PM IST runs unattended.
- **Tests Required:** `test-migration.bat` `[PASS]`; live `/api/health`, `/api/scan/history`, live Gmail scan, manual description paste smoke test (`POST /api/jobs/{id}/description` or `POST /api/jobs/manual` end-to-end check).
- **Dependencies:** `P0-1`, `P0-2`, `P0-3`, `P0-4`.
- **Estimate:** 45 minutes (+ interactive Gmail sign-in & ~6–15 min Gmail rate-limited scan time).
- **Verification:** `/api/health` UP, 0 `IN_PROGRESS` scans left stale, V10 in `flyway_schema_history`, Gmail reading real inbox without errors, scheduled task registered.

---

#### P1 — Important (Include What Fits Safely Today)

##### P1-1: Fix Dashboard & `/api/jobs` Memory/DOM Scaling + 24h Metric Bug (~35 min)
- **Exact Problem:** `DashboardController` and `GET /api/jobs` load all `5,979+` `JobPosting` rows eagerly (`@EntityGraph("skillMatches")`) and render all `5,979` DOM rows in `dashboard.html` at once; metric card says `Posted < 24h` while config is `72h`.
- **Evidence:** `DashboardController.java` lines 52, 64–81; `dashboard.html` lines 340, 415–444; `ApiController.java` line 231.
- **Exact Files/Classes to Change:** `DashboardController.java`, `JobPostingRepository.java`, `ApiController.java`, `dashboard.html`.
- **Implementation Steps:** Move filtering/pagination into JPA (`Pageable`, e.g., page size 100 on dashboard, optional `page`/`size` or `limit` on `/api/jobs`, excluding `skillMatches` from list query), add safe null check on `company`, fix `postedWithin24h` label or query to use `properties.getFreshness().getMaxAgeHours()`.
- **Tests Required:** `DashboardControllerTest` pagination/filter tests (with 150 jobs verify page 1 renders cleanly); `ApiControllerTest` paginated query test.
- **Dependencies:** `P0-1`.
- **Estimate:** 35 minutes.
- **Verification:** Dashboard opens quickly on 5,979+ MySQL rows without browser freeze.

##### P1-2: Discover & Configure Public ATS Boards (Greenhouse/Lever/SmartRecruiters) for User's Top Java Employers (~30 min)
- **Exact Problem:** `GREENHOUSE_BOARDS` and `LEVER_SITES` are empty (`0` enriched), leaving `1,333` junior/non-senior Java jobs in Chennai/Remote without descriptions.
- **Evidence:** `.env` inspection; Top 25 pending companies SQL result (Guidehouse `789`, Freshworks `363`, Citi `172`, Accenture `171`, UPS `154`, Virtusa `138`, etc.).
- **Exact Files/Config to Change:** `.env` only (`GREENHOUSE_BOARDS`, `LEVER_SITES`, `SMARTRECRUITERS_COMPANIES`) — **never guess tokens**.
- **Implementation Steps:**
  1. Query **only** official public ATS APIs (`boards-api.greenhouse.io`, `api.lever.co`, `api.smartrecruiters.com`) via explicit verification script or user confirmation for known product/tech companies in the user's alerts (e.g., PayPal/Freshworks/etc. — most Indian service MNCs use Workday/Taleo and must NOT be guessed) and populate verified public boards in `.env`.
  2. Document clearly which inbox companies are non-ATS / manual-paste only (`NEEDS_MANUAL_REVIEW`).
- **Tests Required:** Live dry/recovery check (`/api/jobs/recover`) after adding verified boards.
- **Dependencies:** `P0-1` (SmartRecruiters in `src/`), `P0-5`.
- **Estimate:** 30 minutes.
- **Verification:** `scan_summary.txt` shows real `From Greenhouse` / `From Lever` / `From SmartRecruiters` counts > 0 for verified boards.

##### P1-3: Validate & Calibrate Matching Engine Edge Cases Against Real Java Backend JDs (~45 min)
- **Exact Problem:** Unverified edge cases in real Java job evaluation: (a) `MandatoryGatesChecker` line 65 rejects titles like `"Java+React Developer"` or `"Java Angular Developer"` even when Java is explicitly present; (b) `MatchScoringEngine.evaluateWorkSchedule` gives `0/5` pts when a JD doesn't literally write `"5 days a week"`, making it nearly impossible for real JDs missing any 1 minor stack item (like `Docker` or `AWS`) to hit `90%`; (c) `PendingJobRecoveryService` needlessly re-loops all `5,083` 2025 pending rows every scan.
- **Evidence:** `MandatoryGatesChecker.java` line 65 (`live-scan-investigation-result.txt` lines 252–259); `MatchScoringEngine.java` lines 117–150, 267–281; `resume_skills` profile `v2` (`23` skills, no Docker/AWS).
- **Exact Files/Classes to Change:** `MandatoryGatesChecker.java`, `MatchScoringEngine.java` (only after testing real Chennai Java JD fixtures with user review!), `PendingJobRecoveryService.java` (skip re-enrichment attempts or mark historical pre-cutoff backlog clearly without deleting).
- **Implementation Steps:**
  1. Test current scoring engine against 3–5 real Chennai 1–2 yr Java Backend/Full Stack JD texts pasted into a unit test fixture, showing exact score breakdowns to the user.
  2. Fix `MandatoryGatesChecker` line 65 where `"Java+React"` / `"Java Angular"` is treated as `"purely frontend"` when literal `"full stack"` is absent — confirm user preference on treating mixed Java + frontend titles as eligible Full Stack.
  3. Present any proposed scoring weight/neutral-schedule calibration to user for approval **before** altering the 90% contract.
- **Tests Required:** New fixture tests in `ResumeMatchingServiceTest` covering real Chennai Java Backend & Java Full Stack JDs.
- **Dependencies:** `P0-1` (and user confirmation on matching rule tweaks).
- **Estimate:** 45 minutes.
- **Verification:** Real 1–2 yr Chennai Java Backend JD scores accurately (`>= 90%` when core skills + location + experience align) and writes to `output/matched_jobs.txt`.

---

#### P2 — Future Improvements (Defer After V1 Is Live & Stable Today)

1. **Interactive Resume Skill Review UI & REST Endpoints** (`ApiController` + `dashboard.html` calling `ResumeProfileService.addOrUpdateSkill` / `removeSkill`, plus automatic re-scoring of recent jobs after skill edit) — *~90 min*.
2. **Additional Public ATS Providers (Ashby, Workable, Recruitee public JSON APIs)** — *~2–3 hrs* (enterprise Workday/SuccessFactors/iCIMS remain out of scope without official APIs).
3. **Telegram Alert Configuration & Verification** (setting `TELEGRAM_BOT_TOKEN` & `TELEGRAM_CHAT_ID` in `.env` and testing real bot delivery) — *~15 min* (user optional).
4. **GitHub Actions CI Workflow & Old Backlog Archival** (`.github/workflows/build.yml` + optional dashboard toggle to hide 2025/stale >30-day `NEEDS_MANUAL_REVIEW` jobs without deleting DB records) — *~45 min*.

### Today's Honest Schedule Assessment
- **`P0-1` through `P0-5` (~4 hours) + `P1-1`, `P1-2`, `P1-3` (~1.8 hours) = ~5.5–6 hours total** -> **Realistically finishable TODAY (Nov 26, 2026)** if started promptly after audit approval, leaving `P2` items cleanly deferred.

---

## 7. Database Migration, Backup, Deployment & Rollback Procedures

### 7.1 Backup & Migration Rules (Mandatory Before Any Code/DB Change)
1. **Back up the surviving V9 JAR first:** Copy `target/smart-job-finder-1.0.0.jar` (`SHA256: 60388787...`) to `backups/smart-job-finder-1.0.0-v9-prod.jar`.
2. **Take a fresh MySQL dump** using temporary `.cnf` options file (no password on CLI):
   `mysqldump --defaults-extra-file=... --single-transaction --no-tablespaces --result-file=backups\smart_job_finder_pre_v10_2026-11-26.sql smart_job_finder`
3. **Preserve exact Flyway checksums (`V1`–`V9`):** Extract `V7__long_url_storage.sql`, `V8__job_correction_audit.sql`, `V9__description_provenance.sql` directly from the Nov 2 JAR so checksums (`-1997864402`, `-32309182`, `1303575215`) validate cleanly against existing `flyway_schema_history`.
4. **Always test on throwaway MySQL first:** Run `test-migration.bat` (`smart_job_finder_migration_test`) after building the new JAR (`V10`) and confirm `[PASS]` with zero job/email/URL loss before touching production.

### 7.2 Safe Production Deployment Procedure
1. Verify app is stopped (`stop.bat`).
2. Confirm backups exist (V9 JAR copy + Nov 26 `.sql` dump).
3. Build tested JAR (`mvn clean verify` — all unit/integration/Flyway tests passing).
4. Run `test-migration.bat` (must exit `0` with `[PASS]` verifying V9 -> V10 upgrade on MySQL 8 dump copy, Scan #16 repair to `INTERRUPTED`, URL hash integrity, and identical row counts).
5. Clean unused legacy `LINKEDIN_*` lines from `.env` (keep secrets untouched).
6. Start production app (`start.bat`), verify `GET http://127.0.0.1:8080/api/health`.
7. Check `GET http://127.0.0.1:8080/api/scan/history` to verify Scan #16 is now `INTERRUPTED` (no stale `IN_PROGRESS`).
8. Re-authorize Gmail OAuth (`POST http://127.0.0.1:8080/api/gmail/authorize`) and confirm browser consent finishes cleanly.
9. Run `run-scan.bat` cleanly to process next Gmail batch, check `output/scan_summary.txt`, `logs/job-scan.log`, and `logs/error.log`.
10. Register Windows Task Scheduler (`SmartJobFinder-BackgroundDaemon`) per `docs/WINDOWS_SCHEDULER_SETUP.md`.

### 7.3 Rollback Procedure
If any issue occurs during or after V10 deployment:
1. Run `stop.bat` immediately.
2. Restore the Nov 2 V9 JAR: copy `backups\smart-job-finder-1.0.0-v9-prod.jar` back over `target\smart-job-finder-1.0.0.jar`.
3. If V10 schema migration ran and needs full DB revert: restore `backups\smart_job_finder_pre_v10_2026-11-26.sql` into `smart_job_finder` using `mysql.exe` (via `.cnf` file).
4. Run `start.bat` and verify `GET http://127.0.0.1:8080/api/health` and MySQL row counts match pre-deploy snapshot.

### 7.4 Final End-to-End V1 Verification Checklist
- [ ] `git status` shows V7–V10 sources, migrations, tests, and accurate `README.md` cleanly tracked.
- [ ] `mvn clean verify` passes 100% with 0 failures/errors/skipped.
- [ ] `test-migration.bat` passes `[PASS]` against throwaway MySQL 8 copy.
- [ ] Live `/api/health` returns `UP` on `127.0.0.1:8080`; Scan #16 repaired (`INTERRUPTED`); zero stale `IN_PROGRESS` scans.
- [ ] Forced-kill recovery test verified (or simulated integration test + heartbeat column populated during live scan).
- [ ] Gmail OAuth authorized; live scan reads real LinkedIn alert emails without quota failure; `DISCOVERED` backlog drains cleanly.
- [ ] Re-processed/updated output files (`matched_jobs.txt`, `near_miss_jobs.txt`, `manual_review_jobs.txt`, `all_scanned_jobs.csv`, `scan_summary.txt`) match MySQL 1:1 with no stale `"Unknown Company"` entries.
- [ ] Dashboard loads fast with pagination on all `5,979+` rows; `Add Description` (`POST /api/jobs/{id}/description`) tested end-to-end on at least one real Chennai Java job from Nov 2026 and output verified.
- [ ] Windows Task Scheduler task created and tested on demand (`schtasks /query`).

---

**Next Action:** Awaiting user review and approval of this audit before starting `P0-1`.
