package com.smartjobfinder.service.resume;

import com.smartjobfinder.dto.SkillDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class SkillExtractionService {

    private static final Logger log = LoggerFactory.getLogger(SkillExtractionService.class);

    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,6}", Pattern.CASE_INSENSITIVE);

    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "(?:(?:\\+?91[\\-\\s]?)?[6-9]\\d{9})|(?:\\(?\\d{3}\\)?[\\-\\s]?\\d{3}[\\-\\s]?\\d{4})");

    private static final Pattern EXP_YEARS_PATTERN = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*\\+?\\s*(?:years?|yrs?)(?:\\s*(?:of)?\\s*experience)?", Pattern.CASE_INSENSITIVE);

    private static final Pattern EDUCATION_PATTERN = Pattern.compile(
            "(?i)\\b(B\\.?E\\.?|B\\.?Tech\\.?|M\\.?Tech\\.?|M\\.?C\\.?A\\.?|B\\.?C\\.?A\\.?|B\\.?Sc\\.?|M\\.?Sc\\.?|Bachelor(?:'s)?(?:\\s+of\\s+[A-Za-z]+)?|Master(?:'s)?(?:\\s+of\\s+[A-Za-z]+)?)\\b");

    private static final Pattern CERTIFICATION_PATTERN = Pattern.compile(
            "(?i)\\b(AWS\\s+Certified[A-Za-z\\s-]*|Oracle\\s+Certified[A-Za-z\\s-]*|Spring\\s+Professional|Java\\s+SE\\s+\\d+\\s+Certified|CKAD|CKA|Azure\\s+Fundamentals)\\b");

    private final SkillDictionary skillDictionary;

    public SkillExtractionService(SkillDictionary skillDictionary) {
        this.skillDictionary = skillDictionary;
    }

    public Set<SkillDefinition> extractSkills(String text) {
        if (text == null || text.isBlank()) {
            return Collections.emptySet();
        }

        Set<SkillDefinition> matchedSkills = new LinkedHashSet<>();
        Map<SkillDefinition, List<Pattern>> compiledPatterns = skillDictionary.getCompiledPatterns();

        for (Map.Entry<SkillDefinition, List<Pattern>> entry : compiledPatterns.entrySet()) {
            SkillDefinition skill = entry.getKey();
            List<Pattern> patterns = entry.getValue();

            for (Pattern pattern : patterns) {
                if (pattern.matcher(text).find()) {
                    matchedSkills.add(skill);
                    break;
                }
            }
        }

        log.debug("Extracted {} skills from text", matchedSkills.size());
        return matchedSkills;
    }

    public Optional<String> extractEmail(String text) {
        if (text == null) return Optional.empty();
        Matcher matcher = EMAIL_PATTERN.matcher(text);
        if (matcher.find()) {
            return Optional.of(matcher.group().trim());
        }
        return Optional.empty();
    }

    public Optional<String> extractPhone(String text) {
        if (text == null) return Optional.empty();
        Matcher matcher = PHONE_PATTERN.matcher(text);
        if (matcher.find()) {
            return Optional.of(matcher.group().trim());
        }
        return Optional.empty();
    }

    public Optional<BigDecimal> extractExperienceYears(String text) {
        if (text == null) return Optional.empty();
        Matcher matcher = EXP_YEARS_PATTERN.matcher(text);
        if (matcher.find()) {
            try {
                String val = matcher.group(1);
                return Optional.of(new BigDecimal(val));
            } catch (Exception ignored) {
            }
        }
        return Optional.empty();
    }

    public List<String> extractEducation(String text) {
        if (text == null) return Collections.emptyList();
        List<String> list = new ArrayList<>();
        Matcher matcher = EDUCATION_PATTERN.matcher(text);
        while (matcher.find()) {
            String degree = matcher.group().trim();
            if (!list.contains(degree)) {
                list.add(degree);
            }
        }
        return list;
    }

    public List<String> extractCertifications(String text) {
        if (text == null) return Collections.emptyList();
        List<String> list = new ArrayList<>();
        Matcher matcher = CERTIFICATION_PATTERN.matcher(text);
        while (matcher.find()) {
            String cert = matcher.group().trim();
            if (!list.contains(cert)) {
                list.add(cert);
            }
        }
        return list;
    }
}

