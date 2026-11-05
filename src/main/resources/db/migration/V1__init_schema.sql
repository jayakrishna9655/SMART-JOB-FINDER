-- Flyway Migration V1__init_schema.sql
-- Smart Job Finder Database Schema

CREATE TABLE IF NOT EXISTS resume_profiles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    file_name VARCHAR(255),
    file_path VARCHAR(500),
    candidate_name VARCHAR(255),
    email VARCHAR(255),
    phone VARCHAR(50),
    experience_years DECIMAL(4, 2) DEFAULT 1.5,
    raw_text LONGTEXT,
    education TEXT,
    certifications TEXT,
    version INT NOT NULL DEFAULT 1,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS resume_skills (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    resume_profile_id BIGINT NOT NULL,
    skill_name VARCHAR(100) NOT NULL,
    category VARCHAR(50),
    is_core BOOLEAN DEFAULT FALSE,
    is_confirmed BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_resume_skills_profile FOREIGN KEY (resume_profile_id) REFERENCES resume_profiles (id) ON DELETE CASCADE
);

CREATE INDEX idx_resume_skills_profile ON resume_skills (resume_profile_id);
CREATE INDEX idx_resume_skills_name ON resume_skills (skill_name);

CREATE TABLE IF NOT EXISTS job_sources (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    source_type VARCHAR(50) NOT NULL,
    source_name VARCHAR(100) NOT NULL,
    is_enabled BOOLEAN DEFAULT TRUE,
    last_scanned_at TIMESTAMP NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS processed_emails (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    message_id VARCHAR(255) NOT NULL UNIQUE,
    subject VARCHAR(500),
    sender VARCHAR(255),
    received_at TIMESTAMP NULL,
    processed_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    jobs_extracted_count INT DEFAULT 0
);

CREATE INDEX idx_processed_emails_msg_id ON processed_emails (message_id);

CREATE TABLE IF NOT EXISTS scan_runs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    started_at TIMESTAMP NOT NULL,
    completed_at TIMESTAMP NULL,
    status VARCHAR(50) NOT NULL,
    jobs_discovered INT DEFAULT 0,
    jobs_qualified INT DEFAULT 0,
    jobs_manual_review INT DEFAULT 0,
    jobs_rejected INT DEFAULT 0,
    duplicates_skipped INT DEFAULT 0,
    error_message TEXT NULL,
    trigger_type VARCHAR(50) NOT NULL DEFAULT 'SCHEDULED'
);

CREATE TABLE IF NOT EXISTS job_postings (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    external_job_id VARCHAR(255),
    title VARCHAR(255) NOT NULL,
    company VARCHAR(255) NOT NULL,
    location VARCHAR(255),
    work_mode VARCHAR(50) DEFAULT 'UNKNOWN',
    experience_required VARCHAR(100),
    min_experience_years DECIMAL(4, 2) NULL,
    max_experience_years DECIMAL(4, 2) NULL,
    salary_information VARCHAR(255),
    job_description LONGTEXT,
    posted_at TIMESTAMP NULL,
    original_url VARCHAR(1000) NOT NULL,
    normalized_url VARCHAR(500) NOT NULL,
    source VARCHAR(50) NOT NULL,
    description_status VARCHAR(50) NOT NULL DEFAULT 'COMPLETE',
    match_score DECIMAL(5, 2) DEFAULT 0,
    match_status VARCHAR(50) NOT NULL DEFAULT 'NEEDS_MANUAL_REVIEW',
    match_explanation TEXT,
    scan_run_id BIGINT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_job_postings_scan_run FOREIGN KEY (scan_run_id) REFERENCES scan_runs (id) ON DELETE SET NULL
);

CREATE INDEX idx_job_postings_ext_id ON job_postings (source, external_job_id);
CREATE INDEX idx_job_postings_normalized_url ON job_postings (normalized_url);
CREATE INDEX idx_job_postings_match_status ON job_postings (match_status);
CREATE INDEX idx_job_postings_posted_at ON job_postings (posted_at);
CREATE INDEX idx_job_postings_company_title ON job_postings (company, title);

CREATE TABLE IF NOT EXISTS job_skill_matches (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    job_posting_id BIGINT NOT NULL,
    skill_name VARCHAR(100) NOT NULL,
    is_matched BOOLEAN NOT NULL,
    is_mandatory BOOLEAN DEFAULT FALSE,
    weight INT DEFAULT 1,
    CONSTRAINT fk_job_skill_matches_job FOREIGN KEY (job_posting_id) REFERENCES job_postings (id) ON DELETE CASCADE
);

CREATE INDEX idx_jsm_job_id ON job_skill_matches (job_posting_id);

