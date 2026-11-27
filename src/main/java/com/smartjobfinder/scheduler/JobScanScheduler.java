package com.smartjobfinder.scheduler;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.ScanStatus;
import com.smartjobfinder.enums.TriggerType;
import com.smartjobfinder.repository.ScanRunRepository;
import com.smartjobfinder.service.job.ScanExecutionService;
import com.smartjobfinder.service.resume.ResumeProfileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

@Component
@ConditionalOnProperty(name = "jobfinder.schedule.enabled", havingValue = "true", matchIfMissing = true)
public class JobScanScheduler {

    private static final Logger log = LoggerFactory.getLogger(JobScanScheduler.class);
    private static final ZoneId ZONE_KOLKATA = ZoneId.of("Asia/Kolkata");

    private final ScanExecutionService scanExecutionService;
    private final ScanRunRepository scanRunRepository;
    private final ResumeProfileService resumeProfileService;
    private final JobFinderProperties properties;

    public JobScanScheduler(ScanExecutionService scanExecutionService,
                            ScanRunRepository scanRunRepository,
                            ResumeProfileService resumeProfileService,
                            JobFinderProperties properties) {
        this.scanExecutionService = scanExecutionService;
        this.scanRunRepository = scanRunRepository;
        this.resumeProfileService = resumeProfileService;
        this.properties = properties;
    }

    @Scheduled(cron = "${jobfinder.schedule.cron:0 0 8,20 * * *}", zone = "${jobfinder.schedule.timezone:Asia/Kolkata}")
    public void runScheduledScan() {
        log.info("⏰ Scheduled job scan triggered by Spring Scheduler at {} (Asia/Kolkata)",
                LocalDateTime.now(ZONE_KOLKATA));
        try {
            scanExecutionService.executeScan(TriggerType.SCHEDULED);
        } catch (Exception e) {
            log.error("Scheduled scan execution error: {}", e.getMessage(), e);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(10)
    public void onApplicationReady() {
        Thread catchUp = new Thread(this::runCatchUpScanIfDue, "startup-catch-up-scan");
        catchUp.setDaemon(true);
        catchUp.start();
    }

    /** Makes up for scheduled scans missed while the PC was off. */
    public void runCatchUpScanIfDue() {
        try {
            if (!isCatchUpDue()) {
                return;
            }
            log.info("Running catch-up scan because the last successful scan is too old.");
            scanExecutionService.executeScan(TriggerType.SCHEDULED);
        } catch (Exception e) {
            log.error("Catch-up scan execution error: {}", e.getMessage(), e);
        }
    }

    private boolean isCatchUpDue() {
        int catchUpHours = properties.getSchedule().getCatchUpHours();
        if (catchUpHours <= 0) {
            return false;
        }
        // Emails read now would be scored without the resume and never read again
        if (resumeProfileService.getActiveProfile().isEmpty()) {
            log.info("Skipping catch-up scan until a resume is uploaded.");
            return false;
        }
        Optional<ScanRun> lastSuccess = scanRunRepository.findFirstByStatusOrderByStartedAtDesc(ScanStatus.COMPLETED);
        return lastSuccess
                .map(run -> Duration.between(run.getStartedAt(), LocalDateTime.now(ZONE_KOLKATA)).toHours() >= catchUpHours)
                .orElse(true);
    }
}
