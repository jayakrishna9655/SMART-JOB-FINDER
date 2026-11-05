# SMART JOB FINDER — SOFTWARE ARCHITECTURE & IMPLEMENTATION PLAN

## 1. Executive Summary & Objective

**Smart Job Finder** is an automated, personal Java-based job discovery, resume matching, and notification application designed for a candidate with ~1.5 years of experience targeting Java Backend and Java Full Stack roles. The system automatically ingests LinkedIn job alert emails (via secure Gmail API OAuth 2.0 read-only access), processes uploaded resumes (PDF/DOCX), performs deterministic and explainable multi-factor scoring against job descriptions, applies strict freshness checks (within 24 hours), filters candidates against mandatory qualification gates, and saves high-scoring jobs (>= 90%) into structured output files (`matched_jobs.txt`, `manual_review_jobs.txt`, `all_scanned_jobs.csv`) and MySQL database storage.

---

## 2. System Architecture Diagram

```mermaid
flowchart TD
    subgraph Sources["Job Ingestion Sources (Module 1)"]
        Gmail["LinkedIn Job Alert Emails\n(Gmail OAuth 2.0 Read-Only)"]
        GH["Public Greenhouse API\n(Authorized ATS)"]
        Lever["Public Lever API\n(Authorized ATS)"]
        Manual["Manual Job Import\n(URL & Raw Description)"]
    end

    subgraph Ingestion["Ingestion Engine"]
        JSP["JobSourceProvider (Interface)"]
        Gmail --> JSP
        GH --> JSP
        Lever --> JSP
        Manual --> JSP
        DupFilter["Duplicate & Freshness Filter\n(Max age: 24h, Normalized URL/ID)"]
        JSP --> DupFilter
    end

    subgraph Resume["Resume Processing (Module 2)"]
        Upload["Resume Upload\n(PDF / DOCX)"]
        PDFBox["Apache PDFBox\n(PDF Parser)"]
        POI["Apache POI\n(DOCX Parser)"]
        SkillsDict["Configurable Skills Dictionary\n(Synonyms, Weights, Categories)"]
        ProfileSvc["ResumeProfileService\n(Structured Candidate Profile)"]
        Upload --> PDFBox
        Upload --> POI
        PDFBox --> ProfileSvc
        POI --> ProfileSvc
        SkillsDict --> ProfileSvc
    end

    subgraph MatchingEngine["Resume Matching Engine (Module 4)"]
        Gates{"Mandatory Gates Check\n1. Java Core Skill\n2. Backend Role Focus\n3. Spring Boot/Spring Req\n4. Experience <= 3 yrs\n5. Freshness <= 24h\n6. Full Description Available"}
        Scoring["Deterministic Scoring (0-100)\n- Skills Coverage: 45 pts\n- Role Alignment: 20 pts\n- Experience Alignment: 15 pts\n- Responsibilities: 10 pts\n- Location Compatibility: 5 pts\n- Work Schedule: 5 pts"]
        ScoreEval{"Score >= 90%?"}
        
        DupFilter --> Gates
        ProfileSvc --> Gates
        Gates -- Passed --> Scoring
        Scoring --> ScoreEval
    end

    subgraph Storage["Storage & Persistence (Module 5 & 6)"]
        MySQL[("MySQL 8 / Flyway Migrations\n- job_postings\n- resume_profiles\n- resume_skills\n- job_skill_matches\n- scan_runs\n- processed_emails\n- job_sources")]
        OutputWriter["Atomic Output File Writer"]
        MatchedTxt["output/matched_jobs.txt\n(Score >= 90% & Gates Passed)"]
        ReviewTxt["output/manual_review_jobs.txt\n(Needs Manual Review)"]
        CsvAll["output/all_scanned_jobs.csv\n(All Scanned Records)"]
        SummaryTxt["output/scan_summary.txt\n(Scan Statistics & Run Status)"]

        ScoreEval -- "Yes (Qualified)" --> MatchedTxt
        ScoreEval -- "No (< 90%)" --> CsvAll
        Gates -- "Missing Info" --> ReviewTxt
        Gates -- "Failed Gate" --> CsvAll

        ScoreEval --> MySQL
        Gates --> MySQL
        OutputWriter --> MatchedTxt
        OutputWriter --> ReviewTxt
        OutputWriter --> CsvAll
        OutputWriter --> SummaryTxt
    end

    subgraph Execution["Execution & Interfaces (Module 7, 11, 12, 14)"]
        Scheduler["Spring Scheduler\n(Every 12h: 08:00 & 20:00 IST)"]
        REST["REST API Controllers\n(/api/jobs, /api/scan, /api/resume)"]
        Dashboard["Thymeleaf Web Dashboard\n(Job monitoring & filters)"]
        WinBat["Windows Automation\n(start.bat, stop.bat, run-scan.bat)"]

        Scheduler --> Ingestion
        REST --> Ingestion
        REST --> Resume
        Dashboard --> REST
        WinBat --> Execution
    end
```

