package com.smartjobfinder.service.resume;

import com.smartjobfinder.dto.SkillDefinition;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class SkillExtractionServiceTest {

    private static SkillExtractionService service;

    @BeforeAll
    static void init() {
        SkillDictionary dictionary = new SkillDictionary();
        dictionary.init();
        service = new SkillExtractionService(dictionary);
    }

    @Test
    @DisplayName("Should extract exact and synonym technical skills")
    void testExtractTechnicalSkills() {
        String text = """
                Experienced Java Backend Developer with 1.5 years experience.
                Proficient in Spring-Boot, Spring MVC, Microservices, Hibernate and RESTful APIs.
                Hands on with MySQL, Docker, and Git.
                """;

        Set<SkillDefinition> skills = service.extractSkills(text);
        Set<String> names = skills.stream().map(SkillDefinition::getName).collect(Collectors.toSet());

        assertTrue(names.contains("Java"), "Should contain Java");
        assertTrue(names.contains("Spring Boot"), "Should contain Spring Boot from synonym Spring-Boot");
        assertTrue(names.contains("Spring MVC"), "Should contain Spring MVC");
        assertTrue(names.contains("Microservices"), "Should contain Microservices");
        assertTrue(names.contains("Hibernate"), "Should contain Hibernate");
        assertTrue(names.contains("REST APIs"), "Should contain REST APIs from RESTful APIs");
        assertTrue(names.contains("MySQL"), "Should contain MySQL");
        assertTrue(names.contains("Docker"), "Should contain Docker");
        assertTrue(names.contains("Git"), "Should contain Git");
    }

    @Test
    @DisplayName("Should not extract unrelated skills with boundary check")
    void testBoundarySafety() {
        String text = "We are seeking a JavaScript developer with knowledge of Python and C++.";
        Set<SkillDefinition> skills = service.extractSkills(text);
        Set<String> names = skills.stream().map(SkillDefinition::getName).collect(Collectors.toSet());

        // Java should not match inside JavaScript!
        assertFalse(names.contains("Java"), "Java should not match inside JavaScript");
    }

    @Test
    @DisplayName("Should extract candidate contact and experience metadata")
    void testMetadataExtraction() {
        String text = """
                Arun Kumar
                Email: arun.kumar@example.com
                Phone: +91 9876543210
                Education: B.Tech in Computer Science
                Certifications: AWS Certified Developer - Associate
                Total Experience: 1.5 years of experience in Java development.
                """;

        Optional<String> email = service.extractEmail(text);
        Optional<String> phone = service.extractPhone(text);
        Optional<BigDecimal> exp = service.extractExperienceYears(text);
        List<String> education = service.extractEducation(text);
        List<String> certs = service.extractCertifications(text);

        assertTrue(email.isPresent());
        assertEquals("arun.kumar@example.com", email.get());

        assertTrue(phone.isPresent());
        assertTrue(phone.get().contains("9876543210"));

        assertTrue(exp.isPresent());
        assertEquals(new BigDecimal("1.5"), exp.get());

        assertFalse(education.isEmpty());
        assertTrue(education.stream().anyMatch(e -> e.contains("B.Tech")));

        assertFalse(certs.isEmpty());
        assertTrue(certs.stream().anyMatch(c -> c.contains("AWS Certified")));
    }
}

