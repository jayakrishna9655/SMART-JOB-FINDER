package com.smartjobfinder.scheduler;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.entity.ResumeProfile;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.ScanStatus;
import com.smartjobfinder.enums.TriggerType;
import com.smartjobfinder.repository.ScanRunRepository;
import com.smartjobfinder.service.job.ScanExecutionService;
import com.smartjobfinder.service.resume.ResumeProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobScanSchedulerTest {

    @Mock
    private ScanExecutionService scanExecutionService;

    @Mock
    private ScanRunRepository scanRunRepository;

    @Mock
    private ResumeProfileService resumeProfileService;

    private JobFinderProperties properties;
    private JobScanScheduler scheduler;

    @BeforeEach
    void setUp() {
        properties = new JobFinderProperties();
        scheduler = new JobScanScheduler(scanExecutionService, scanRunRepository, resumeProfileService, properties);
    }

    private void lastGoodScanHoursAgo(long hours) {
        ScanRun run = new ScanRun(TriggerType.SCHEDULED);
        run.setStartedAt(LocalDateTime.now(ZoneId.of("Asia/Kolkata")).minusHours(hours));
        when(resumeProfileService.getActiveProfile()).thenReturn(Optional.of(new ResumeProfile()));
        when(scanRunRepository.findFirstByStatusOrderByStartedAtDesc(ScanStatus.COMPLETED)).thenReturn(Optional.of(run));
    }

    @Test
    @DisplayName("Should scan on startup when the last good scan is old")
    void testScansWhenOverdue() {
        lastGoodScanHoursAgo(13);
        scheduler.runCatchUpScanIfDue();
        verify(scanExecutionService).executeScan(TriggerType.SCHEDULED);
    }

    @Test
    @DisplayName("Should not scan on startup when the last good scan is recent")
    void testSkipsWhenRecent() {
        lastGoodScanHoursAgo(2);
        scheduler.runCatchUpScanIfDue();
        verify(scanExecutionService, never()).executeScan(any());
    }

    @Test
    @DisplayName("Should scan on startup when no scan has ever succeeded")
    void testScansWhenNoGoodScanExists() {
        when(resumeProfileService.getActiveProfile()).thenReturn(Optional.of(new ResumeProfile()));
        when(scanRunRepository.findFirstByStatusOrderByStartedAtDesc(ScanStatus.COMPLETED)).thenReturn(Optional.empty());
        scheduler.runCatchUpScanIfDue();
        verify(scanExecutionService).executeScan(TriggerType.SCHEDULED);
    }

    @Test
    @DisplayName("Should wait for a resume before the startup scan reads emails")
    void testWaitsForResume() {
        when(resumeProfileService.getActiveProfile()).thenReturn(Optional.empty());
        scheduler.runCatchUpScanIfDue();
        verify(scanExecutionService, never()).executeScan(any());
    }

    @Test
    @DisplayName("Should not scan on startup when catch-up is switched off")
    void testCatchUpSwitchedOff() {
        properties.getSchedule().setCatchUpHours(0);
        scheduler.runCatchUpScanIfDue();
        verify(scanExecutionService, never()).executeScan(any());
    }
}
