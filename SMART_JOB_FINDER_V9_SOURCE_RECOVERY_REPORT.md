# Smart Job Finder — Phase 0: V9 Source Recovery & Baseline Verification Report

**Date:** November 26, 2026 (IST)  
**Workspace:** `C:\Credo System\AIautoJobFinder`  
**Phase Scope:** Phase 0 only (Preserve artifacts, search for recoverable V7–V9 source, compare `src/` vs. V9 JAR vs. SQL backups, establish trustworthy V9 baseline)  
**Restrictions Enforced:** Zero changes to `src/`, `.env`, `credentials/`, production MySQL, or production `target/smart-job-finder-1.0.0.jar`; no `mvn clean`/`mvn package`, no app start/stop, no scans, and no secrets printed.

---

## Executive Conclusion

1. **Production V9 JAR safely backed up outside `target/`:** Copied to `backups\smart-job-finder-1.0.0-v9-prod-backup-2026-11-26-2157.jar` (`92,525,273` bytes) with SHA-256 verified identical (`603887873743C85A423D3941FC6D4F6307084BC402B41DB8312387196132C880`).
2. **Original V7–V9 `.java` source files do NOT exist anywhere on this machine:** Exhaustive read-only inspection of `sodaAij.rar`, `dist\smart-job-finder-source.zip`, `oldbackup.env.zip`, `Downloads\app.zip`, Git history/reflogs/objects, `target\classes`, `bin\`, VS Code Local History, Eclipse/STS workspaces, and local directories confirms every archive and Git commit stops at **V6** (`2026-11-02 16:51` or earlier). V7–V9 was built externally (e.g., the separate coding environment on Nov 2 evening), which returned only the compiled JAR, operational scripts, and MySQL dumps to this workspace.
3. **All V7–V9 SQL migrations, config diffs, and full debug-symbol bytecode ARE intact inside the V9 JAR:**
   - **Byte-exact SQL (`V7`, `V8`, `V9`)** and `application.yml` (+4 lines for `jobfinder.smartrecruiters.companies`) exist in `BOOT-INF/classes/` and validate cleanly against live MySQL's `flyway_schema_history` checksums.
   - All **124 compiled classes** in the V9 JAR (`79` exact bytecode matches to `src/`, `3` pure compiler-lowering matches, `27` functionally changed `src/` classes, and `15` JAR-only `.class` files) were compiled with full debug symbols (`LocalVariableTable`, `LineNumberTable`, `MethodParameters`), preserving original variable/parameter names, regexes, constants, lambdas, and API contracts.
4. **Full V9 database backup integrity verified:** Workspace `smart_job_finder_backup_before_v10.sql` (`12,550,151` bytes, `2026-11-04 00:04:58`) is a complete, non-truncated dump of the **V9 production database** matching live MySQL row-for-row (`5,979` jobs, `2,142` emails, `18` scans, `9,147` audit rows).

---

## 1. Preserved Artifacts & Production JAR Verification

| Artifact | Path | Size (Bytes) | Modified Time | Verified SHA-256 | Status |
|---|---|---:|---|---|---|
| **Production V9 JAR (untouched)** | `C:\Credo System\AIautoJobFinder\target\smart-job-finder-1.0.0.jar` | `92,525,273` | `2026-11-02 21:07:15` | `603887873743C85A423D3941FC6D4F6307084BC402B41DB8312387196132C880` | Preserved intact |
| **Timestamped Backup Copy** | `C:\Credo System\AIautoJobFinder\backups\smart-job-finder-1.0.0-v9-prod-backup-2026-11-26-2157.jar` | `92,525,273` | `2026-11-02 21:07:15` | `603887873743C85A423D3941FC6D4F6307084BC402B41DB8312387196132C880` | Verified exact copy |
| **V6 Pre-Repack Original JAR** | `C:\Credo System\AIautoJobFinder\target\smart-job-finder-1.0.0.jar.original` | `240,742` | `2026-11-02 16:51:00` | — | Preserved |

- **Manifest & Build Metadata (`META-INF/MANIFEST.MF` & `pom.properties` in V9 JAR):**
  - `Created-By: Maven JAR Plugin 3.4.2`, `Build-Jdk-Spec: 17`, `Spring-Boot-Version: 3.5.16`, `groupId=com.smartjobfinder`, `artifactId=smart-job-finder`, `version=1.0.0`.
- **Workspace Root SQL Backups Found (all preserved untouched):**
  1. `smart_job_finder_backup_before_v10.sql` — `12,550,151` bytes (`2026-11-04 00:04:58`) — **Complete V9 snapshot after Scan #18**
  2. `smart_job_finder_backup_before_v9.sql` — `8,309,350` bytes (`2026-11-02 21:09:58`) — **Complete V8 snapshot**
  3. `smart_job_finder_backup_before_v8.sql` — `7,022,055` bytes (`2026-11-02 19:33:27`) — **Complete V7.1 snapshot**
  4. `smart_job_finder_backup_2026-11-02.sql` — `4,153,179` bytes (`2026-11-02 17:58:30`) — **Complete V6 snapshot**
  5. `C:\Users\jayak\smart_job_finder_backup_2026-11-02.sql` — `0` bytes (`2026-11-02 17:53:53`) — Empty failed dump (5 min before the valid `17:58:30` root dump).

---

## 2. Archives, Git History & Local Source Search Findings

### 2.1 Archives & Archived Build Directories Inspected (List-Only; No Secrets Extracted/Printed)

| Location | Size / Timestamp | Schema Version Inside | Key Contents Found | V7–V9 Source Present? |
|---|---|---|---|---|
| `C:\Credo System\AIautoJobFinder\sodaAij.rar` | `165,408,211` bytes (`2026-11-02 17:14:20`) | **V1–V6** (`bin/` at V1–V2; `src/` & `target/` at V6) | `778` archive entries, `128` `.java`/`.sql` files (newest source `16:47`, newest JAR `16:51`, `92,475,912` bytes) | **No (`0` V7–V9 hits)** |
| `C:\Credo System\AIautoJobFinder\dist\smart-job-finder-source.zip` | `422,115` bytes (`2026-11-02 16:51:54`) | **V1–V6** | Snapshot of workspace source/docs at `16:51` (`README.md` `8,612` B, `test-migration.ps1` `6,985` B vs V9 `10,559` B) | **No** |
| `C:\Credo System\AIautoJobFinder\oldbackup.env.zip` | `163,789,202` bytes (`2026-10-31 20:27:34`) | **V1** | `V1__init_schema.sql` only | **No** |
| `C:\Users\jayak\Downloads\app.zip` | `83,793,406` bytes (`2026-10-31 13:36:16`) | **V1** (`291` files) | Oct 31 early build (`TASKS.md`, `target/test-classes`) | **No** |
| `C:\Credo System\AIautoJobFinder\bin\` | `2026-10-31 20:29` | **V1–V2** | `bin\target\smart-job-finder-1.0.0.jar` (`92,407,720` B, contains `V1` & `V2` only); stale Oct 31 `.class` files | **No** |
| `C:\Credo System\AIautoJobFinder\target\classes\` | Recompiled from `src/` | **V1–V6** (`109` `.class` files) | `maven-status` stops at `2026-11-02 16:49:31`; `.class` files match current V6 `src/` | **No** |

### 2.2 Git Branches, Commits, Stashes, Reflogs & Objects

- **Branches (`git branch -a`, `git show-ref`):** `* main` -> `8557f7b8dd48aced765c4e7e28e5a3d372401375`, `remotes/origin/main` -> `8557f7b8dd48aced765c4e7e28e5a3d372401375`. No other branches exist.
- **Tags & Stashes & Worktrees:** `git tag -l` empty; `git stash list` empty; `git worktree list` single working tree only.
- **Complete Commit Log (`git log --all` & `git reflog --all`):**
  - `5dcb823` (`2026-11-05 23:48:16 +0530`): `"first commit"` — `README.md` (`170` lines).
  - `8557f7b` (`2026-11-05 23:53:09 +0530`): `"full code"` — `151` files (contains `src/` at V6 + Nov 2 operational scripts + `V10`-aspirational `README.md`).
- **Object Integrity (`git count-objects -v`, `git fsck --full --unreachable --dangling`):** `0` loose objects, `207` packed objects in 1 pack, `0` unreachable or dangling commits/blobs. V7–V9 was never committed to Git.

### 2.3 Local Filesystem & IDE History Search

- Pruned recursive scans across `C:\Credo System`, `Desktop`, `Downloads`, `Documents`, `OneDrive`, `eclipse-workspace`, `C:\Users\jayak\Documents\workspace-spring-tools-for-eclipse-5.1.1.RELEASE` (incl. `.metadata\.plugins\org.eclipse.core.resources\.history`), `AppData\Local\Temp`, `.sts4`, `.m2`, `C:\work`, `C:\codes`, `C:\temp`, `C:\tmp`, and VS Code `%APPDATA%\Code\User\History`:
  - **0 hits** for any `.java` or `.sql` matching `SmartRecruiters*`, `EmailReprocessing*`, `AdminController*`, `JobCardLines*`, `GmailMessageBodies*`, `JobCorrectionAudit*`, `V7__*`, `V7_1*`, `V8__*`, `V9__*`.
  - The only copy of `LinkedInEmailParser.java` found on disk is the V6 file in `src/` (`8,912` bytes, `2026-11-02 15:56:24`).
  - STS 5.1.1 `.history` and `eclipse-workspace\.metadata` had `0` files modified in November 2026; VS Code History had only `README.md` and `.gitignore` from Nov 5.
  - Zero local decompiler JARs (`cfr`, `fernflower`, `vineflower`, `procyon`) were found; JDK 17 `javap.exe` is installed (`C:\Program Files\Java\jdk-17\bin\javap.exe`).

---

## 3. Comparison: Recovered / V9 JAR Artifacts vs. `src/` (V6)

### 3.1 Files Recoverable Byte-for-Byte from V9 JAR

| Resource / Artifact in V9 JAR | Size | Match Status vs. `src/` | Notes |
|---|---:|---|---|
| `V1__init_schema.sql` .. `V6__gmail_message_checkpoints.sql` | Same | **Byte-identical (`True`)** | Identical CRC32 checksums |
| `BOOT-INF/classes/db/migration/V7__long_url_storage.sql` | `1,265` B | **Missing in `src/`** | Extracted cleanly; alters URL columns to `TEXT`, adds `normalized_url_hash CHAR(64)` + index + 4 `scan_runs` V7 columns |
| `BOOT-INF/classes/db/migration/V8__job_correction_audit.sql` | `1,021` B | **Missing in `src/`** | Extracted cleanly; creates `job_correction_audit` + 2 indexes + 5 `scan_runs` V8 columns |
| `BOOT-INF/classes/db/migration/V9__description_provenance.sql` | `506` B | **Missing in `src/`** | Extracted cleanly; adds 3 provenance columns on `job_postings` + `jobs_enriched_smartrecruiters` on `scan_runs` |
| `BOOT-INF/classes/application.yml` | `3,997` B | `src/` has `3,816` B | Exact 4-line addition after `jobfinder.lever`: `smartrecruiters:\n    companies: "${SMARTRECRUITERS_COMPANIES:}"` |
| `META-INF/maven/.../pom.xml` | `5,755` B | **Byte-identical (`True`)** | Exact same `pom.xml` and exact same `113` `BOOT-INF/lib/*.jar` runtime dependencies |
| `templates/dashboard.html` (`22,160` B), `skills-dictionary.yml` (`5,490` B), `logback-spring.xml` (`2,544` B) | Same | **Byte-identical (`True`)** | Zero template or resource divergence other than `application.yml` |

### 3.2 Flyway Checksum Verification (V1–V9)

Using Flyway's normalized line-by-line CRC32 computation against the V9 JAR SQL files:

| Migration Version | Script | V9 JAR Computed CRC32 | Live MySQL `flyway_schema_history` & `before_v10.sql` | `src/` Status |
|---|---|---:|---:|---|
| `1` | `V1__init_schema.sql` | `1625093197` | `1625093197` | Exact match |
| `2` | `V2__add_near_miss_count.sql` | `737832723` | `737832723` | Exact match |
| `3` | `V3__retry_emails_without_jobs.sql` | `-1040942078` | `-1040942078` | Exact match |
| `4` | `V4__description_enrichment.sql` | `-1304081835` | `-1304081835` | Exact match |
| `5` | `V5__posted_date_source.sql` | `-213583716` | `-213583716` | Exact match |
| `6` | `V6__gmail_message_checkpoints.sql` | `-1862190241` | `-1862190241` | Exact match |
| `7` | `V7__long_url_storage.sql` | **`-1997864402`** | **`-1997864402`** | Missing in `src/` (recoverable verbatim from JAR) |
| `7.1` | `db.migration.V7_1__Backfill_normalized_url_hash` (`JDBC`) | `NULL` (Java migration) | `NULL` | Missing in `src/` (`V7_1.class` in JAR) |
| `8` | `V8__job_correction_audit.sql` | **`-32309182`** | **`-32309182`** | Missing in `src/` (recoverable verbatim from JAR) |
| `9` | `V9__description_provenance.sql` | **`1303575215`** | **`1303575215`** | Missing in `src/` (recoverable verbatim from JAR) |

### 3.3 Class-Level Diff Summary (`124` V9 JAR `.class` Files vs. `109` V6 `target/classes`)

Full `javap -p` + `javap -c` bytecode diffing accounts for **100% of all 124 `.class` files** (`0` classes exist only in `src/`):

#### A. Identical / Compiler-Equivalent Classes (`82` of `109` `src/` classes)
- **`79` `.class` files** match `src/` byte-for-byte in signature and compiled bytecode (`DashboardController`, `JobFreshnessEvaluator`, `MatchScoringEngine`, `MatchExplanationGenerator`, `ResumeMatchingServiceImpl`, `JobScanScheduler`, `TelegramNotifier`, resume parsers/extractors, `SkillDictionary`, `GuardedJobBoardHttpClient`, `RetryPolicy`, `GreenhouseJobSource`, `LeverJobSource`, `JobFinderProperties`, etc.).
- **`3` additional `.class` files differ ONLY by `javac` string-concatenation lowering** (`makeConcatWithConstants` typed arg vs `String.valueOf` + `String` arg) with **zero source-logic differences**: `GmailClientService`, `GmailRateLimiter`, `ManualJobSource`.

#### B. Missing `.class` Files Only in V9 JAR (`15` `.class` files = `10` missing source classes/nested records)
1. `com/smartjobfinder/controller/AdminController.class` (`6,056` B) — exposes `/api/admin/reprocess-emails` & `/api/admin/extraction-quality`.
2. `com/smartjobfinder/entity/JobCorrectionAudit.class` (`2,391` B) — JPA entity for `job_correction_audit` table.
3. `com/smartjobfinder/repository/JobCorrectionAuditRepository.class` (`756` B) — `findByJobPostingIdOrderByIdAsc`, `countByRunId`.
4. `com/smartjobfinder/integration/enrichment/SmartRecruitersJobDescriptionProvider.class` (`19,430` B) + `$Posting` (`2,126` B, `record`) + `$Sleeper` (`471` B) — queries `https://api.smartrecruiters.com/v1/companies/{id}/postings?destination=PUBLIC&limit=100&offset=...` and detail endpoint, reads `${jobfinder.smartrecruiters.companies:}`.
5. `com/smartjobfinder/integration/gmail/GmailMessageBodies.class` (`3,234` B) — MIME body/charset extractor (`bestBody`, `firstPart`, `charsetOf`).
6. `com/smartjobfinder/integration/gmail/JobCardLines.class` (`2,427` B) + `$1` (`1,657` B, `NodeVisitor`) — block-aware line extractor (`JobCardLines.of(Element)`).
7. `com/smartjobfinder/integration/gmail/LinkedInEmailParser$CardFields.class` (`2,751` B, `record`).
8. `com/smartjobfinder/service/job/EmailReprocessingService.class` (`25,140` B) + `$ReprocessReport` (`3,968` B, `record`) + `$FieldChange` (`2,005` B, `record`) — dry-run/apply reprocessing with `I-HAVE-A-BACKUP` confirmation, CSV audit reports, and transactional re-evaluation.
9. `com/smartjobfinder/service/job/PendingJobRecoveryService$StoredJobCounts.class` (`1,859` B, `record`).
10. `db/migration/V7_1__Backfill_normalized_url_hash.class` (`2,891` B) — `BaseJavaMigration` batch backfilling SHA-256 `normalized_url_hash` (`BATCH_SIZE`).

#### C. Functionally Changed `.class` Files (`27` classes present in both V6 `src/` and V9 JAR)

| Class | Size (V9 vs V6) | Verified V7–V9 Functional Changes |
|---|---:|---|
| `ApiController` | 21,999 vs 21,173 | Adds V7–V9 scan result JSON keys (`enrichedSmartRecruiters`, `jobsDiscoveredThisScan`, `emailsIgnoredNonJob`, `jobsWithCompany`, `jobsUnknownCompany`, `jobsTitleSeparated`, `jobsWithLocation`, `totalJobsStored`, `totalJobsAwaitingDescription`, `jobsNewlyPending`, `failedJobSaves`) matching `run-scan.bat` |
| `DiscoveredJobDto` | 6,826 vs 5,853 | Adds `parseLayout`, `descriptionSourcePostingId`, `descriptionRetrievedAt`, `descriptionMatchEvidence` |
| `JobPosting` | 11,958 vs 10,480 | Adds `normalizedUrlHash` (`CHAR(64)`), `prePersist()` calling `UrlNormalizationUtils.sha256Hex`, and 3 V9 provenance fields + getters/setters; `TEXT` URL columns |
| `ScanRun` | 13,083 vs 9,987 | Adds 10 V7/V8/V9 Integer metric fields + getters/setters (`totalJobsStored`, `totalJobsAwaitingDescription`, `jobsNewlyPending`, `failedJobSaves`, `emailsIgnoredNonJob`, `jobsWithCompany`, `jobsUnknownCompany`, `jobsTitleSeparated`, `jobsWithLocation`, `jobsEnrichedSmartRecruiters`) |
| `DescriptionSource` | 1,453 vs 1,390 | Adds enum constant `SMARTRECRUITERS` |
| `GmailMessageStatus` | 1,601 vs 1,525 | Adds enum constant `IGNORED_NON_JOB_ALERT` |
| `PostedDateSource` | 1,553 vs 1,490 | Adds enum constant `SMARTRECRUITERS` |
| `JobSourceProvider` | 1,667 vs 1,286 | Adds `default void acknowledgeFailures(Map<String, String>)` |
| `DescriptionMatch` | 2,937 vs 2,774 | Adds `sourcePostingId` record component & canonical constructor arg #8 |
| `GreenhouseJobDescriptionProvider` | 7,940 vs 7,917 | Passes `job.getExternalJobId()` as `sourcePostingId` to `DescriptionMatch` |
| `LeverJobDescriptionProvider` | 7,574 vs 7,551 | Passes `job.getExternalJobId()` as `sourcePostingId` to `DescriptionMatch` |
| `ManualJobDescriptionProvider` | 4,098 vs 3,791 | Passes `getDescriptionMatchEvidence()` & `getDescriptionSourcePostingId()` to `DescriptionMatch` |
| `JobEnrichmentService` | 8,158 vs 7,673 | Updated `apply(DiscoveredJobDto, DescriptionMatch, boolean)` propagation (sets provenance fields) |
| `JobMatchingRules` | 5,881 vs 5,612 | Adds `UNKNOWN_LOCATIONS` / `isKnown(String)` handling so placeholder locations don't corrupt ATS matching |
| `LinkedInEmailJobSource` | 18,910 vs 18,160 | Uses `GmailMessageBodies.bestBody`, counts non-job management emails (`IGNORED_NON_JOB_ALERT`), tracks company/title/location extraction counters, implements `acknowledgeFailures(...)` |
| `LinkedInEmailParser` | 20,340 vs 10,387 | Major rewrite: `JobCardLines.of`, 3 layout detectors (`CARD_LINK`, `TITLE_LINK`, `LINK_TEXT`), logo-alt company fallback, badge/salary/experience stripping, `isJobAlertManagementNotice` |
| `JobPostingRepository` | 3,963 vs 3,478 | Replaces `findByNormalizedUrl` with `findByNormalizedUrlHash`; adds `countBySource`, `countBySourceAndCompany`, `countBySourceAndLocation`, `countMergedTitles` |
| `ProcessedEmailRepository` | 1,496 vs 1,100 | Adds `findByStatusAndIdGreaterThanOrderByIdAsc(GmailMessageStatus, Long, Pageable)` for paginated admin reprocessing |
| `JobDeduplicationService` | 5,101 vs 4,703 | Tier 2 lookup hashes normalized URL via `UrlNormalizationUtils.sha256Hex` + calls `findByNormalizedUrlHash` before verifying full normalized URL equality |
| `JobPostingMapper` | 2,970 vs 2,694 | Maps V9 provenance fields (`descriptionSourcePostingId`, `descriptionRetrievedAt`, `descriptionMatchEvidence`) |
| `PendingJobRecoveryService` | 14,139 vs 13,443 | Adds `storedJobCounts()` (`total` & `awaitingDescription`); propagates V9 provenance fields on enrichment/manual description |
| `ScanExecutionService` & `$ScanCounters` | 23,140 vs 21,888 (+1,736) | Tracks `failedJobSaves`, calls `acknowledgeFailures`, stores V7–V9 `ScanRun` counts (`storedJobCounts()`, `jobsEnrichedSmartRecruiters`, extraction metrics) |
| `MandatoryGatesChecker` | 6,293 vs 6,256 | **Important discovery:** V9 JAR ALREADY added `BACKEND_IN_TITLE_PATTERN` (`java\|j2ee\|spring\|back[\\s-]*end\|full[\\s-]*stack\|microservices?`) to prevent false "purely frontend" rejections when titles like `"Java+React"` contain both backend and frontend keywords |
| `JobStorageService` | 10,032 vs 9,685 | Copies V9 provenance fields onto persisted `JobPosting` |
| `OutputFileService` | 18,245 vs 17,063 | Updated `writeScanSummary(...)` format (`Non-Job Emails`, `Company Read`, `Unknown Company`, `From SmartRecruiters`, etc.) |
| `UrlNormalizationUtils` | 5,703 vs 4,898 | Adds `public static String sha256Hex(String)` |

### 3.4 Operational Script Contract Compatibility

All scripts on disk match V9 JAR bytecode contracts **100%**:
- `start.bat` / `stop.bat` -> `GET /api/health` returning `application = "Smart Job Finder"` (present in `ApiController`).
- `run-scan.bat` -> `POST /api/scan/run`: All **28** expected JSON fields verified present in V9 `ApiController.class`.
- `reprocess-emails.bat` / `reprocess-emails.ps1` -> `GET /api/admin/extraction-quality` (`linkedInJobs`, `jobsWithCompany`, `jobsWithUnknownCompany`, `jobsWithSeparatedTitle`, `jobsWithMergedCardTitle`, `jobsWithLocation`) and `POST /api/admin/reprocess-emails?mode=...&limit=...&afterId=...&confirm=I-HAVE-A-BACKUP` returning `report` (`EmailReprocessingService$ReprocessReport`) -> all verified in `AdminController.class` & `ReprocessReport.class`.
- `test-migration.bat` / `test-migration.ps1` -> Expects Flyway `version = '9'`, `original_url`/`normalized_url` as `TEXT`, `normalized_url_hash CHAR(64)` indexed via `idx_job_postings_normalized_url_hash` -> matches `V7` & `V9` in JAR cleanly.

---

## 4. SQL Backup Integrity Assessment

| SQL Dump | Size (B) | Footer Check | Schema Version | Exact Table Tuple Counts | Integrity Verdict |
|---|---:|---|---|---|---|
| `smart_job_finder_backup_before_v10.sql` | `12,550,151` | `-- Dump completed on 2026-11-04 0:04:58` | **V9** (`10` Flyway rows `1`..`9`) | `job_postings=5,979`, `processed_emails=2,142`, `scan_runs=18`, `job_correction_audit=9,147`, `job_skill_matches=182`, `resume_profiles=2`, `resume_skills=46` | **Complete & exact match** with current production MySQL |
| `smart_job_finder_backup_before_v9.sql` | `8,309,350` | `-- Dump completed on 2026-11-02 21:09:58` | **V8** (`9` Flyway rows) | `job_postings=3,838`, `processed_emails=2,135`, `scan_runs=15`, `job_correction_audit=9,147` | Intact pre-V9 dump |
| `smart_job_finder_backup_before_v8.sql` | `7,022,055` | `-- Dump completed on 2026-11-02 19:33:27` | **V7.1** (`8` Flyway rows) | `job_postings=3,838`, `processed_emails=2,135`, `scan_runs=15` | Intact pre-V8 dump |
| `smart_job_finder_backup_2026-11-02.sql` | `4,153,179` | `-- Dump completed on 2026-11-02 17:58:30` | **V6** (`6` Flyway rows) | `job_postings=2,254`, `processed_emails=2,135`, `scan_runs=14` | Intact V6 dump |
| `C:\Users\jayak\smart_job_finder_backup_2026-11-02.sql` | `0` | N/A | N/A | N/A | **Unusable empty file** (ignore; never delete user files unasked) |

`smart_job_finder_backup_before_v10.sql` contains all V9 schema columns (`job_postings` 32 columns including `TEXT` URLs, `normalized_url_hash`, and provenance columns; `scan_runs` 36 columns; `job_correction_audit` 8 columns) and every live production record.

---

## 5. Recommended V9 Source Restoration Strategy (No Original `.java` Available)

Because no original `.java` copy of V7–V9 exists on disk, we must **reconstruct V7–V9 faithfully from the V9 JAR**, never write simplified placeholders, and prove functional equivalence with bytecode inspection + automated tests before starting `V10`:

1. **Verbatim Resource & SQL Restoration:**
   - Extract `V7__long_url_storage.sql`, `V8__job_correction_audit.sql`, `V9__description_provenance.sql` **byte-for-byte** from `backups\smart-job-finder-1.0.0-v9-prod-backup-2026-11-26-2157.jar` into `src\main\resources\db\migration\` so Flyway CRC32 checksums (`-1997864402`, `-32309182`, `1303575215`) remain bit-identical.
   - Apply the exact 4-line `smartrecruiters` block to `src\main\resources\application.yml`.
2. **Guided Decompilation + `javap -v -c -p -l` Cross-Verification (for the 10 missing + 27 changed classes):**
   - Run an open-source Java 17 decompiler (e.g., **Vineflower** — handles Java 17 `record`s, switch/lambdas, and `StringConcatFactory` accurately; fallback **CFR**) against ONLY our offline backup JAR into a scratch directory.
   - Because V9 `.class` files include full `-g` debug info (`LineNumberTable`, `LocalVariableTable`, `MethodParameters`), inspect every reconstructed class alongside `javap -v -c -p` to ensure **100% logic, regex, SQL, constant, transaction, exception, and edge-case fidelity** (never blind copy-paste of decompiler quirks).
   - Keep formatting, Spring annotations, and Javadoc clean and idiomatic to the rest of the repository; verify `pom.xml` requires **zero new dependencies**.
3. **Behavioral Equivalence & Contract Verification Gates Before `V10` (`P0-2`):**
   - Compile reconstructed V9 `src/` and verify `javap -p` method/field/signature parity against `V9 JAR` (`0` missing classes or methods across all 124 types).
   - Take a fresh `mysqldump` snapshot of current `smart_job_finder` before any build/test deployment.
   - Add thorough JUnit 5 / MockMvc / H2 / Flyway tests for all V7–V9 features (see Section 6) and pass `mvn clean verify` (`0` failures/errors/skipped).
   - Run `test-migration.bat` on throwaway MySQL copy (`smart_job_finder_migration_test` restored from current `smart_job_finder`) to prove Flyway validates **all V1–V9 checksums with 0 validation or drift errors**, starts on port `18080`, and passes all `run-scan.bat` / `reprocess-emails.ps1` API contracts.

---

## 6. Risks & Required Tests for V9 Baseline Sign-Off

### Key Risks
1. **Flyway Checksum Mismatch Risk:** Any line-ending conversion or accidental edit to extracted `V7`–`V9` SQL will change CRC32 and fail Flyway startup against production MySQL. *Mitigation:* Extract raw bytes directly from the backup JAR and verify CRC32 with Python + `test-migration.bat` on throwaway DB.
2. **Decompiler Artifact Risk:** Decompilers occasionally mis-order ternary/null checks, lambda capture order, or `TransactionTemplate` / JDBC `PreparedStatement` loops in `V7_1`, `LinkedInEmailParser`, and `EmailReprocessingService`. *Mitigation:* Cross-verify control flow against `javap -c` bytecode + cover every branch with dedicated tests.
3. **Hibernate `ddl-auto: validate` Risk:** Missing `@Column(columnDefinition = "TEXT")` or `"CHAR(64)"` or misnamed snake_case columns on `JobPosting`, `ScanRun`, or `JobCorrectionAudit` will abort app boot. *Mitigation:* Mandatory `test-migration.bat` boot check against real MySQL 8 schema.
4. **Silent Overwrite Risk Before V9 Lock-In:** Do NOT proceed to `V10` (`P0-2`) or overwrite `target\smart-job-finder-1.0.0.jar` until the reconstructed V9 build compiles cleanly, passes `mvn clean verify`, and passes `test-migration.bat`.

### Required Test Suite Additions to Validate V9 Parity
- **`FlywayMigrationTest`:** Execute V1 -> V9 end-to-end (including `V7_1` Java backfill of `normalized_url_hash`), verifying >2,000-character URLs and audit/provenance columns.
- **`UrlNormalizationUtilsTest` & `JobDeduplicationServiceTest`:** SHA-256 `normalized_url_hash` lookup + collision/exact-URL verification + `>1000`-char URL storage.
- **`LinkedInEmailParserTest`, `JobCardLinesTest`, `GmailMessageBodiesTest`:** Card-link, title-link, link-text layouts, logo alt fallback, badge/salary/experience cleanup, `isJobAlertManagementNotice`, MIME charset decoding.
- **`LinkedInEmailJobSourceTest` & `ScanExecutionServiceTest`:** `IGNORED_NON_JOB_ALERT` tracking, `failedJobSaves` + `acknowledgeFailures`, extraction telemetry counters, and `OutputFileServiceTest` summary lines (`Non-Job Emails`, `From SmartRecruiters`).
- **`SmartRecruitersJobDescriptionProviderTest`:** Public posting pagination, rate limiting, `POSTING_URL` matching, inactive/company mismatch guards, `releasedDate` -> Asia/Kolkata parsing, `DescriptionMatch` provenance fields.
- **`EmailReprocessingServiceTest` & `AdminControllerTest`:** `extraction-quality`, `dry-run` vs `apply` guard (`confirm=I-HAVE-A-BACKUP`), `JobCorrectionAudit` persistence, conflict detection, CSV report output.
- **`MandatoryGatesCheckerTest` (in `ResumeMatchingServiceTest`) & `ApiControllerTest`:** `BACKEND_IN_TITLE_PATTERN` (`"Java+React"` allowed, pure `"React Developer"` still rejected) and all 28 `POST /api/scan/run` JSON keys expected by `run-scan.bat`.

---

**Phase 0 Status:** Complete. Backup verified (`backups\smart-job-finder-1.0.0-v9-prod-backup-2026-11-26-2157.jar`). Ready for user review and approval to execute the V9 source restoration step (`P0-1`).
