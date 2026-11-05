package com.smartjobfinder.repository;

import com.smartjobfinder.entity.JobSkillMatch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface JobSkillMatchRepository extends JpaRepository<JobSkillMatch, Long> {

    List<JobSkillMatch> findByJobPostingId(Long jobPostingId);

    void deleteByJobPostingId(Long jobPostingId);
}

