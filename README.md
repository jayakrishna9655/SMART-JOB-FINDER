# 🚀 SMART JOB FINDER
### Automated Personal Job Discovery, Resume Matching & Tracking System

Smart Job Finder is an automated, personal Java-based job discovery, resume matching, and notification application designed for a candidate with ~1.5 years of experience targeting Java Backend and Java Full Stack engineering positions.

---

## 🌟 Key Capabilities

1. **Automated Gmail Ingestion**: Reads LinkedIn job-alert emails every 12 hours via official read-only Gmail API OAuth 2.0. The app never requests LinkedIn pages; it keeps each job's title, company, location, email preview and link.
2. **Description Enrichment**: Finds the full description of each alert job on the company's public Greenhouse or Lever board. When no source has it, the job waits in manual review until you paste the description on the dashboard.
3. **Public ATS Integrations**: Ingests job postings from public Greenhouse boards and Lever boards.
4. **Multi-Format Resume Parser**: Offline, native text extraction from **PDF** (Apache PDFBox 3.x) and **DOCX** (Apache POI 5.x).
5. **Deterministic Resume Matching Engine**:
   - Technical Skill Coverage (45 pts)
   - Job Role Alignment (20 pts)
   - Experience Alignment (15 pts)
   - Job Responsibilities Alignment (10 pts)
   - Location Compatibility (5 pts)
   - Work Schedule Compatibility (5 pts)
