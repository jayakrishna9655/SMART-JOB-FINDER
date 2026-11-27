package com.smartjobfinder.repository;

import com.smartjobfinder.entity.JobCorrectionAudit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface JobCorrectionAuditRepository extends JpaRepository<JobCorrectionAudit, Long> {

    List<JobCorrectionAudit> findByJobPostingIdOrderByIdAsc(Long jobPostingId);

    long countByRunId(String runId);
}
