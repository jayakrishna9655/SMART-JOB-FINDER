# SMART JOB FINDER — ARCHITECTURE SPECIFICATION

## 1. System Overview

**Smart Job Finder** is a personal job discovery and resume matching system implemented as a modular Spring Boot monolith. It operates without human intervention every 12 hours (at 08:00 AM and 08:00 PM IST), parsing LinkedIn job alert emails received in Gmail, extracting structured candidate profiles from uploaded resumes, evaluating job listings using deterministic multi-factor scoring rules, applying strict 24-hour freshness checks, and outputting qualified matches (score >= 90%) to both local text files and a MySQL database.

---

## 2. High-Level Architectural Diagram

```mermaid
graph TD
    subgraph "External Integrations"
        GMAIL["Gmail API (Read-Only OAuth 2.0)\nLinkedIn Job Alert Emails"]
        GH["Greenhouse Public API\nAuthorized Company Boards"]
        LEVER["Lever Public API\nAuthorized Postings"]
        MANUAL["Manual Entry\n(API / Web UI)"]
    end

    subgraph "Smart Job Finder Monolith"
        subgraph "Module 1: Ingestion"
            JSP["JobSourceProvider (Strategy)"]
            DEDUP["JobDeduplicationService\n(3-Tier Duplicate Filtering)"]
            GMAIL --> JSP
            GH --> JSP
            LEVER --> JSP
            MANUAL --> JSP
            JSP --> DEDUP
        end

        subgraph "Module 2: Resume Processing"
            PARSER["ResumeParserService\n(PDFBox 3.x & POI 5.x)"]
            DICT["SkillDictionary\n(Synonyms & Boundary Regex)"]
            PROF["ResumeProfileService\n(Versioning & Persistence)"]
            PARSER --> PROF
            DICT --> PROF
        end

        subgraph "Module 4: Matching Engine"
            GATES["MandatoryGatesChecker\n1. Java Core Presence\n2. Backend Role Focus\n3. Spring Boot/Spring Req\n4. Experience <= 3.0 yrs\n5. Age <= 72 hrs (configurable)\n6. Full Description Availability"]
            SCORER["MatchScoringEngine (0-100 pts)\n- Skills: 45 pts\n- Role Alignment: 20 pts\n- Experience Alignment: 15 pts\n- Responsibilities: 10 pts\n- Location: 5 pts\n- Work Schedule: 5 pts"]
            DEDUP --> GATES
            PROF --> SCORER
            GATES --> SCORER
        end

        subgraph "Module 5 & 6: Storage & Outputs"
            MYSQL[("MySQL 8 Database\nFlyway Migrations")]
            FILE_WRITER["OutputFileService\n(Atomic Summary, Append-Only Job Files)"]
            MATCHED["output/matched_jobs.txt\n(Score >= 90% & Gates Passed)"]
            REVIEW["output/manual_review_jobs.txt\n(Missing Info / Review)"]
            CSV["output/all_scanned_jobs.csv\n(Full CSV Audit Log)"]
            SUMMARY["output/scan_summary.txt\n(Run Status & Counts)"]

            SCORER --> MYSQL
            SCORER --> FILE_WRITER
            FILE_WRITER --> MATCHED
            FILE_WRITER --> REVIEW
            FILE_WRITER --> CSV
            FILE_WRITER --> SUMMARY
        end

        subgraph "Execution & Scheduling"
            SCHED["JobScanScheduler\n(Spring @Scheduled 12h: 08:00 & 20:00 IST)"]
            EXEC["ScanExecutionService\n(Concurrency Lock via AtomicBoolean)"]
            REST["REST API Controllers\n(/api/jobs, /api/scan, /api/resume)"]
            DASH["Thymeleaf Web UI\n(Responsive Dashboard)"]

            SCHED --> EXEC
            REST --> EXEC
            EXEC --> JSP
            DASH --> REST
        end
    end
```

---

## 3. Core Modules and Interfaces