---

## 3. Technology Stack & Specifications

| Component | Technology | Rationale / Specification |
|---|---|---|
| Language & Runtime | Java 17 LTS | Oracle JDK 17 LTS installed in `C:\Program Files\Java\jdk-17` |
| Framework | Spring Boot 3.3.5 / 3.4.x | Modern stable Spring Boot with Spring Web, Data JPA, Validation, Scheduler |
| Build Tool | Apache Maven 3.9.11 | Installed in `C:\Program Files\Apache\Maven\apache-maven-3.9.11-bin` |
| Database | MySQL 8.x + H2 Database | Flyway migrations with MySQL dialect; H2 in MySQL mode for automated testing |
| Schema Migration | Flyway | Versioned migrations (`V1__initial_schema.sql`, etc.) |
| Resume Parsing | Apache PDFBox 3.x, Apache POI 5.x | Native, offline PDF & DOCX text extraction without external AI dependencies |
| Email Integration | Google API Client & Gmail API v1 | Read-only OAuth 2.0 (`https://www.googleapis.com/auth/gmail.readonly`) |
| Template Engine | Thymeleaf | Lightweight, server-rendered dashboard for local job review |
| Output Formats | UTF-8 Plain Text, RFC 4180 CSV | Notepad-friendly atomic file writing |
| Scheduling | Spring `@Scheduled` + Concurrency Lock | Cron `0 0 8,20 * * *` with Asia/Kolkata timezone and `ReentrantLock` |
| Testing | JUnit 5, Mockito, AssertJ, Spring Boot Test | Complete unit, integration, and mock-based tests |

---

## 4. Architectural Modules

### Module 1: Job Discovery (`com.smartjobfinder.integration`)
- `JobSourceProvider` interface: defines contract `fetchNewJobs(LocalDateTime since)`.
- `LinkedInEmailJobSource`: Reads Gmail messages labeled or searched with `from:jobalerts-noreply@linkedin.com`, extracts original job link, title, company, location, and snippet.
- `GreenhouseJobSource`: Ingests public job board listings from authorized company boards (`https://boards-api.greenhouse.io/v1/boards/{board}/jobs`).
- `LeverJobSource`: Ingests public Lever job postings (`https://api.lever.co/v0/postings/{site}`).
- `ManualJobSource`: Supports pasting raw text or job URLs via API or CLI.
- `ProcessedEmailRepository`: Tracks processed email IDs to prevent duplicate downloads.

### Module 2: Resume Parser (`com.smartjobfinder.service.resume`)
- `ResumeParserService`: Strategy pattern routing `.pdf` to `PdfBoxResumeParser` and `.docx` to `PoiDocxResumeParser`.
- `SkillExtractionService`: Evaluates text against a configurable dictionary (`skills.yml`), mapping variations (e.g. `Spring-Boot`, `SpringBoot` -> `Spring Boot`) into normalized taxonomy.
- `ResumeProfileService`: Persists and maintains the candidate profile with 1.5 years experience, target roles, preferred locations, and extracted skill sets.

