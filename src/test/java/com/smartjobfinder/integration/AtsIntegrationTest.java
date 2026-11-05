package com.smartjobfinder.integration;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.integration.greenhouse.GreenhouseJobSource;
import com.smartjobfinder.integration.lever.LeverJobSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AtsIntegrationTest {

    @Test
    @DisplayName("Should parse Greenhouse JSON API payload")
    void testGreenhousePayloadParsing() throws Exception {
        String json = """
                {
                  "jobs": [
                    {
                      "id": 4123456,
                      "title": "Senior Java Backend Engineer",
                      "location": { "name": "Chennai, India" },
                      "absolute_url": "https://boards.greenhouse.io/acme/jobs/4123456",
                      "content": "&lt;p&gt;Looking for Java, Spring Boot, and Microservices experts.&lt;/p&gt;",
                      "updated_at": "2026-10-30T10:00:00Z"
                    }
                  ]
                }
                """;

        GreenhouseJobSource source = new GreenhouseJobSource(null, false, java.util.List.of());
        List<DiscoveredJobDto> jobs = source.parseGreenhousePayload(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), "Acme Corp");

        assertEquals(1, jobs.size());
        DiscoveredJobDto job = jobs.get(0);
        assertEquals("4123456", job.getExternalJobId());
        assertEquals("Senior Java Backend Engineer", job.getTitle());
        assertEquals("Acme Corp", job.getCompany());
        assertEquals("Chennai, India", job.getLocation());
        assertEquals(JobSourceType.GREENHOUSE, job.getSource());
        assertEquals(DescriptionStatus.DESCRIPTION_AVAILABLE, job.getDescriptionStatus());
        assertTrue(job.getJobDescription().contains("Spring Boot"));
        assertFalse(job.getJobDescription().contains("<p>"), "description should have no HTML tags");
    }

    @Test
    @DisplayName("Should parse Lever JSON API payload")
    void testLeverPayloadParsing() throws Exception {
        String json = """
                [
                  {
                    "id": "lever-7890",
                    "text": "Java Full Stack Developer",
                    "hostedUrl": "https://jobs.lever.co/techcorp/lever-7890",
                    "descriptionPlain": "Develop backend microservices with Spring Boot and JPA.",
                    "categories": {
                      "location": "Remote India",
                      "commitment": "Full-time"
                    },
                    "createdAt": 1793361600000
                  }
                ]
                """;

        LeverJobSource source = new LeverJobSource(null, false, java.util.List.of());
        List<DiscoveredJobDto> jobs = source.parseLeverPayload(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), "TechCorp");

        assertEquals(1, jobs.size());
        DiscoveredJobDto job = jobs.get(0);
        assertEquals("lever-7890", job.getExternalJobId());
        assertEquals("Java Full Stack Developer", job.getTitle());
        assertEquals("TechCorp", job.getCompany());
        assertEquals("Remote India", job.getLocation());
        assertEquals(JobSourceType.LEVER, job.getSource());
        assertEquals(DescriptionStatus.DESCRIPTION_AVAILABLE, job.getDescriptionStatus());
        assertTrue(job.getJobDescription().contains("Spring Boot"));
    }

    @Test
    @DisplayName("Should use first_published converted to Indian time as the posting date")
    void testGreenhousePostedAtUsesFirstPublished() throws Exception {
        String json = """
                {"jobs": [{"id": 1, "title": "Java Developer", "absolute_url": "https://example.com/1",
                           "first_published": "2026-10-28T12:00:00-04:00",
                           "updated_at": "2026-10-30T12:00:00-04:00"}]}
                """;

        List<DiscoveredJobDto> jobs = new GreenhouseJobSource(null, false, java.util.List.of()).parseGreenhousePayload(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), "Acme");

        assertEquals(LocalDateTime.of(2026, 10, 28, 21, 30), jobs.get(0).getPostedAt());
    }

    @Test
    @DisplayName("Should leave the posting date empty when a source does not give one")
    void testMissingDatesStayEmpty() throws Exception {
        String greenhouse = """
                {"jobs": [{"id": 1, "title": "Java Developer", "absolute_url": "https://example.com/1",
                           "updated_at": "2026-10-30T12:00:00-04:00"}]}
                """;
        String lever = """
                [{"id": "a", "text": "Java Developer", "hostedUrl": "https://example.com/a"}]
                """;

        assertNull(new GreenhouseJobSource(null, false, java.util.List.of()).parseGreenhousePayload(
                new ByteArrayInputStream(greenhouse.getBytes(StandardCharsets.UTF_8)), "Acme").get(0).getPostedAt());
        assertNull(new LeverJobSource(null, false, java.util.List.of()).parseLeverPayload(
                new ByteArrayInputStream(lever.getBytes(StandardCharsets.UTF_8)), "Acme").get(0).getPostedAt());
    }

    @Test
    @DisplayName("Should include Lever's requirement lists and extra section in the description")
    void testLeverFullDescription() throws Exception {
        String json = """
                [{"id": "a", "text": "Java Developer", "hostedUrl": "https://example.com/a",
                  "descriptionPlain": "About the role.",
                  "lists": [{"text": "Requirements", "content": "<li>Java</li><li>Spring Boot</li>"}],
                  "additionalPlain": "Benefits and more."}]
                """;

        String description = new LeverJobSource(null, false, java.util.List.of()).parseLeverPayload(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), "Acme").get(0).getJobDescription();

        assertEquals("About the role.\nRequirements\nJava\nSpring Boot\nBenefits and more.", description);
    }
}