### Module 1: Job Discovery (`com.smartjobfinder.integration`)
- `JobSourceProvider`: Interface defining `JobSourceType getSourceType()`, `boolean isEnabled()`, and `List<DiscoveredJobDto> fetchJobs(LocalDateTime since)`.
- `LinkedInEmailJobSource`: Reads Gmail messages from `jobalerts-noreply@linkedin.com` using the official Google API Client and read-only OAuth 2.0 scope. It follows Gmail's page tokens (up to 5,000 email IDs), skips emails already processed, and opens at most 300 new emails per scan; the rest are read on the next scan. It extracts the job link, title, company, location, email preview, email received time and email ID. It makes no requests to LinkedIn, and it gives a posting date only when the email states one ("3 hours ago", counted from when the email arrived).
- `GreenhouseJobSource`: Integrates with public Greenhouse boards (`/v1/boards/{board}/jobs?content=true`) to fetch full job descriptions.
- `LeverJobSource`: Integrates with public Lever job boards (`/v0/postings/{site}?mode=json`).
- `GuardedJobBoardHttpClient`: The only HTTP client for job data. It refuses `linkedin.com`, `lnkd.in` and `licdn.com` addresses, including redirects to them.
- Gmail quota: every full message read (`messages.get`, format `full`) goes through one `GmailRateLimiter` and one lock, so reads are sequential and spaced at least 1200 ms apart (about 50 a minute, against Gmail's 6000 units a minute at about 60 units per read). Listing message IDs (`messages.list`) is not paced. A quota error (HTTP 429, or HTTP 403 with `rateLimitExceeded`, `userRateLimitExceeded`, `RATE_LIMIT_EXCEEDED` or `totalQueryCostPerMinutePerUser`) stops reading, keeps the sign-in, and starts a cooldown: at least 60 s or `Retry-After`, doubling for each quota error in a row up to 15 minutes, plus up to 20% jitter. Other 403 errors, such as missing permissions, are reported as sign-in problems as before.
- Gmail checkpoints: `processed_emails` holds a status per message: `DISCOVERED` (listed), `FETCHED` (read, jobs not saved yet), `PROCESSED` (jobs saved), `FAILED_RETRYABLE` and `FAILED_PERMANENT` (deleted from Gmail, or no jobs after 3 reads). Only `PROCESSED` and `FAILED_PERMANENT` emails are skipped, so a scan stopped by a quota, an error or a restart resumes where it left off; saved jobs are deduplicated when an email is read again.
- `RetryPolicy`: Shared by the job board client and Gmail. At most 3 attempts. Network failures and server errors back off exponentially (1 s, 2 s, at most 8 s) or wait for `Retry-After`. A rate limit (HTTP 429) is retried only when `Retry-After` asks for 30 seconds or less; otherwise the source is not asked again in that scan. Other errors are not retried. A Greenhouse board or Lever site that fails is not asked again in the same scan.
- `ManualJobSource`: In-memory thread-safe queue supporting manual testing and user URL imports.

### Module 2: Resume Processing (`com.smartjobfinder.service.resume`)
- `ResumeParserService`: Routes file processing to `PdfBoxResumeParser` (`.pdf`) or `PoiDocxResumeParser` (`.docx`).
- `SkillDictionary`: Reads `skills-dictionary.yml` and precompiles boundary-safe regular expressions (`(?i)(?<![a-zA-Z0-9])term(?![a-zA-Z0-9])`), preventing substring false positives (e.g., "JavaScript" matching "Java").
- `SkillExtractionService`: Identifies technical skills, candidate phone, email, experience years, education, and certifications.
- `ResumeProfileService`: Persists active profile, increments version numbers upon new uploads, and manages candidate skills.

### Module 3 & 4: Resume Matching Engine (`com.smartjobfinder.service.matching`)
- `JobFreshnessEvaluator`: Validates job posting timestamps against Asia/Kolkata scan time. Rejects postings older than `MAX_JOB_AGE_HOURS` (72 by default). Only a posting date stated by the job's source counts; each date stores its source in `posted_at_source` (`EMAIL_TEXT`, `GREENHOUSE`, `LEVER`, `MANUAL`, or `UNVERIFIED` for dates older versions may have guessed). Without a stated date the job goes to manual review. The alert email's arrival time is stored separately and never used as the posting date.
- `MandatoryGatesChecker`: Evaluates non-negotiable gates:
  1. Java presence in core requirements.
  2. Genuine backend engineering role (rejects pure frontend Angular/React roles).
  3. Spring Boot / Spring requirement.
  4. Experience constraint (maximum 3.0 years requirement limit for candidate's 1.5 years experience).
  5. Job age limit (72 hours by default).
  6. Complete job description availability. A job without `DESCRIPTION_AVAILABLE` is not scored: it gets `NEEDS_MANUAL_REVIEW`, or `REJECTED` when a gate already fails on its title or age.
- `MatchScoringEngine`: Deterministic formula (0 to 100 points):
  - Technical Skill Coverage (45 pts)
  - Job Role Alignment (20 pts)
  - Experience Alignment (15 pts)
  - Responsibilities Alignment (10 pts)
  - Location Compatibility (5 pts)
  - Work Schedule (5 pts; an unstated schedule gets 0, never assumed)
- Threshold: Score >= 90.0% qualifies. Scores below 90% or failing gates are not qualified.

### Module 5 & 6: Storage & Outputs (`com.smartjobfinder.service.storage`)
- `JobStorageService`: Manages JPA entities `JobPosting` and `JobSkillMatch` in MySQL.
- `OutputFileService`: Writes the scan summary atomically (`.tmp` file with `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`) and appends to the job text and CSV files, skipping URLs already present.

### Module 7: Scheduler & Execution (`com.smartjobfinder.scheduler`)
- `JobScanScheduler`: Spring `@Scheduled` cron `0 0 8,20 * * *` configured for timezone `Asia/Kolkata`.
- `ScanExecutionService`: Controls scan lifecycle using an `AtomicBoolean` lock to prevent overlapping runs. Isolates provider errors so one failed source does not interrupt others.

### Module 8: Description Enrichment (`com.smartjobfinder.integration.enrichment`)

LinkedIn alert emails hold only a preview. The full description is looked up in sources that allow it:

```mermaid
graph TD
    GMAIL["Gmail API (read-only)\nLinkedIn alert emails"] --> PARSE["LinkedInEmailParser\ntitle, company, location,\npreview, link, email date"]
    PARSE --> ENRICH["JobEnrichmentService"]
    ENRICH --> P1["1. ManualJobDescriptionProvider\ndescription already saved or pasted"]
    ENRICH --> P2["2. GreenhouseJobDescriptionProvider\nGREENHOUSE_BOARDS"]
    ENRICH --> P3["3. LeverJobDescriptionProvider\nLEVER_SITES"]
    ENRICH -->|found| SCORE["Matching engine: scored"]
    ENRICH -->|not found| REVIEW["NEEDS_MANUAL_REVIEW\nnot scored; paste on dashboard"]
    REVIEW -->|description pasted| SCORE
    REVIEW -->|every scan| RECOVER["PendingJobRecoveryService\nretries the providers"]
    RECOVER --> SCORE
```

- `JobDescriptionProvider`: `getSource()`, `isEnabled()`, `startScan()` and `findDescription(job)`. Providers run in order; one that fails is reported and skipped, and the next still runs.
- Matching is strict. A job link naming a Greenhouse or Lever posting is matched by its ID. Otherwise the company must be the same (case, punctuation and suffixes such as "Pvt Ltd" ignored) and the title exactly the same; when several postings share the title, the location must pick one. Anything ambiguous is not a match. Board tokens are never guessed; `token=Company Name` in the settings maps a board to how LinkedIn writes the company.
- Company careers websites are not read. No general, explicitly permitted API exists for them, and robots.txt alone does not grant permission, so the earlier feed reader was removed. `DescriptionSource.COMPANY_CAREERS` is kept only as a reserved value.
- `DescriptionStatus`: `PENDING_ENRICHMENT` (not looked up yet), `DESCRIPTION_AVAILABLE` (full description stored), `PARTIAL_DESCRIPTION`, `NEEDS_MANUAL_REVIEW` (no source has it) and `SOURCE_UNAVAILABLE` (a source has the posting but no usable description).
- `PendingJobRecoveryService`: after each scan, retries every stored job without a full description, except rejected ones, and scores it again when a description is found. It also saves descriptions pasted on the dashboard (`POST /api/jobs/{id}/description`). Jobs are updated in place, never deleted or duplicated.
- Scan reports list Gmail emails read, jobs discovered, descriptions found through Greenhouse and Lever, recovered jobs, jobs waiting for a description, qualified jobs, duplicates skipped and source errors.