6. **Strict Mandatory Gates**:
   - Java core relevance check.
   - Rejection of pure frontend or non-backend positions.
   - Spring Boot requirement verification.
   - Experience limit enforcement (rejects jobs requiring > 3.0 years for candidate's 1.5 yrs).
   - Job age limit, 72 hours by default (Asia/Kolkata), using only a posting date the job's source states.
   - Complete description availability: jobs without one are not scored at all and go to manual review.
7. **Notepad-Compatible Output**: Saves qualified jobs (score >= 90%, full description only) to `output/matched_jobs.txt` in a clean, chronological Windows Notepad layout. Jobs without a full description go to `output/manual_review_jobs.txt`.
8. **Reliable Storage**: Atomic scan summary writes, append-only job files, duplicate URL prevention, and MySQL 8 persistence with Flyway migrations.
9. **Interactive Web Dashboard**: Modern, responsive Thymeleaf web dashboard with metric cards, filters, match explanations, and a form to paste a job's full description.
10. **Near Misses and Alerts**: Jobs scoring 75-89% are listed in `output/near_miss_jobs.txt`, and Telegram can alert you to new matches and failed scans.
10. **Catch-Up Scans**: If the PC was off at scan time, the app scans when it starts.
11. **Standalone Windows Automation**: Works via Windows Task Scheduler and batch scripts (`start.bat`, `stop.bat`, `run-scan.bat`) without depending on any IDE being open.

---

## 🛠 Technology Stack

- **Runtime & Language**: Java 17 LTS
- **Framework**: Spring Boot 3.5.16 (Spring Web, Spring Data JPA, Spring Validation, Spring Scheduler, Thymeleaf)
- **Database**: MySQL 8.x + H2 In-Memory (for automated testing)
- **Schema Migrations**: Flyway
- **Resume Processing**: Apache PDFBox 3.0.8 & Apache POI 5.5.1
- **Email & Parsing**: Google API Client / Gmail API v1 & Jsoup 1.23.2
- **Testing**: JUnit 5, Mockito, AssertJ, Spring Boot Test

---

## 📁 Project Structure

```
AIautoJobFinder/
│
├── src/
│   ├── main/
│   │   ├── java/com/smartjobfinder/
│   │   │   ├── config/              # JobFinderProperties, SchedulerConfig
│   │   │   ├── controller/          # ApiController, DashboardController
│   │   │   ├── dto/                 # DTOs: DiscoveredJobDto, MatchResultDto, SkillDefinition
│   │   │   ├── entity/              # JobPosting, ResumeProfile, ResumeSkill, ScanRun, etc.
│   │   │   ├── enums/               # MatchStatus, WorkMode, DescriptionStatus, etc.
│   │   │   ├── exception/           # Exception hierarchy
│   │   │   ├── integration/
│   │   │   │   ├── gmail/           # GmailClientService, LinkedInEmailJobSource, LinkedInEmailParser
│   │   │   │   ├── greenhouse/      # GreenhouseJobSource
│   │   │   │   ├── lever/           # LeverJobSource
│   │   │   │   └── manual/          # ManualJobSource
│   │   │   ├── repository/          # Spring Data JPA Repositories
│   │   │   ├── scheduler/           # JobScanScheduler (12-hour cron)
│   │   │   ├── service/
│   │   │   │   ├── job/             # ScanExecutionService, JobDeduplicationService
│   │   │   │   ├── matching/        # MandatoryGatesChecker, MatchScoringEngine, ResumeMatchingService
│   │   │   │   ├── resume/          # ResumeParserService, SkillDictionary, ResumeProfileService
│   │   │   │   └── storage/         # JobStorageService, OutputFileService
│   │   │   └── SmartJobFinderApplication.java
│   │   │
│   │   └── resources/
│   │       ├── application.yml      # Externalized configuration
│   │       ├── skills-dictionary.yml# Configurable taxonomy & synonyms
│   │       ├── logback-spring.xml   # Multi-file logging configuration
│   │       ├── db/migration/        # Flyway V1__init_schema.sql
│   │       └── templates/           # Thymeleaf dashboard.html
│   │
│   └── test/                        # Automated unit & integration tests
│
├── credentials/                     # Local OAuth secrets (git-ignored)
├── data/resume/                     # Uploaded candidate resumes
├── output/                          # matched_jobs.txt, all_scanned_jobs.csv, etc.
├── logs/                            # application.log, job-scan.log, error.log
│
├── docs/
│   ├── ARCHITECTURE.md              # System design and component diagrams
│   ├── DATABASE_DESIGN.md           # Entity-relationship diagram and tables
│   ├── LINKEDIN_ALERT_SETUP.md      # LinkedIn alert configuration guide
│   ├── GMAIL_OAUTH_SETUP.md         # Google Cloud OAuth 2.0 setup guide
│   ├── WINDOWS_SCHEDULER_SETUP.md   # Windows Task Scheduler deployment guide
│   └── USER_GUIDE.md                # End-user operational manual
│
├── start.bat                        # Starts application in background
├── stop.bat                         # Stops background process safely
├── run-scan.bat                     # Triggers immediate scan run
├── make-clean-zip.bat               # Creates a shareable source zip
├── .env.example                     # Environment template
├── .gitignore                       # Git exclusions
├── pom.xml                          # Maven project configuration
├── PLAN.md                          # Architecture specification
└── TASKS.md                         # Phase checklist
```

---

**New here? Start with [SETUP_GUIDE.md](SETUP_GUIDE.md).**

## ⚡ Quick Start

### 1. Build & Run Tests
```cmd
mvn clean test
```

### 2. Configure
Copy `.env.example` to `.env`, then set your MySQL password and the job boards to scan:
```
DB_PASSWORD=your_mysql_password
GREENHOUSE_BOARDS=company1,company2
LEVER_SITES=company3=Company Three Ltd
```

### 3. Start Application
```cmd
start.bat
```
The dashboard will be accessible at: [http://localhost:8080/dashboard](http://localhost:8080/dashboard)

### 4. Upload Resume
Upload your resume in `.pdf` or `.docx` format via the web dashboard or via API:
```bash
curl -X POST -F "file=@my_resume.pdf" http://localhost:8080/api/resume/upload
```

### 5. Trigger Scan On-Demand
```cmd
run-scan.bat
```

### 6. Check Output Files
View your matched jobs in:
```
output\matched_jobs.txt
```

---

## 🔒 Security

The app has no login, so it only accepts connections from this PC (`SERVER_ADDRESS=127.0.0.1`). Do not change that on a shared network: your resume email and phone number are readable through the API.

To share the code, run `make-clean-zip.bat`. It leaves out build output, logs, your resume data and credentials.

---

## 📚 Complete Documentation

- 📐 [Architecture Specification](docs/ARCHITECTURE.md)
- 🗄 [Database Design & Schema](docs/DATABASE_DESIGN.md)
- 🔔 [LinkedIn Job Alert Setup](docs/LINKEDIN_ALERT_SETUP.md)
- 🔑 [Gmail OAuth 2.0 Setup](docs/GMAIL_OAUTH_SETUP.md)
- 🪟 [Windows Task Scheduler Setup](docs/WINDOWS_SCHEDULER_SETUP.md)
- 📖 [User Guide & API Reference](docs/USER_GUIDE.md)

