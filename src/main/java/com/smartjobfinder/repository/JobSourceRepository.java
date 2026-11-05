package com.smartjobfinder.repository;

import com.smartjobfinder.entity.JobSourceRecord;
import com.smartjobfinder.enums.JobSourceType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface JobSourceRepository extends JpaRepository<JobSourceRecord, Long> {

    List<JobSourceRecord> findByEnabledTrue();

    Optional<JobSourceRecord> findBySourceType(JobSourceType sourceType);
}

