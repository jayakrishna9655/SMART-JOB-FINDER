package com.smartjobfinder.service.matching;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.dto.MatchResultDto;
import com.smartjobfinder.entity.ResumeProfile;
import com.smartjobfinder.entity.ResumeSkill;

import java.time.LocalDateTime;
import java.util.List;

public interface ResumeMatchingService {

    MatchResultDto evaluateJob(DiscoveredJobDto job, ResumeProfile candidateProfile,
                               List<ResumeSkill> candidateSkills, LocalDateTime scanTime);
}

