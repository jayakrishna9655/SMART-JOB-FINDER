package com.smartjobfinder.service.resume;

import com.smartjobfinder.entity.ResumeProfile;
import com.smartjobfinder.entity.ResumeSkill;

import java.io.InputStream;
import java.util.List;
import java.util.Optional;

public interface ResumeProfileService {

    ResumeProfile processAndSaveResume(InputStream inputStream, String originalFileName);

    Optional<ResumeProfile> getActiveProfile();

    List<ResumeSkill> getActiveSkills();

    ResumeSkill addOrUpdateSkill(Long profileId, String skillName, String category, boolean core, boolean confirmed);

    void removeSkill(Long skillId);
}

