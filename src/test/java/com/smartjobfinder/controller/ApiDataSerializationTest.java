package com.smartjobfinder.controller;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.dto.MatchResultDto;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.enums.TriggerType;
import com.smartjobfinder.repository.JobPostingRepository;
import com.smartjobfinder.repository.ScanRunRepository;
import com.smartjobfinder.service.storage.JobStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiDataSerializationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JobStorageService jobStorageService;

    @Autowired
    private ScanRunRepository scanRunRepository;

    @Autowired
    private JobPostingRepository jobPostingRepository;

    private ScanRun scanRun;
    private DiscoveredJobDto dto;

    @BeforeEach
    void setUp() {
        scanRun = scanRunRepository.save(new ScanRun(TriggerType.MANUAL));

        String id = UUID.randomUUID().toString();
        dto = new DiscoveredJobDto();
        dto.setExternalJobId(id);
        dto.setTitle("Java Backend Developer");
        dto.setCompany("Acme " + id);
        dto.setLocation("Chennai");
        dto.setJobDescription("Java and Spring Boot backend role with REST APIs.");
        dto.setPostedAt(LocalDateTime.now());
        dto.setOriginalUrl("https://example.com/jobs/" + id);
        dto.setNormalizedUrl("https://example.com/jobs/" + id);
        dto.setSource(JobSourceType.LEVER);
        dto.setDescriptionStatus(DescriptionStatus.DESCRIPTION_AVAILABLE);
    }

    private MatchResultDto match(MatchStatus status, List<String> matched, List<String> missing) {
        MatchResultDto result = new MatchResultDto();
        result.setMatchScore(new BigDecimal("91"));
        result.setMatchStatus(status);
        result.setMatchedSkills(matched);
        result.setMissingSkills(missing);
        result.setExplanation("test");
        return result;
    }

    @Test
    @DisplayName("Job endpoints serialize stored jobs and their skills")
    void testJobEndpointsWithData() throws Exception {
        JobPosting saved = jobStorageService.saveOrUpdateJob(
                dto, match(MatchStatus.QUALIFIED, List.of("Java"), List.of("Docker")), scanRun);

        mockMvc.perform(get("/api/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(saved.getId().intValue())));
        mockMvc.perform(get("/api/jobs/matched"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(saved.getId().intValue())));
        mockMvc.perform(get("/api/jobs/" + saved.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skillMatches[*].skillName", hasItem("Docker")));
    }

    @Test
    @DisplayName("Near miss endpoint lists near miss jobs")
    void testNearMissEndpoint() throws Exception {
        JobPosting saved = jobStorageService.saveOrUpdateJob(
                dto, match(MatchStatus.NEAR_MISS, List.of("Java"), List.of("Docker")), scanRun);

        mockMvc.perform(get("/api/jobs/near-miss"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(saved.getId().intValue())));
    }

    @Test
    @DisplayName("Scan history serializes after a scan run exists")
    void testScanHistoryWithData() throws Exception {
        mockMvc.perform(get("/api/scan/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(scanRun.getId().intValue())));
    }

    @Test
    @DisplayName("Rescoring a stored job replaces its status and skill matches")
    void testRescoreExistingJob() throws Exception {
        jobStorageService.saveOrUpdateJob(
                dto, match(MatchStatus.NOT_QUALIFIED, List.of(), List.of("Java", "Docker")), scanRun);

        JobPosting rescored = jobStorageService.saveOrUpdateJob(
                dto, match(MatchStatus.QUALIFIED, List.of("Java"), List.of()), scanRun);

        assertEquals(MatchStatus.QUALIFIED, jobPostingRepository.findById(rescored.getId()).orElseThrow().getMatchStatus());
        mockMvc.perform(get("/api/jobs/" + rescored.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skillMatches.length()").value(1))
                .andExpect(jsonPath("$.skillMatches[0].skillName").value("Java"));
    }
}
