-- Add V10 scan heartbeat tracking and recover pre-V10 incomplete scans safely.
-- Scan 16 (and any legacy IN_PROGRESS rows without a heartbeat) is marked INTERRUPTED
-- while preserving its existing timestamps and never modifying completed scans.

ALTER TABLE scan_runs ADD COLUMN last_heartbeat_at TIMESTAMP NULL;
CREATE INDEX idx_scan_runs_status_heartbeat ON scan_runs (status, last_heartbeat_at);

UPDATE scan_runs
SET status = 'INTERRUPTED',
    completed_at = COALESCE(completed_at, started_at),
    error_message = CASE
        WHEN error_message IS NULL OR TRIM(error_message) = ''
            THEN 'Scan was interrupted before completion (no V10 heartbeat; repaired safely during V10 migration).'
        ELSE error_message
    END
WHERE status = 'IN_PROGRESS'
  AND last_heartbeat_at IS NULL;
