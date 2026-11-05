package com.smartjobfinder.service.resume;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.SkillDefinition;
import com.smartjobfinder.entity.ResumeProfile;
import com.smartjobfinder.entity.ResumeSkill;
import com.smartjobfinder.exception.JobFinderException;
import com.smartjobfinder.repository.ResumeProfileRepository;
import com.smartjobfinder.repository.ResumeSkillRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

@Service
public class ResumeProfileServiceImpl implements ResumeProfileService {

    private static final Logger log = LoggerFactory.getLogger(ResumeProfileServiceImpl.class);

    private final ResumeParserService resumeParserService;
    private final SkillExtractionService skillExtractionService;
    private final ResumeProfileRepository resumeProfileRepository;
    private final ResumeSkillRepository resumeSkillRepository;
    private final JobFinderProperties properties;

    public ResumeProfileServiceImpl(ResumeParserService resumeParserService,
                                   SkillExtractionService skillExtractionService,
                                   ResumeProfileRepository resumeProfileRepository,
                                   ResumeSkillRepository resumeSkillRepository,
                                   JobFinderProperties properties) {
        this.resumeParserService = resumeParserService;
        this.skillExtractionService = skillExtractionService;
        this.resumeProfileRepository = resumeProfileRepository;
        this.resumeSkillRepository = resumeSkillRepository;
        this.properties = properties;
    }

    @Override
    @Transactional
    public ResumeProfile processAndSaveResume(InputStream inputStream, String originalFileName) {
        log.info("Processing uploaded resume: {}", originalFileName);
        try {
            // Ensure local storage directory exists
            String uploadDir = properties.getStorage().getResumeUploadDir();
            Path uploadDirPath = Paths.get(uploadDir);
            if (!Files.exists(uploadDirPath)) {
                Files.createDirectories(uploadDirPath);
            }

            // Save copy locally
            String safeFileName = System.currentTimeMillis() + "_" + originalFileName.replaceAll("[^a-zA-Z0-9._-]", "_");
            File savedFile = uploadDirPath.resolve(safeFileName).toFile();

            byte[] fileBytes = inputStream.readAllBytes();
            try (FileOutputStream fos = new FileOutputStream(savedFile)) {
                fos.write(fileBytes);
            }

            // Parse text
            String extractedText;
            try (java.io.ByteArrayInputStream bais = new java.io.ByteArrayInputStream(fileBytes)) {
                extractedText = resumeParserService.extractText(bais, originalFileName);
            }

            // Extract candidate data
            Optional<String> emailOpt = skillExtractionService.extractEmail(extractedText);
            Optional<String> phoneOpt = skillExtractionService.extractPhone(extractedText);
            Optional<BigDecimal> expOpt = skillExtractionService.extractExperienceYears(extractedText);
            List<String> educationList = skillExtractionService.extractEducation(extractedText);
            List<String> certsList = skillExtractionService.extractCertifications(extractedText);
            Set<SkillDefinition> extractedSkills = skillExtractionService.extractSkills(extractedText);

            // Determine profile version
            Optional<ResumeProfile> lastProfile = resumeProfileRepository.findFirstByOrderByVersionDesc();
            int newVersion = lastProfile.map(p -> p.getVersion() + 1).orElse(1);

            // Deactivate previous active profiles
            resumeProfileRepository.findFirstByActiveTrueOrderByVersionDesc()
                    .ifPresent(active -> {
                        active.setActive(false);
                        resumeProfileRepository.save(active);
                    });

            // Create new ResumeProfile
            ResumeProfile profile = new ResumeProfile();
            profile.setFileName(originalFileName);
            profile.setFilePath(savedFile.getAbsolutePath());
            profile.setCandidateName(properties.getCandidate().getName());
            profile.setEmail(emailOpt.orElse(""));
            profile.setPhone(phoneOpt.orElse(""));
            profile.setExperienceYears(expOpt.orElse(properties.getCandidate().getExperienceYears()));
            profile.setRawText(extractedText);
            profile.setEducation(String.join(", ", educationList));
            profile.setCertifications(String.join(", ", certsList));
            profile.setVersion(newVersion);
            profile.setActive(true);

            ResumeProfile savedProfile = resumeProfileRepository.save(profile);

            // Create and save skills
            List<ResumeSkill> skillsToSave = new ArrayList<>();
            for (SkillDefinition skillDef : extractedSkills) {
                ResumeSkill skill = new ResumeSkill(
                        savedProfile,
                        skillDef.getName(),
                        skillDef.getCategory(),
                        skillDef.isCore()
                );
                skillsToSave.add(skill);
            }

            resumeSkillRepository.saveAll(skillsToSave);
            savedProfile.setSkills(skillsToSave);

            log.info("Successfully created ResumeProfile v{} with {} skills extracted.",
                    newVersion, skillsToSave.size());

            return savedProfile;
        } catch (JobFinderException jfe) {
            throw jfe;
        } catch (Exception e) {
            log.error("Failed to process resume: {}", e.getMessage(), e);
            throw new JobFinderException("Failed to process resume: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ResumeProfile> getActiveProfile() {
        return resumeProfileRepository.findFirstByActiveTrueOrderByVersionDesc();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ResumeSkill> getActiveSkills() {
        return getActiveProfile()
                .map(p -> resumeSkillRepository.findByResumeProfileIdAndConfirmedTrue(p.getId()))
                .orElse(Collections.emptyList());
    }

    @Override
    @Transactional
    public ResumeSkill addOrUpdateSkill(Long profileId, String skillName, String category, boolean core, boolean confirmed) {
        ResumeProfile profile = resumeProfileRepository.findById(profileId)
                .orElseThrow(() -> new JobFinderException("Resume profile not found for id: " + profileId));

        List<ResumeSkill> existingSkills = resumeSkillRepository.findByResumeProfileId(profileId);
        ResumeSkill target = existingSkills.stream()
                .filter(s -> s.getSkillName().equalsIgnoreCase(skillName.trim()))
                .findFirst()
                .orElse(new ResumeSkill(profile, skillName.trim(), category, core));

        target.setCategory(category);
        target.setCore(core);
        target.setConfirmed(confirmed);

        return resumeSkillRepository.save(target);
    }

    @Override
    @Transactional
    public void removeSkill(Long skillId) {
        resumeSkillRepository.deleteById(skillId);
    }
}

