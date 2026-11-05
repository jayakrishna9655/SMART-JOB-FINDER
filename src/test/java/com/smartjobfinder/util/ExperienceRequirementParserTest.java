package com.smartjobfinder.util;

import com.smartjobfinder.util.ExperienceRequirementParser.ExperienceRange;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ExperienceRequirementParserTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Requires 8+ years of Java | 8",
            "Minimum 10 years experience | 10",
            "5 yrs Spring Boot | 5",
            "4-7 years of Java | 4",
            "4 – 7 years of Java | 4",
            "1.5 years of Java | 1.5",
            "Founded 20-25 years ago. 1-2 years Java | 1",
            "2+ years of Java, 6+ years overall | 6",
            "3+ years of Java. 8+ years of AWS is preferred. | 3"
    })
    @DisplayName("Should read the strictest real requirement")
    void testRequirementFound(String text, double expectedMin) {
        ExperienceRange range = ExperienceRequirementParser.parse(text).orElseThrow();
        assertEquals(expectedMin, range.min());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Our company has grown for over 20 years",
            "A 4 year degree in computer science",
            "Up to 5 years of experience",
            "No experience needed"
    })
    @DisplayName("Should ignore numbers that are not experience requirements")
    void testNotARequirement(String text) {
        assertFalse(ExperienceRequirementParser.parse(text).isPresent());
    }
}
