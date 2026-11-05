package com.smartjobfinder.service.storage;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.MatchResultDto;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.enums.ScanStatus;
import com.smartjobfinder.enums.TriggerType;
import com.smartjobfinder.enums.WorkMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutputFileServiceTest {

    private OutputFileService service;
    private JobFinderProperties properties;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        properties = new JobFinderProperties();
        properties.getOutput().setDirectory(tempDir.toString());
        properties.getOutput().setMatchedFile(tempDir.resolve("matched_jobs.txt").toString());
        properties.getOutput().setManualReviewFile(tempDir.resolve("manual_review_jobs.txt").toString());
        properties.getOutput().setCsvFile(tempDir.resolve("all_scanned_jobs.csv").toString());
        properties.getOutput().setSummaryFile(tempDir.resolve("scan_summary.txt").toString());

        service = new OutputFileService(properties);
    }

    private JobPosting createSampleJob(Long id, String title, String company, MatchStatus status, BigDecimal score, String url) {
        JobPosting job = new JobPosting();
        job.setDescriptionStatus(com.smartjobfinder.enums.DescriptionStatus.DESCRIPTION_AVAILABLE);
        job.setId(id);
        job.setTitle(title);
        job.setCompany(company);
        job.setLocation("Chennai");
        job.setWorkMode(WorkMode.HYBRID);
        job.setExperienceRequired("1-3 Years");
        job.setMatchStatus(status);
        job.setMatchScore(score);
        job.setOriginalUrl(url);
        job.setNormalizedUrl(url);
        job.setSource("LinkedIn Job Alert");
        job.setPostedAt(LocalDateTime.now().minusHours(3));
        return job;
    }

    @Test
    @DisplayName("Should write qualified job to matched_jobs.txt in exact specified layout")
    void testWriteMatchedJob() throws Exception {
        JobPosting job = createSampleJob(1L, "Java Backend Developer", "ABC Technologies",
                MatchStatus.QUALIFIED, new BigDecimal("94"), "https://www.linkedin.com/jobs/view/123456");

        MatchResultDto matchResult = new MatchResultDto();
        matchResult.setMatchScore(new BigDecimal("94"));
        matchResult.setMatchStatus(MatchStatus.QUALIFIED);
        matchResult.setMatchedSkills(List.of("Java", "Spring Boot", "REST API", "MySQL"));
        matchResult.setMissingSkills(List.of("AWS"));

        service.recordJobEvaluation(job, matchResult);

        Path matchedFile = Path.of(properties.getOutput().getMatchedFile());
        assertTrue(Files.exists(matchedFile));

        String content = Files.readString(matchedFile);
        assertTrue(content.contains("SMART JOB FINDER"));
        assertTrue(content.contains("MATCHED JOBS"));
        assertTrue(content.contains("1. Java Backend Developer"));
        assertTrue(content.contains("Company: ABC Technologies"));
        assertTrue(content.contains("Location: Chennai"));
        assertTrue(content.contains("Match Score: 94%"));
        assertTrue(content.contains("Matched Skills:\nJava, Spring Boot, REST API, MySQL"));
        assertTrue(content.contains("Missing Skills:\nAWS"));
        assertTrue(content.contains("Job URL:\nhttps://www.linkedin.com/jobs/view/123456"));
    }

    @Test
    @DisplayName("Should prevent writing duplicate URLs to matched_jobs.txt")
    void testPreventDuplicateUrlInTextFile() throws Exception {
        JobPosting job = createSampleJob(1L, "Java Backend Developer", "ABC Technologies",
                MatchStatus.QUALIFIED, new BigDecimal("94"), "https://www.linkedin.com/jobs/view/123456");

        MatchResultDto matchResult = new MatchResultDto();
        matchResult.setMatchedSkills(List.of("Java"));
        matchResult.setMissingSkills(List.of());

        // Call twice with the same job
        service.recordJobEvaluation(job, matchResult);
        service.recordJobEvaluation(job, matchResult);

        Path matchedFile = Path.of(properties.getOutput().getMatchedFile());
        String content = Files.readString(matchedFile);

        // URL should only appear once
        int firstIndex = content.indexOf("https://www.linkedin.com/jobs/view/123456");
        int lastIndex = content.lastIndexOf("https://www.linkedin.com/jobs/view/123456");
        assertEquals(firstIndex, lastIndex, "Duplicate URL must not be written to matched_jobs.txt");
    }

    @Test
    @DisplayName("Should write manual review job to manual_review_jobs.txt")
    void testWriteManualReviewJob() throws Exception {
        JobPosting job = createSampleJob(2L, "Spring Boot Developer", "XYZ Corp",
                MatchStatus.NEEDS_MANUAL_REVIEW, new BigDecimal("85"), "https://www.linkedin.com/jobs/view/789012");

        MatchResultDto matchResult = new MatchResultDto();
        matchResult.setMatchedSkills(List.of("Spring Boot"));
        matchResult.setMissingSkills(List.of("Docker"));

        service.recordJobEvaluation(job, matchResult);

        Path reviewFile = Path.of(properties.getOutput().getManualReviewFile());
        assertTrue(Files.exists(reviewFile));

        String content = Files.readString(reviewFile);
        assertTrue(content.contains("MANUAL REVIEW JOBS"));
        assertTrue(content.contains("Spring Boot Developer"));
    }

    @Test
    @DisplayName("Should record all scanned jobs in all_scanned_jobs.csv")
    void testRecordAllJobsInCsv() throws Exception {
        JobPosting job1 = createSampleJob(1L, "Java Backend Developer", "ABC Corp",
                MatchStatus.QUALIFIED, new BigDecimal("94"), "https://www.linkedin.com/jobs/view/111");
        JobPosting job2 = createSampleJob(2L, "Python Developer", "Data Corp",
                MatchStatus.REJECTED, new BigDecimal("40"), "https://www.linkedin.com/jobs/view/222");

        MatchResultDto mr = new MatchResultDto();
        service.recordJobEvaluation(job1, mr);
        service.recordJobEvaluation(job2, mr);

        Path csvFile = Path.of(properties.getOutput().getCsvFile());
        assertTrue(Files.exists(csvFile));

        List<String> lines = Files.readAllLines(csvFile);
        assertTrue(lines.size() >= 3); // Header + 2 jobs
        assertTrue(lines.get(0).contains("ID"));
        assertTrue(lines.get(0).contains("Title"));
        assertTrue(lines.stream().anyMatch(l -> l.contains("Java Backend Developer") && l.contains("QUALIFIED")));
        assertTrue(lines.stream().anyMatch(l -> l.contains("Python Developer") && l.contains("REJECTED")));
    }

    @Test
    @DisplayName("Should write scan summary file atomically")
    void testWriteScanSummary() throws Exception {
        ScanRun scanRun = new ScanRun(TriggerType.SCHEDULED);
        scanRun.setId(101L);
        scanRun.setStatus(ScanStatus.COMPLETED);
        scanRun.setJobsDiscovered(15);
        scanRun.setJobsQualified(2);
        scanRun.setJobsManualReview(3);
        scanRun.setJobsRejected(10);
        scanRun.setDuplicatesSkipped(5);
        scanRun.setCompletedAt(LocalDateTime.now());

        service.writeScanSummary(scanRun);

        Path summaryFile = Path.of(properties.getOutput().getSummaryFile());
        assertTrue(Files.exists(summaryFile));

        String content = Files.readString(summaryFile);
        assertTrue(content.contains("SMART JOB FINDER — SCAN RUN SUMMARY"));
        assertTrue(content.contains("Scan Run ID:        101"));
        assertTrue(content.contains("Discovered Jobs:    15"));
        assertTrue(content.contains("Qualified (>= 90%): 2"));
    }
}

