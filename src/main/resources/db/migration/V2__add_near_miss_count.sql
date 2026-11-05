-- Flyway Migration V2__add_near_miss_count.sql

ALTER TABLE scan_runs ADD COLUMN jobs_near_miss INT DEFAULT 0;
