# Smart Job Finder

**Automated personal job discovery, resume matching and tracking, built with Spring Boot.**

![Java 17](https://img.shields.io/badge/Java-17-orange)
![Spring Boot 3.5](https://img.shields.io/badge/Spring%20Boot-3.5.16-6DB33F)
![MySQL 8](https://img.shields.io/badge/MySQL-8-4479A1)
![Flyway](https://img.shields.io/badge/Flyway-V1%E2%80%93V10-CC0200)
![Tests](https://img.shields.io/badge/tests-203%20passing-brightgreen)
![Platform](https://img.shields.io/badge/platform-Windows-0078D6)

Smart Job Finder reads your LinkedIn job alert emails through the official Gmail API. It then finds each job's full description on the company's public job board and scores every job against your resume with a transparent rule-based engine. The jobs worth applying to are saved to a database, a dashboard and plain text files.

It is built for one candidate on one Windows PC. The defaults target Java backend and full stack roles for a developer with about 1.5 years of experience, and all of it can be configured.

> The app **finds and sorts jobs. You still apply yourself.**

---

## Contents

- [Features](#features)
- [How it works](#how-it-works)
- [Responsible data access](#responsible-data-access)
- [Matching engine](#matching-engine)
- [Tech stack](#tech-stack)
- [Getting started](#getting-started)
- [Configuration](#configuration)
- [Everyday use](#everyday-use)
- [REST API](#rest-api)
- [Output files](#output-files)
- [Database and migrations](#database-and-migrations)
- [Reliability](#reliability)
- [Testing](#testing)
- [Project structure](#project-structure)
- [Documentation](#documentation)
- [Security and privacy](#security-and-privacy)
- [Limitations](#limitations)
- [License](#license)

---

## Features

| Area | What it does |
|---|---|
| **Gmail ingestion** | Reads LinkedIn job alert emails with the read-only Gmail scope (`gmail.readonly`). It is paced to stay under Gmail's quota and keeps a checkpoint per email, so an interrupted scan continues where it stopped |
| **Alert email parser** | Extracts title, company, location and link from each job card with Jsoup, and ignores emails that aren't job alerts |
| **Company job boards** | Reads public job postings from Greenhouse and Lever boards you list. Optionally uses SmartRecruiters' public Posting API too |
| **Description enrichment** | Finds the full description of a LinkedIn alert job on the same company's public board. If no board has it, the job waits for you to paste the description on the dashboard |
| **Resume parsing** | Offline text extraction from **PDF** (Apache PDFBox 3) and **DOCX** (Apache POI 5), with a configurable skill dictionary of synonyms |
| **Rule-based matching** | Six mandatory gates, then a weighted score out of 100 with a written explanation of every point |
| **Results** | Qualified jobs (90% and above) and near misses (75–89%) are written to text files laid out for Windows Notepad. A CSV of every scanned job is kept as well |
| **Dashboard** | A Thymeleaf web dashboard with metric cards, filters, score breakdowns, last scan status, resume upload, **Run Scan Now** and a form to paste a missing description |
| **Alerts** | Optional Telegram messages for new matches and failed scans |
| **Scheduling** | Scans at 8 AM and 8 PM India time. A catch-up scan runs at startup if the PC was off |
| **Windows automation** | `start.bat`, `stop.bat` and `run-scan.bat` work without an IDE, and Task Scheduler can start the app at login |
| **Safe maintenance** | A migration test on a throwaway copy of the MySQL database, email reprocessing that does a dry run by default, and read-only diagnostic SQL |

---

## How it works

```mermaid
flowchart TD
    A["LinkedIn job alert emails"] -->|"Gmail API, read-only"| B["Alert email parser"]
    C["Greenhouse and Lever boards"] --> D
    M["Job added by hand"] --> D
    B --> D["Duplicate check"]
    D --> E["Description enrichment<br/>stored, Greenhouse, Lever, SmartRecruiters"]
    R["Resume, PDF or DOCX"] --> P["Resume parser and skill dictionary"]
    E --> F["Mandatory gates"]
    F --> G["Scoring engine, 0 to 100"]
    P --> G
    G --> H[("MySQL")]
    G --> I["Output text files and CSV"]
    G --> J["Telegram alert"]
    H --> K["Dashboard and REST API"]
```

1. **Discover.** Each scan lists the LinkedIn alert emails in Gmail, skips the ones already processed, and parses the rest. Jobs from your Greenhouse and Lever boards are added too.
2. **Remove duplicates.** A job is a duplicate when any of these match:
   - its source and job ID
   - its normalized URL, looked up by SHA-256 hash and confirmed against the complete URL
   - its company, title and location
3. **Enrich.** A job without a full description is looked up in this order:
   - a description already stored or pasted by you
   - Greenhouse
   - Lever
   - SmartRecruiters

   A board's job is used only when the match is certain: the same posting ID, or the same company with exactly the same title. Anything ambiguous is left for you.
4. **Check and score.** The mandatory gates run first. Jobs that pass are scored against your active resume profile.
5. **Store and report.** Every result goes to MySQL with its score breakdown, then to the output files. A Telegram message is sent for new matches.

---

## Responsible data access

These rules are enforced in code and covered by tests:

- **LinkedIn is never contacted.** All job board traffic goes through `GuardedJobBoardHttpClient`, which refuses `linkedin.com`, `lnkd.in` and `licdn.com`, including through redirects. The app has no scraping, no LinkedIn login, no cookies, no proxies and no CAPTCHA workarounds.
- **Gmail access is read-only** and uses Google's official OAuth 2.0 sign-in, so the app never sees your password.
- **Only public, documented APIs** are used: Greenhouse Job Board API, Lever Postings API and SmartRecruiters Posting API, all without credentials. Retries are bounded with exponential back-off. A rate limit (HTTP 429) is retried only when the server asks for a short wait.
- **No guessing.** Board names are never guessed, and a description is attached only when the match is unambiguous.
- **Local only.** The app has no login, so it listens on `127.0.0.1` by default and can't be reached from your network.

---

## Matching engine

### Mandatory gates

A job must pass every gate before it is scored.

| # | Gate | When it fails |
|---|---|---|
| 1 | Full description available | `NEEDS_MANUAL_REVIEW`. A job is never scored from the short email preview alone |
| 2 | Freshness: posted within `MAX_JOB_AGE_HOURS` (72 by default, Asia/Kolkata) | `REJECTED` when older. Only a posting date stated by the job's source counts; without one, `NEEDS_MANUAL_REVIEW` |
| 3 | Core Java relevance | `REJECTED` |
| 4 | Backend substance (not a purely frontend role) | `REJECTED` |
| 5 | Spring or Spring Boot required | `REJECTED` |
| 6 | Experience: minimum required is at most 3 years | `REJECTED`, for example "5+ years" |

### Score weights

| Factor | Points |
|---|---|
| Technical skill coverage | 45 |
| Job role alignment | 20 |
| Experience alignment | 15 |
| Responsibilities alignment | 10 |
| Location compatibility | 5 |
| Work schedule compatibility | 5 |
| **Total** | **100** |

The weights are set in `application.yml` under `jobfinder.matching.weights`. Each job stores its matched and missing skills and a written explanation, shown on the dashboard.

### Result statuses

| Status | Meaning |
|---|---|
| `QUALIFIED` | Passed all gates and scored 90 or more (`MINIMUM_MATCH_SCORE`) |
| `NEAR_MISS` | Scored 75 to 89 (`NEAR_MISS_SCORE`) |
| `NOT_QUALIFIED` | Lower score, or the job is outside India |
| `NEEDS_MANUAL_REVIEW` | Not enough information to score, usually a missing description |
| `REJECTED` | Failed a mandatory gate |

---

## Tech stack

| Layer | Technology |
|---|---|
| Language and runtime | Java 17 |
| Framework | Spring Boot 3.5.16: Web, Data JPA, Validation, Scheduling, Thymeleaf |
| Database | MySQL 8 with Hibernate 6 (`ddl-auto: validate`) |
| Migrations | Flyway (SQL migrations V1–V10 and one Java migration) |
| Email | Google API Client, Gmail API v1, Google OAuth client |
| Parsing | Jsoup 1.23 (HTML), Apache PDFBox 3.0 (PDF), Apache POI 5.5 (DOCX), OpenCSV 5.12 |
| Tests | JUnit 5, Mockito, AssertJ, Spring Boot Test, H2 in MySQL mode |
| Operations | Windows batch and PowerShell scripts, Windows Task Scheduler |

---

## Getting started

New to the project? **[SETUP_GUIDE.md](SETUP_GUIDE.md)** walks through every step, with test cases and troubleshooting. The short version follows.

### Prerequisites

- Java 17 or newer
- MySQL 8, running locally
- Maven 3.9 or newer, to build from source
- A Gmail account that receives LinkedIn job alerts, and a Google Cloud project with the Gmail API enabled
- Windows 10 or 11 for the scripts. The app itself is plain Spring Boot, so `java -jar` works anywhere

### 1. Clone and build

```cmd
git clone https://github.com/<your-username>/smart-job-finder.git
cd smart-job-finder
mvn clean verify
```

This runs all tests against an in-memory H2 database and builds `target\smart-job-finder-1.0.0.jar`. No MySQL, Gmail or network job board is needed for the tests.

### 2. Create your settings file

```cmd
copy .env.example .env
```

Edit `.env` and set at least your MySQL password:

```properties
DB_PASSWORD=your_mysql_password
GREENHOUSE_BOARDS=company1,company2
LEVER_SITES=company3=Company Three Ltd
```

The database `smart_job_finder` is created on first start, and Flyway builds the schema. `.env` is git-ignored; never commit it.

### 3. Connect Gmail

1. In Google Cloud Console, enable the **Gmail API**.
2. Configure the consent screen with the scope `https://www.googleapis.com/auth/gmail.readonly`, and add yourself as a test user.
3. Create an **OAuth client ID** of type **Desktop app**, download it, and save it as `credentials\credentials.json`.

Details, including how to avoid Google's 7-day token expiry, are in [docs/GMAIL_OAUTH_SETUP.md](docs/GMAIL_OAUTH_SETUP.md) and Part 7 of the setup guide.

### 4. Start the app and sign in once

```cmd
start.bat
curl -X POST http://localhost:8080/api/gmail/authorize
```

The second command opens Google's sign-in page in your browser. Approve read-only access, and the token is saved in `credentials\tokens\`.

### 5. Upload your resume and scan

Open **http://localhost:8080/dashboard**, upload your resume (`.pdf` or `.docx`), then click **Run Scan Now** or run:

```cmd
run-scan.bat
```

Matches appear on the dashboard and in `output\matched_jobs.txt`.

---

## Configuration

All settings are read from `.env`, or from environment variables, and fall back to the defaults in `src/main/resources/application.yml`. [.env.example](.env.example) documents every key.

| Key | Default | Purpose |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | local `smart_job_finder`, `root` | MySQL connection |
| `PORT` | `8080` | Web port |
| `SERVER_ADDRESS` | `127.0.0.1` | Listen address. Keep it local: the app has no login |
| `SCHEDULE_ENABLED`, `SCHEDULE_CRON`, `SCHEDULE_TIMEZONE` | `true`, `0 0 8,20 * * *`, `Asia/Kolkata` | Scheduled scans |
| `SCHEDULE_CATCH_UP_HOURS` | `12` | Scan at startup if the last good scan is older than this. `0` turns it off |
| `MINIMUM_MATCH_SCORE` | `90` | Score needed for `QUALIFIED` |
| `NEAR_MISS_SCORE` | `75` | Lowest score listed as a near miss |
| `MAX_JOB_AGE_HOURS` | `72` | Oldest job considered |
| `GREENHOUSE_BOARDS` | empty | Greenhouse board names, comma separated, optionally `board=Company Name` |
| `LEVER_SITES` | empty | Lever site names, same format |
| `SMARTRECRUITERS_COMPANIES` | empty | SmartRecruiters company IDs. Empty means off |
| `TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID` | empty | Optional Telegram alerts |
| `GMAIL_MIN_INTERVAL_MS`, `GMAIL_MAX_MESSAGES_PER_MINUTE`, `GMAIL_QUOTA_COOLDOWN_SECONDS` | `1200`, `50`, `60` | Gmail pacing and quota back-off |
| `GMAIL_CREDENTIALS_PATH`, `GMAIL_TOKENS_DIR` | `./credentials/...` | OAuth client file and saved token |

**Candidate profile.** Target roles, core technologies, preferred locations and years of experience are set under `jobfinder.candidate` in `application.yml`. Skill synonyms are in `src/main/resources/skills-dictionary.yml`.

---

## Everyday use

| Script | What it does |
|---|---|
| `start.bat` | Starts the app in the background and waits until it is ready. It refuses to start while a copy from another folder is running, because both would share the database |
| `stop.bat` | Stops this folder's app, and only this app |
| `run-scan.bat` | Runs a scan now and prints its summary |
| `test-migration.bat` | Copies your MySQL database into a throwaway database, starts the new jar against the copy with scans off, checks that no job or email record changed, then deletes the copy. Run it before upgrading |
| `reprocess-emails.bat` | Re-reads already processed alert emails with the current parser and corrects stored titles, companies and locations. Dry run by default; applying needs `-Apply -Confirm I-HAVE-A-BACKUP` |
| `make-clean-zip.bat` | Builds a shareable source zip without build output, logs, personal data, credentials or archives |
| `live-scan-investigation.sql` | Read-only diagnostic queries (`SELECT` only) with masked Gmail message IDs |

To start the app automatically at login, see [docs/WINDOWS_SCHEDULER_SETUP.md](docs/WINDOWS_SCHEDULER_SETUP.md).

---

## REST API

All endpoints are served on `http://localhost:8080`.

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/health` | App status, current scan ID and last scan status |
| `POST` | `/api/scan/run` | Start a scan now |
| `GET` | `/api/scan/history` | Past scans |
| `POST` | `/api/gmail/authorize` | Run the one-time Gmail sign-in |
| `POST` | `/api/resume/upload` | Upload a resume (`multipart/form-data`, field `file`) |
| `GET` | `/api/resume/profile` | The active resume profile and skills |
| `GET` | `/api/jobs` | All jobs |
| `GET` | `/api/jobs/{id}` | One job |
| `GET` | `/api/jobs/matched` | Qualified jobs |
| `GET` | `/api/jobs/near-miss` | Near misses |
| `GET` | `/api/jobs/manual-review` | Jobs that need your review |
| `GET` | `/api/jobs/awaiting-description` | Jobs still missing a full description |
| `POST` | `/api/jobs/{id}/description` | Save a pasted description and score the job again |
| `POST` | `/api/jobs/recover` | Try the description sources again for every job without one |
| `POST` | `/api/jobs/manual` | Add a job by hand (JSON: title, company, location, description, url) |
| `GET` | `/api/config` | Non-secret settings |
| `POST` | `/api/admin/reprocess-emails` | Email reprocessing (`mode=dry-run` or `mode=apply&confirm=I-HAVE-A-BACKUP`) |
| `GET` | `/api/admin/extraction-quality` | Counts of stored LinkedIn jobs with missing or merged fields |

Example:

```bash
curl -X POST -F "file=@my_resume.pdf" http://localhost:8080/api/resume/upload
curl http://localhost:8080/api/jobs/matched
```

More detail is in [docs/USER_GUIDE.md](docs/USER_GUIDE.md).

---

## Output files

All files are written to `output\`, which is git-ignored.

| File | Contents |
|---|---|
| `matched_jobs.txt` | Qualified jobs with a full description: score, key skills, explanation and link |
| `near_miss_jobs.txt` | Jobs scoring 75–89% |
| `manual_review_jobs.txt` | Jobs that need your review, usually because the description is missing |
| `all_scanned_jobs.csv` | Every scanned job and its result |
| `scan_summary.txt` | The latest scan's counts and status, written atomically |

The job text files are laid out for Windows Notepad and kept synchronized with the database: stale manual-review entries are removed when a job's status changes, qualified jobs are preserved without duplicates, and `all_scanned_jobs.csv` is read and updated atomically via OpenCSV.

---

## Database and migrations

Hibernate validates the schema against the entities. All schema changes go through Flyway:

| Version | Change |
|---|---|
| V1 | Initial schema: resume profiles and skills, job postings, skill matches, scan runs, processed emails, job sources |
| V2 | Near miss count on scan runs |
| V3 | Retry emails that previously gave no jobs |
| V4 | Description enrichment status and source |
| V5 | Source of the posting date |
| V6 | Gmail message checkpoints |
| V7 | Long URLs stored as `TEXT` with a SHA-256 hash index |
| V7.1 | Java migration that backfills the URL hashes |
| V8 | Audit table for corrected job fields |
| V9 | Description provenance: where each description came from, and when |
| V10 | Scan heartbeat, for detecting interrupted scans |

Table-by-table details are in [docs/DATABASE_DESIGN.md](docs/DATABASE_DESIGN.md).

---

## Reliability

- **Gmail quota safety:**
  - A rate limiter keeps reads under Gmail's per-user quota.
  - After a quota error the app stops asking Gmail for a cooldown period.
  - Each email moves through checkpoint states: `DISCOVERED`, then `FETCHED`, then `PROCESSED`, or `FAILED_RETRYABLE`, `FAILED_PERMANENT` or `IGNORED_NON_JOB_ALERT`.
- **One scan at a time:** an in-memory lock prevents overlapping scans.
- **Interrupted scans are repaired:**
  - A running scan writes a heartbeat every 60 seconds.
  - At startup and before new scans, conditional updates mark scans with no heartbeat for over 5 minutes (`STALE_SCAN_TIMEOUT_MINUTES`) as `INTERRUPTED`. Active scans are never touched.
- **Failures are recorded:** even JVM errors such as `OutOfMemoryError` are saved as `FAILED` before being rethrown. The scan lock is always released.
- **Byte-safe notes:** scan notes are cut by UTF-8 byte length, with headroom below MySQL's `TEXT` limit, and never split a character.
- **Long URLs:** URLs are stored complete, with a hash index for fast duplicate checks.
- **Catch-up scans:** if a scheduled scan was missed while the PC was off, it runs at the next start.
- **Corrections are audited:** fields corrected by reprocessing are recorded in an audit table.

---

## Testing

```cmd
mvn clean verify
```

There are **203 tests in 36 test classes**. They run on H2 in MySQL mode, with mocked Gmail and fake job boards, so they need no credentials, MySQL or network access. They never read your `.env`.

| Area | Examples |
|---|---|
| Parsing | LinkedIn alert email fixtures, card line extraction, PDF and DOCX resumes, experience requirements |
| Matching | Every mandatory gate, score weights, explanations, freshness rules |
| Enrichment | Greenhouse, Lever and SmartRecruiters providers. A safety test checks that LinkedIn is never contacted |
| Gmail | Rate limiting, quota errors, checkpoints, reprocessing |
| Storage | Duplicate detection, 8,000-character URLs, output file formats |
| Scans | Heartbeat, stale scan repair at startup, JVM errors, multibyte notes |
| Migrations | Fresh install and upgrades from older schema versions |

To test migrations against **real MySQL** before upgrading an existing install, run `test-migration.bat`. It works on a throwaway copy and never changes your real database.

GitHub Actions runs the same build on every push to `main` and on every pull request: [.github/workflows/build.yml](.github/workflows/build.yml).

---

## Project structure

```
smart-job-finder/
├── src/main/java/com/smartjobfinder/
│   ├── config/                  # JobFinderProperties, SchedulerConfig
│   ├── controller/              # ApiController, AdminController, DashboardController
│   ├── dto/                     # Request and result objects
│   ├── entity/                  # JobPosting, ResumeProfile, ScanRun, ProcessedEmail, JobCorrectionAudit, ...
│   ├── enums/                   # MatchStatus, DescriptionStatus, GmailMessageStatus, ScanStatus, ...
│   ├── exception/               # Application exceptions
│   ├── integration/
│   │   ├── enrichment/          # JobDescriptionProvider chain: manual, Greenhouse, Lever, SmartRecruiters
│   │   ├── gmail/               # GmailClientService, GmailRateLimiter, LinkedInEmailParser, JobCardLines
│   │   ├── greenhouse/          # GreenhouseJobSource
│   │   ├── http/                # GuardedJobBoardHttpClient, RetryPolicy
│   │   ├── lever/               # LeverJobSource
│   │   └── manual/              # ManualJobSource
│   ├── repository/              # Spring Data JPA repositories
│   ├── scheduler/               # JobScanScheduler and catch-up scan
│   ├── service/
│   │   ├── job/                 # ScanExecutionService, StaleScanRecoveryService, ScanRunNotes, deduplication, reprocessing
│   │   ├── matching/            # MandatoryGatesChecker, MatchScoringEngine, explanations, freshness
│   │   ├── notification/        # TelegramNotifier
│   │   ├── resume/              # PDF and DOCX parsers, SkillDictionary, profiles
│   │   └── storage/             # JobStorageService, OutputFileService
│   └── util/                    # URL normalization, HTML text, experience parsing, job sections
├── src/main/java/db/migration/  # V7_1 Java migration
├── src/main/resources/
│   ├── application.yml          # Settings and defaults
│   ├── skills-dictionary.yml    # Skill taxonomy and synonyms
│   ├── logback-spring.xml       # Log files
│   ├── db/migration/            # Flyway SQL migrations V1–V10
│   └── templates/dashboard.html # Thymeleaf dashboard
├── src/test/                    # Unit and integration tests, email fixtures
├── docs/                        # Architecture, database, setup and user guides
├── .github/workflows/build.yml  # CI: mvn clean verify on Windows
├── *.bat, *.ps1                 # Windows scripts (see Everyday use)
├── .env.example                 # Settings template (copy to .env)
├── SETUP_GUIDE.md               # Complete step-by-step setup
└── pom.xml
```

These folders are created at runtime and git-ignored:
- `credentials/`
- `data/`
- `output/`
- `logs/`
- `target/`

---

## Documentation

| Document | Contents |
|---|---|
| [SETUP_GUIDE.md](SETUP_GUIDE.md) | Complete setup, test cases and troubleshooting |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | System design and module diagram |
| [docs/DATABASE_DESIGN.md](docs/DATABASE_DESIGN.md) | Entity-relationship diagram and tables |
| [docs/GMAIL_OAUTH_SETUP.md](docs/GMAIL_OAUTH_SETUP.md) | Google Cloud and OAuth setup |
| [docs/LINKEDIN_ALERT_SETUP.md](docs/LINKEDIN_ALERT_SETUP.md) | Creating LinkedIn job alerts |
| [docs/WINDOWS_SCHEDULER_SETUP.md](docs/WINDOWS_SCHEDULER_SETUP.md) | Starting the app at login |
| [docs/USER_GUIDE.md](docs/USER_GUIDE.md) | Daily use and API reference |
| [docs/ATS_PROVIDER_FEASIBILITY.md](docs/ATS_PROVIDER_FEASIBILITY.md), [docs/ATS_REMAINING_COMPANIES.md](docs/ATS_REMAINING_COMPANIES.md) | Which applicant tracking systems can be supported, and how |
| [PLAN.md](PLAN.md), [TASKS.md](TASKS.md) | Original specification and phase checklist |

The engineering reports record the root cause, fix and test evidence of each production issue:
- [Gmail quota](GMAIL_QUOTA_FIX_REPORT.md)
- [URL storage](URL_STORAGE_FIX_REPORT.md)
- [Email parser](PARSER_ROOT_CAUSE_REPORT.md)
- [Live scan investigation](LIVE_SCAN_INVESTIGATION.md)
- [SmartRecruiters review](SMARTRECRUITERS_FINAL_REVIEW.md)
- [Scan recovery](SCAN_RECOVERY_FIX_REPORT.md)
- [Deployment audit](FINAL_DEPLOYMENT_AUDIT.md)

---

## Security and privacy

- **Never commit** `.env`, `credentials/`, `data/` (your resume), `output/` (your job results), `logs/` or database backups. [.gitignore](.gitignore) excludes all of them, and archives as well.
- **OAuth tokens** stay in `credentials/tokens/` on your PC. Logs don't print credentials or tokens, and diagnostics mask Gmail message IDs.
- **Network access:** keep `SERVER_ADDRESS=127.0.0.1`. The API has no authentication and returns resume details, including your email and phone number.
- **Sharing code:** use `make-clean-zip.bat`, which leaves out private files.

If you find a security problem, please open an issue without including any personal data.

---

## Limitations

- LinkedIn job pages are never fetched. LinkedIn alert jobs whose company isn't on a supported public board need their description pasted by hand before they can be scored.
- Workday, Oracle and similar applicant tracking systems aren't supported, because they don't offer a suitable public API. See [docs/ATS_PROVIDER_FEASIBILITY.md](docs/ATS_PROVIDER_FEASIBILITY.md).
- Scans run only while the app is running. A missed scan is caught up at the next start.
- The app is designed for a single user on one PC, and has no login.
- Gmail OAuth apps in Google's **Testing** mode lose their token after 7 days, unless the app is published.

---

## License

No license has been chosen yet, so all rights are reserved by the author. To let others use the code, add a `LICENSE` file, for example MIT or Apache-2.0.

---

*Smart Job Finder is a personal project. It is not affiliated with or endorsed by LinkedIn, Google, Greenhouse, Lever or SmartRecruiters. All trademarks belong to their owners.*
