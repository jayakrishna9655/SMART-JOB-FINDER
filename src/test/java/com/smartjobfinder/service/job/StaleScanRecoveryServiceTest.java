package com.smartjobfinder.service.job;

import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.ScanStatus;
import com.smartjobfinder.enums.TriggerType;
import com.smartjobfinder.repository.ScanRunRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class StaleScanRecoveryServiceTest {

    private static final ZoneId ZONE_KOLKATA = ZoneId.of("Asia/Kolkata");

    @Autowired
    private ScanRunRepository scanRunRepository;

    @Autowired
    private StaleScanRecoveryService staleScanRecoveryService;

    @Test
    @DisplayName("Should mark stale IN_PROGRESS scan as INTERRUPTED while sparing fresh and active JVM scans")
    void testRecoversOnlyStaleUnownedScans() {
        scanRunRepository.deleteAll();
        LocalDateTime now = LocalDateTime.now(ZONE_KOLKATA).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);

        ScanRun stale = new ScanRun(TriggerType.MANUAL);
        stale.setStartedAt(now.minusMinutes(20));
        stale.setLastHeartbeatAt(now.minusMinutes(10));
        stale = scanRunRepository.save(stale);

        ScanRun freshExternal = new ScanRun(TriggerType.MANUAL);
        freshExternal.setStartedAt(now.minusMinutes(10));
        freshExternal.setLastHeartbeatAt(now.minusSeconds(45));
        freshExternal = scanRunRepository.save(freshExternal);

        ScanRun ownedWithOldHeartbeat = new ScanRun(TriggerType.MANUAL);
        ownedWithOldHeartbeat.setStartedAt(now.minusMinutes(30));
        ownedWithOldHeartbeat.setLastHeartbeatAt(now.minusMinutes(15));
        ownedWithOldHeartbeat = scanRunRepository.save(ownedWithOldHeartbeat);

        staleScanRecoveryService.registerActiveScan(ownedWithOldHeartbeat.getId());
        int recovered;
        try {
            recovered = staleScanRecoveryService.recoverStaleScans(now);
        } finally {
            staleScanRecoveryService.clearActiveScan(ownedWithOldHeartbeat.getId());
        }

        assertEquals(1, recovered);

        ScanRun staleReloaded = scanRunRepository.findById(stale.getId()).orElseThrow();
        assertEquals(ScanStatus.INTERRUPTED, staleReloaded.getStatus());
        assertEquals(stale.getLastHeartbeatAt(), staleReloaded.getCompletedAt());
        assertTrue(staleReloaded.getErrorMessage().contains("heartbeat timed out"));

        ScanRun freshReloaded = scanRunRepository.findById(freshExternal.getId()).orElseThrow();
        assertEquals(ScanStatus.IN_PROGRESS, freshReloaded.getStatus());
        assertNull(freshReloaded.getCompletedAt());

        ScanRun ownedReloaded = scanRunRepository.findById(ownedWithOldHeartbeat.getId()).orElseThrow();
        assertEquals(ScanStatus.IN_PROGRESS, ownedReloaded.getStatus());
        assertNull(ownedReloaded.getCompletedAt());

        scanRunRepository.deleteAll();
    }

    @Test
    @DisplayName("Atomic markInterruptedIfStale must abort if heartbeat refreshed concurrently")
    void testConditionalSqlProtectsConcurrentHeartbeat() {
        scanRunRepository.deleteAll();
        LocalDateTime now = LocalDateTime.now(ZONE_KOLKATA).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);

        ScanRun active = new ScanRun(TriggerType.SCHEDULED);
        active.setStartedAt(now.minusMinutes(10));
        active.setLastHeartbeatAt(now.minusMinutes(1));
        active = scanRunRepository.save(active);

        int updated = scanRunRepository.markInterruptedIfStale(
                active.getId(),
                now.minusMinutes(6),
                "stale",
                now.minusMinutes(5)
        );
        assertEquals(0, updated);
        assertEquals(ScanStatus.IN_PROGRESS, scanRunRepository.findById(active.getId()).orElseThrow().getStatus());
        scanRunRepository.deleteAll();
    }

    @Test
    @DisplayName("Flyway V10 migration should repair pre-V10 stuck scan 16 while preserving completed scans")
    void testV10MigrationRepairsScan16() throws Exception {
        String url = "jdbc:h2:mem:v10repair_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";

        Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration")
                .target("9")
                .load()
                .migrate();

        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement st = c.createStatement()) {
            st.executeUpdate("INSERT INTO scan_runs (id, started_at, completed_at, status, trigger_type) "
                    + "VALUES (16, TIMESTAMP '2026-11-02 21:12:00', NULL, 'IN_PROGRESS', 'MANUAL')");
            st.executeUpdate("INSERT INTO scan_runs (id, started_at, completed_at, status, trigger_type) "
                    + "VALUES (18, TIMESTAMP '2026-11-03 22:57:44', TIMESTAMP '2026-11-03 23:06:37', 'COMPLETED', 'MANUAL')");
        }

        Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration")
                .load()
                .migrate();

        try (Connection c = DriverManager.getConnection(url, "sa", "");
             PreparedStatement ps16 = c.prepareStatement("SELECT status, completed_at, last_heartbeat_at, error_message FROM scan_runs WHERE id = 16");
             PreparedStatement ps18 = c.prepareStatement("SELECT status, completed_at FROM scan_runs WHERE id = 18")) {
            try (ResultSet rs = ps16.executeQuery()) {
                assertTrue(rs.next());
                assertEquals("INTERRUPTED", rs.getString("status"));
                assertNotNull(rs.getTimestamp("completed_at"));
                assertNull(rs.getTimestamp("last_heartbeat_at"));
                assertNotNull(rs.getString("error_message"));
            }
            try (ResultSet rs = ps18.executeQuery()) {
                assertTrue(rs.next());
                assertEquals("COMPLETED", rs.getString("status"));
                assertNotNull(rs.getTimestamp("completed_at"));
            }
        }
    }
}