### Module 3: Job Description Extractor (`com.smartjobfinder.service.job`)
- Normalizes and parses incoming job data into canonical `JobPostingDto`.
- Enriches job details when public career page links are available.
- Marks status as `NEEDS_MANUAL_REVIEW` when critical fields (description, posting date) are unavailable.

### Module 4: Resume Matching Engine (`com.smartjobfinder.service.matching`)
Deterministic, explainable scoring engine totaling 100 points:
1. **Technical Skill Coverage (45 pts)**: Share of the job's skills found in the resume, weighted 10 for required core skills, 5 for other required skills, and 1 for nice-to-have skills.
   - Mandatory skills (Java, Spring Boot, REST APIs, Microservices, Spring Data JPA/Hibernate, MySQL/SQL) weighted 30 pts.
   - Additional skills (Docker, Git, AWS, Kafka, JUnit, Mockito) weighted 15 pts.
2. **Job Role Alignment (20 pts)**:
   - Exact Java Backend match = 20 pts.
   - Java Full Stack with substantial backend = 18 pts.
   - Backend / Software Engineer with Java in the job details = 16 pts.
   - Pure Frontend (Angular/React) or Python/Node.js = 0 pts (Triggers rejection gate).
3. **Experience Alignment (15 pts)**:
   - Range 0-3 years (matches candidate 1.5 yrs) = 15 pts.
   - Entry level / Junior = 15 pts.
   - 3-5 years = 8 pts.
   - > 5 years (Senior/Lead/Architect) = 0 pts (Triggers rejection gate).
4. **Job Responsibilities Alignment (10 pts)**:
   - Keyword density of backend duties (API design, database optimization, backend architecture).
5. **Location Compatibility (5 pts)**:
   - Chennai / Hybrid Chennai = 5 pts.
   - Remote India = 5 pts.
   - Bangalore / Hyderabad / Pune / Other India = 2 pts.
   - Outside India = 0 pts, and the job cannot qualify at any score.
   - Location not stated = 1 pt, and a job meeting the score goes to manual review.
6. **Work Schedule Compatibility (5 pts)**:
   - 5 days per week = 5 pts.
   - Undisclosed = 3 pts (neutral).
   - 6 days per week = 0 pts.

**Mandatory Gates**:
- Java must be present in core requirements.
- Role must genuinely involve backend engineering.
- Spring Boot or Spring framework required/relevant.
- Experience required must not exceed 3 years (strict limit).
- Posting date must be within the job age limit (72 hours by default) of scan time.
- Job description must be complete (if not, `NEEDS_MANUAL_REVIEW`).

### Module 5: Storage & Persistence (`com.smartjobfinder.entity`, `com.smartjobfinder.repository`)
- Entities: `JobPosting`, `ResumeProfile`, `ResumeSkill`, `JobSkillMatch`, `ScanRun`, `ProcessedEmail`, `JobSourceRecord`.
- Deduplication strategy:
  1. Primary: Source + External Job ID.
  2. Secondary: Normalized URL (stripped tracking params `trackingId`, `refId`, etc.).
  3. Tertiary: Normalized (Company + Title + Location).

### Module 6: Output File Generation (`com.smartjobfinder.service.storage`)
- Atomic file writing (write to `.tmp` and atomic replace/append) ensuring zero data corruption.
- Formatting conforms strictly to the specified Notepad-compatible layout in `matched_jobs.txt`.
- Detailed CSV log in `all_scanned_jobs.csv`.
- Manual review queue in `manual_review_jobs.txt`.
- High-level scan report in `scan_summary.txt`.

### Module 7: Scheduler (`com.smartjobfinder.scheduler`)
- Spring `@Scheduled(cron = "${jobfinder.schedule.cron}", zone = "${jobfinder.schedule.timezone}")`.
- Concurrency lock (`AtomicBoolean` / `ReentrantLock`) preventing overlapping executions.
- Fault tolerance: If Gmail API fails, ATS and Manual sources continue. Failed runs logged in `ScanRun`.

