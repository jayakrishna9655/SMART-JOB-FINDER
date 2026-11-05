# SMART JOB FINDER — DATABASE DESIGN

## 1. Overview

Smart Job Finder uses **MySQL 8** with Flyway versioned migrations (`V1__init_schema.sql`). The schema is structured with third normal form normalization, strict foreign keys, cascading deletes where appropriate, and multi-column indexes for fast deduplication and score queries.

---

## 2. Entity-Relationship Diagram

```mermaid
erDiagram
    RESUME_PROFILES ||--o{ RESUME_SKILLS : "has"
    SCAN_RUNS ||--o{ JOB_POSTINGS : "scans"
    JOB_POSTINGS ||--o{ JOB_SKILL_MATCHES : "evaluates"

    RESUME_PROFILES {
        bigint id PK
        varchar file_name
        varchar file_path
        varchar candidate_name
        varchar email
        varchar phone
        decimal experience_years
        longtext raw_text
        text education
        text certifications
        int version
        boolean is_active
        timestamp created_at
        timestamp updated_at
    }

    RESUME_SKILLS {
        bigint id PK
        bigint resume_profile_id FK
        varchar skill_name
        varchar category
        boolean is_core
        boolean is_confirmed
        timestamp created_at
    }

    SCAN_RUNS {
        bigint id PK
        timestamp started_at
        timestamp completed_at
        varchar status
        int jobs_discovered
        int jobs_qualified
        int jobs_manual_review
        int jobs_near_miss
        int jobs_rejected
        int duplicates_skipped
        text error_message
        varchar trigger_type
    }

    JOB_POSTINGS {
        bigint id PK
        varchar external_job_id
        varchar title
        varchar company
        varchar location
        varchar work_mode
        varchar experience_required
        decimal min_experience_years
        decimal max_experience_years
        varchar salary_information
        longtext job_description
        timestamp posted_at
        varchar original_url
        varchar normalized_url
        varchar source
        varchar description_status
        decimal match_score
        varchar match_status
        text match_explanation
        bigint scan_run_id FK
        timestamp created_at
        timestamp updated_at
    }

    JOB_SKILL_MATCHES {
        bigint id PK
        bigint job_posting_id FK
        varchar skill_name
        boolean is_matched
        boolean is_mandatory
        int weight
    }

    PROCESSED_EMAILS {
        bigint id PK
        varchar message_id UK
        varchar subject
        varchar sender
        timestamp received_at
        timestamp processed_at
        int jobs_extracted_count
    }

    JOB_SOURCES {
        bigint id PK
        varchar source_type
        varchar source_name
        boolean is_enabled
        timestamp last_scanned_at
        timestamp created_at
    }
```

---

## 3. Table Details

### 1. `resume_profiles`
Stores uploaded resume text, candidate contact info, experience, and versioning history.
- `version`: Incrementing integer (1, 2, 3...) per uploaded resume.
- `is_active`: Only one profile is active at a time for matching evaluations.

### 2. `resume_skills`
Stores structured skills discovered from the candidate's resume or manually confirmed.
- Foreign Key to `resume_profiles.id` with `ON DELETE CASCADE`.

### 3. `job_postings`
Stores all discovered job records from LinkedIn emails, ATS feeds, or manual entry.
- `normalized_url`: Cleaned URL without tracking parameters, indexed for fast deduplication.
- `match_score`: Decimal score (0.00 to 100.00).
- `match_status`: `QUALIFIED`, `NOT_QUALIFIED`, `NEEDS_MANUAL_REVIEW`, `REJECTED`.

### 4. `job_skill_matches`
Itemized skill breakdown for each evaluated job showing matched and missing skills.
- Foreign Key to `job_postings.id` with `ON DELETE CASCADE`.

### 5. `scan_runs`
Audit history of every 12-hour automated or manual scan execution.
- Tracks job counts, execution duration, trigger source, and error messages.

### 6. `processed_emails`
Prevents reprocessing identical LinkedIn alert emails from Gmail.
- Unique index on `message_id`.

### 7. `job_sources`
Tracks enabled job sources and last scan timestamps.

---

## 4. Flyway Migrations

Migrations are stored in `src/main/resources/db/migration/`:
- `V1__init_schema.sql`: Complete DDL schema with constraints, indexes, and tables.
- Flyway automatically applies migrations at Spring Boot startup.

