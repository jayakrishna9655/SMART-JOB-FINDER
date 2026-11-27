package com.smartjobfinder.repository;

import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.ScanStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ScanRunRepository extends JpaRepository<ScanRun, Long> {

    List<ScanRun> findTop20ByOrderByStartedAtDesc();

    Optional<ScanRun> findFirstByOrderByStartedAtDesc();

    Optional<ScanRun> findFirstByStatusOrderByStartedAtDesc(ScanStatus status);

    List<ScanRun> findByStatusOrderByStartedAtDesc(ScanStatus status);

    long countByStatus(ScanStatus status);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE ScanRun s
            SET s.lastHeartbeatAt = :heartbeatAt
            WHERE s.id = :id
              AND s.status = com.smartjobfinder.enums.ScanStatus.IN_PROGRESS
            """)
    int updateHeartbeat(@Param("id") Long id, @Param("heartbeatAt") LocalDateTime heartbeatAt);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE ScanRun s
            SET s.status = com.smartjobfinder.enums.ScanStatus.INTERRUPTED,
                s.completedAt = COALESCE(s.completedAt, :completedAt),
                s.errorMessage = :errorMessage
            WHERE s.id = :id
              AND s.status = com.smartjobfinder.enums.ScanStatus.IN_PROGRESS
              AND (
                    (s.lastHeartbeatAt IS NOT NULL AND s.lastHeartbeatAt < :cutoff)
                 OR (s.lastHeartbeatAt IS NULL AND s.startedAt < :cutoff)
              )
            """)
    int markInterruptedIfStale(
            @Param("id") Long id,
            @Param("completedAt") LocalDateTime completedAt,
            @Param("errorMessage") String errorMessage,
            @Param("cutoff") LocalDateTime cutoff);
}