### Module 8: Windows Automation & Deployment
- `start.bat`: Sets `JAVA_HOME`, starts Spring Boot in background with logging.
- `stop.bat`: Gracefully stops the running process.
- `run-scan.bat`: Triggers an immediate scan via CLI / REST endpoint.
- Detailed Windows Task Scheduler guide for continuous background operation without Antigravity IDE open.

---

## 5. Development Phases & Milestones

- **Phase 1: Project Foundation** — Maven POM, directory structure, Spring Boot 3 + Java 17, Flyway, base entities, repositories, test runner.
- **Phase 2: Resume Processing** — PDFBox parser, POI DOCX parser, configurable skills dictionary, candidate profile service, comprehensive unit tests.
- **Phase 3: Job Ingestion** — `JobSourceProvider`, Gmail OAuth 2.0 reader & parser for LinkedIn job alerts, Greenhouse/Lever ATS adapters, manual import, deduplication.
- **Phase 4: Matching Engine** — Scoring formulas, mandatory gates, freshness checker, explainable match reports, exhaustive unit tests.
- **Phase 5: Storage & File Output** — MySQL repositories, atomic file generation (`matched_jobs.txt`, `manual_review_jobs.txt`, `all_scanned_jobs.csv`), test coverage.
- **Phase 6: Automatic Scheduler** — 12-hour schedule, scan history tracking, lock protection, time zone tests.
- **Phase 7: REST API & Thymeleaf Dashboard** — Health check, scan trigger, history, job views, resume upload, responsive dashboard.
- **Phase 8: Windows Automation & Documentation** — Batch scripts, documentation (`LINKEDIN_ALERT_SETUP.md`, `GMAIL_OAUTH_SETUP.md`, `WINDOWS_SCHEDULER_SETUP.md`, `ARCHITECTURE.md`, `DATABASE_DESIGN.md`, `USER_GUIDE.md`).

---

## 6. Acceptance Criteria Verification

| ID | Criterion | Verification Method |
|---|---|---|
| AC-01 | Upload own resume (PDF/DOCX) | REST API & Service test uploading sample PDF & DOCX |
| AC-02 | Read PDF and DOCX formats | Apache PDFBox & POI text extraction unit tests |
| AC-03 | Extract real resume skills | Skill taxonomy matcher with test assertions |
| AC-04 | Receive LinkedIn alerts via Gmail OAuth | Integration client with OAuth flow & unit tests with real email MIME samples |
| AC-05 | Extract job details from emails | HTML/Plain text parser for LinkedIn job alert structure |
| AC-06 | Enrich postings via public ATS | Greenhouse & Lever public API adapter tests |
| AC-07 | Check job freshness (actual posted date) | Timestamp comparison with Asia/Kolkata zone |
| AC-08 | Reject jobs older than the age limit | Test at the configured limit, 24 hours in the unit test: 23h59m (accept), 24h01m (reject) |
| AC-09 | Transparent resume match score | Breakdown of 6 weighted scoring dimensions |
| AC-10 | Save only jobs >= 90% passing gates | Boundary test: 89% (not qualified), 90% (qualified) |
| AC-11 | Save qualified URLs to `matched_jobs.txt` | File output validation against specified layout |
| AC-12 | Prevent duplicates | Duplicate ID, normalized URL, and fuzzy title tests |
| AC-13 | Preserve old matched records | Append/merge verification without data loss |
| AC-14 | Record incomplete jobs separately | `manual_review_jobs.txt` routing test |
| AC-15 | Scan every 12 hours | Quartz/Spring cron validation for 8 AM & 8 PM IST |
| AC-16 | Works without Antigravity open | Windows batch script & standalone process verification |
| AC-17 | Automated tests and full docs | `mvn clean test` passing with zero errors and docs verified |

