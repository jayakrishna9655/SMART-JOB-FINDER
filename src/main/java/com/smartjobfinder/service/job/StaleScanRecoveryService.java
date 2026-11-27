package com.smartjobfinder.service.job;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.ScanStatus;
import com.smartjobfinder.repository.ScanRunRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Safely marks stale IN_PROGRESS scans as INTERRUPTED when their heartbeat expires,
 * while ensuring active scans with fresh heartbeats or owned by this JVM are never touched.
 */
@Service
public class StaleScanRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(StaleScanRecoveryService.class);
    private static final ZoneId ZONE_KOLKATA = ZoneId.of("Asia/Kolkata");
    static final String RECOVERY_NOTE = "Scan interrupted before completion (heartbeat timed out; recovered safely).";

    private final ScanRunRepository scanRunRepository;
    private final JobFinderProperties properties;
    private final AtomicReference<Long> activeScanRunId = new AtomicReference<>();

    public StaleScanRecoveryService(ScanRunRepository scanRunRepository, JobFinderProperties properties) {
        this.scanRunRepository = scanRunRepository;
        this.properties = properties;
    }

    public void registerActiveScan(Long scanRunId) {
        if (scanRunId != null) {
            activeScanRunId.set(scanRunId);
        }
    }

    public void clearActiveScan(Long scanRunId) {
        if (scanRunId != null) {
            activeScanRunId.compareAndSet(scanRunId, null);
        } else {
            activeScanRunId.set(null);
        }
    }

    public Long getActiveScanRunId() {
        return activeScanRunId.get();
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public void recoverStaleScansOnStartup() {
        int recovered = recoverStaleScans();
        if (recovered > 0) {
            log.warn("Startup recovery marked {} stale IN_PROGRESS scan(s) as INTERRUPTED.", recovered);
        }
    }

    public int recoverStaleScans() {
        return recoverStaleScans(LocalDateTime.now(ZONE_KOLKATA));
    }

    public int recoverStaleScans(LocalDateTime now) {
        int timeoutMinutes = Math.max(1, properties.getSchedule().getStaleTimeoutMinutes());
        LocalDateTime cutoff = now.minusMinutes(timeoutMinutes);
        List<ScanRun> inProgress = scanRunRepository.findByStatusOrderByStartedAtDesc(ScanStatus.IN_PROGRESS);
        if (inProgress.isEmpty()) {
            return 0;
        }

        Long activeId = activeScanRunId.get();
        int recovered = 0;
        for (ScanRun scan : inProgress) {
            if (activeId != null && activeId.equals(scan.getId())) {
                log.debug("Skipping active in-JVM scan {} during stale scan check.", scan.getId());
                continue;
            }
            LocalDateTime lastSeen = scan.getLastHeartbeatAt() != null
                    ? scan.getLastHeartbeatAt()
                    : scan.getStartedAt();
            if (lastSeen == null || !lastSeen.isBefore(cutoff)) {
                log.debug("Skipping scan {} whose last heartbeat/start {} is within {} min threshold.",
                        scan.getId(), lastSeen, timeoutMinutes);
                continue;
            }
            String updatedNote = ScanRunNotes.appendTruncated(scan.getErrorMessage(), RECOVERY_NOTE);
            int updated = scanRunRepository.markInterruptedIfStale(scan.getId(), lastSeen, updatedNote, cutoff);
            if (updated > 0) {
                recovered += updated;
                log.warn("Marked stale scan {} (started {}, lastHeartbeat {}) as INTERRUPTED.",
                        scan.getId(), scan.getStartedAt(), scan.getLastHeartbeatAt());
            }
        }
        return recovered;
    }
}
