package com.smartjobfinder.repository;

import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.ScanStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ScanRunRepository extends JpaRepository<ScanRun, Long> {

    List<ScanRun> findTop20ByOrderByStartedAtDesc();

    Optional<ScanRun> findFirstByOrderByStartedAtDesc();

    Optional<ScanRun> findFirstByStatusOrderByStartedAtDesc(ScanStatus status);
}

