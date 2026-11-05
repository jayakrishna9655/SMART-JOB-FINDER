package com.smartjobfinder.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobDescriptionSectionsTest {

    @Test
    @DisplayName("Should treat a nice-to-have section as optional until the next heading")
    void testOptionalSection() {
        JobDescriptionSections.Sections sections = JobDescriptionSections.split("""
                Requirements:
                Java and Spring Boot
                Nice to have:
                Kafka
                Kubernetes
                Responsibilities
                Build MySQL services
                """);

        assertTrue(sections.required().contains("Java"));
        assertTrue(sections.required().contains("MySQL"));
        assertTrue(sections.optional().contains("Kafka"));
        assertTrue(sections.optional().contains("Kubernetes"));
        assertFalse(sections.required().contains("Kafka"));
    }

    @Test
    @DisplayName("Should treat a single sentence marked optional as optional")
    void testOptionalSentence() {
        JobDescriptionSections.Sections sections = JobDescriptionSections.split(
                "Strong Java is required. Docker is a plus. AWS experience preferred.");

        assertTrue(sections.required().contains("Java"));
        assertTrue(sections.optional().contains("Docker"));
        assertTrue(sections.optional().contains("AWS"));
    }

    @Test
    @DisplayName("Should treat an unmarked description as fully required")
    void testNoOptionalParts() {
        JobDescriptionSections.Sections sections = JobDescriptionSections.split("Java, Spring Boot and Kafka.");

        assertTrue(sections.required().contains("Kafka"));
        assertTrue(sections.optional().isEmpty());
    }
}
