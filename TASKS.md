# SMART JOB FINDER — IMPLEMENTATION TASKS

## Phase 1: Project Foundation
- [x] 1.1 Create Maven `pom.xml` with Spring Boot 3.4.x, Java 17, Spring Web, Data JPA, Flyway, PDFBox, POI, Google API Client, MySQL, H2, Validation.
- [x] 1.2 Setup project directory structure (`src/main/java`, `src/main/resources`, `src/test/java`, `output`, `data/resume`, `logs`, `docs`).
- [x] 1.3 Configure `application.yml` with environment-driven properties, scheduling, candidate preferences, matching thresholds, and file paths.
- [x] 1.4 Create Flyway schema migration `V1__init_schema.sql` for all 7 database tables with foreign keys and indexes.
- [x] 1.5 Implement domain entities (`JobPosting`, `ResumeProfile`, `ResumeSkill`, `JobSkillMatch`, `ScanRun`, `ProcessedEmail`, `JobSourceRecord`) and JPA repositories.
- [x] 1.6 Implement main Spring Boot application class `SmartJobFinderApplication`.
- [x] 1.7 Verify Maven build and initial application context startup with tests.

## Phase 2: Resume Processing
- [ ] 2.1 Implement `ResumeParserService` interface and supporting implementations:
  - `PdfBoxResumeParser` (extracts text from PDF documents)
  - `PoiDocxResumeParser` (extracts text from DOCX documents)
- [ ] 2.2 Create configurable skills taxonomy (`skills-dictionary.yml` or JSON) mapping canonical skills, categories, weights, and synonyms.
- [ ] 2.3 Implement `SkillExtractionService` to discover technical skills, experience years, education, and contact metadata from raw text.
- [ ] 2.4 Implement `ResumeProfileService` to persist parsed profiles and provide CRUD operations for skill verification.
- [ ] 2.5 Write automated tests for PDF/DOCX parsing, empty files, corrupt files, and skill extraction accuracy.

## Phase 3: Job Ingestion & Normalization
- [ ] 3.1 Define `JobSourceProvider` interface and canonical `DiscoveredJobDto`.
- [ ] 3.2 Implement `LinkedInEmailJobSource` with Gmail API v1 OAuth 2.0 client, parsing email bodies for job links, titles, companies, locations.
- [ ] 3.3 Implement `GreenhouseJobSource` adapter for public company career boards.
- [ ] 3.4 Implement `LeverJobSource` adapter for public Lever job postings.
- [ ] 3.5 Implement `ManualJobSource` for user-provided URLs and job descriptions.
- [ ] 3.6 Implement `JobDeduplicationService` with 3-tier duplicate detection (source+externalId, normalized URL, company+title+location).
- [ ] 3.7 Implement `ProcessedEmailRepository` tracking to avoid duplicate email reads.
- [ ] 3.8 Write unit and integration tests for all job source providers using mock payloads.

## Phase 4: Resume Matching Engine
- [ ] 4.1 Implement `JobFreshnessEvaluator` checking <= 24 hours against Asia/Kolkata scan time.
- [ ] 4.2 Implement `MandatoryGatesChecker`:
  - Core Java presence check
  - Backend role verification (reject pure frontend/Angular/React roles)
  - Spring Boot / Spring backend requirement check
  - Experience constraint (<= 3 years limit)
  - Complete job description availability
- [ ] 4.3 Implement deterministic scoring engine (0 to 100):
  - Technical Skill Coverage (45 pts)
  - Job Role Alignment (20 pts)
  - Experience Alignment (15 pts)
  - Responsibilities Alignment (10 pts)
  - Location Compatibility (5 pts)
  - Work Schedule (5 pts)
- [ ] 4.4 Implement `MatchExplanationGenerator` producing transparent matched/missing breakdown and gate status.
- [ ] 4.5 Classify matches into `QUALIFIED` (>=90%), `NOT_QUALIFIED` (<90%), `NEEDS_MANUAL_REVIEW`, or `REJECTED`.
- [ ] 4.6 Write comprehensive unit tests covering edge cases, scoring boundaries (89% vs 90%), role filtering, and freshness.

## Phase 5: Storage & Output File Generation
- [ ] 5.1 Implement `JobStorageService` to persist `JobPosting` and `JobSkillMatch` records in MySQL/JPA.
- [ ] 5.2 Implement atomic file generator for `output/matched_jobs.txt` matching the exact specified layout.
- [ ] 5.3 Implement generator for `output/manual_review_jobs.txt` for jobs missing full details.
- [ ] 5.4 Implement CSV exporter for `output/all_scanned_jobs.csv` with standard RFC-4180 escaping.
- [ ] 5.5 Implement `output/scan_summary.txt` writer summarizing scan metrics.
- [ ] 5.6 Verify duplicate URL prevention and preservation of previously matched entries.
- [ ] 5.7 Write unit tests for atomic file writes, formatting, and record preservation.

## Phase 6: Automatic Scheduler
- [ ] 6.1 Implement `JobScanScheduler` with `@Scheduled(cron = "${jobfinder.schedule.cron}", zone = "${jobfinder.schedule.timezone}")`.
- [ ] 6.2 Implement `ScanExecutionService` orchestrating ingestion -> deduplication -> matching -> storage -> output update.
- [ ] 6.3 Implement scan concurrency lock (`ReentrantLock` / `AtomicBoolean`) to prevent overlap.
- [ ] 6.4 Implement failure isolation (one failing source doesn't block remaining sources).
- [ ] 6.5 Record `ScanRun` history with metrics (found, matched, review, rejected, execution time, errors).
- [ ] 6.6 Write unit tests verifying schedule configuration and concurrency controls.

## Phase 7: REST APIs & Dashboard
- [ ] 7.1 Implement REST API endpoints:
  - `GET /api/health`
  - `POST /api/scan/run`
  - `GET /api/scan/history`
  - `GET /api/jobs`
  - `GET /api/jobs/matched`
  - `GET /api/jobs/manual-review`
  - `GET /api/jobs/{id}`
  - `POST /api/resume/upload`
  - `GET /api/resume/profile`
  - `GET /api/config`
- [ ] 7.2 Implement Thymeleaf web dashboard with summary cards, job table, filters (score, status, location), and manual scan button.
- [ ] 7.3 Write controller integration tests using `MockMvc`.

## Phase 8: Windows Automation & Documentation
- [ ] 8.1 Create `start.bat`, `stop.bat`, and `run-scan.bat` scripts for Windows.
- [ ] 8.2 Create `.env.example` with clear placeholders for credentials.
- [ ] 8.3 Write comprehensive documentation:
  - `docs/ARCHITECTURE.md`
  - `docs/DATABASE_DESIGN.md`
  - `docs/LINKEDIN_ALERT_SETUP.md`
  - `docs/GMAIL_OAUTH_SETUP.md`
  - `docs/WINDOWS_SCHEDULER_SETUP.md`
  - `docs/USER_GUIDE.md`
  - Root `README.md`
- [ ] 8.4 Perform end-to-end verification and Maven test suite run.

