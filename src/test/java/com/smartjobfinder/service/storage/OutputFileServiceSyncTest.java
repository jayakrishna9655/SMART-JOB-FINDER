package com.smartjobfinder.service.storage;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.MatchResultDto;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.entity.JobSkillMatch;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.enums.WorkMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutputFileServiceSyncTest {

    @TempDir
    Path tempDir;

    private JobFinderProperties properties;
    private OutputFileService service;

    @BeforeEach
    void setUp() {
        properties = new JobFinderProperties();
        properties.getOutput().setDirectory(tempDir.toString());
        properties.getOutput().setMatchedFile(tempDir.resolve("matched_jobs.txt").toString());
        properties.getOutput().setManualReviewFile(tempDir.resolve("manual_review_jobs.txt").toString());
        properties.getOutput().setNearMissFile(tempDir.resolve("near_miss_jobs.txt").toString());
        properties.getOutput().setCsvFile(tempDir.resolve("all_scanned_jobs.csv").toString());
        properties.getOutput().setSummaryFile(tempDir.resolve("scan_summary.txt").toString());
        service = new OutputFileService(properties);
    }

    @Test
    @DisplayName("Should remove stale manual-review entry on status change, preserve qualified jobs and prevent duplicates")
    void testRemovesStaleManualReviewAndPreservesQualified() throws Exception {
        JobPosting qualifiedKeep = job(1L, "Java Backend Engineer", "Keep Corp", "Chennai",
                "https://www.linkedin.com/jobs/view/100001", MatchStatus.QUALIFIED,
                DescriptionStatus.DESCRIPTION_AVAILABLE, "94");
        JobPosting manualToReject = job(2L, "Manual Job", "Unknown Company", "Location Unspecified",
                "https://www.linkedin.com/jobs/view/200002?trk=a", MatchStatus.NEEDS_MANUAL_REVIEW,
                DescriptionStatus.NEEDS_MANUAL_REVIEW, "0");
        JobPosting manualStay = job(3L, "Second Manual", "Stay Corp", "Chennai",
                "https://www.linkedin.com/jobs/view/300003", MatchStatus.NEEDS_MANUAL_REVIEW,
                DescriptionStatus.NEEDS_MANUAL_REVIEW, "0");

        service.recordJobEvaluation(qualifiedKeep, result("94", MatchStatus.QUALIFIED, List.of("Java"), List.of()));
        service.recordJobEvaluation(manualToReject, result("0", MatchStatus.NEEDS_MANUAL_REVIEW, List.of(), List.of()));
        service.recordJobEvaluation(manualStay, result("0", MatchStatus.NEEDS_MANUAL_REVIEW, List.of(), List.of()));

        // Transition manualToReject -> REJECTED and update manualStay company name
        manualToReject.setCompany("Resolved Real Co");
        manualToReject.setMatchStatus(MatchStatus.REJECTED);
        manualToReject.setDescriptionStatus(DescriptionStatus.DESCRIPTION_AVAILABLE);
        manualToReject.setMatchScore(new BigDecimal("35"));
        manualToReject.setOriginalUrl("https://www.linkedin.com/jobs/view/200002?trk=b");
        service.recordJobEvaluation(manualToReject, result("35", MatchStatus.REJECTED, List.of(), List.of("Docker")));

        manualStay.setCompany("Updated Stay Corp");
        service.recordJobEvaluation(manualStay, result("0", MatchStatus.NEEDS_MANUAL_REVIEW, List.of(), List.of()));

        // Re-record qualifiedKeep to ensure no duplicate entry in matched_jobs.txt
        service.recordJobEvaluation(qualifiedKeep, result("94", MatchStatus.QUALIFIED, List.of("Java"), List.of()));

        String manualTxt = Files.readString(Path.of(properties.getOutput().getManualReviewFile()));
        assertFalse(manualTxt.contains("Unknown Company"));
        assertFalse(manualTxt.contains("Manual Job"));
        assertFalse(manualTxt.contains("200002"));
        assertTrue(manualTxt.contains("1. Second Manual"));
        assertTrue(manualTxt.contains("Updated Stay Corp"));
        assertFalse(manualTxt.contains("2. Second Manual"));

        String matchedTxt = Files.readString(Path.of(properties.getOutput().getMatchedFile()));
        assertTrue(matchedTxt.contains("1. Java Backend Engineer"));
        assertEquals(1, matchedTxt.split("https://www\\.linkedin\\.com/jobs/view/100001", -1).length - 1);

        OutputFileService.CsvReadResult csv = service.readCsvRows(Path.of(properties.getOutput().getCsvFile()));
        assertEquals(3, csv.rows().size());
        String[] updatedCsvRow = csv.rows().get("https://www.linkedin.com/jobs/view/200002");
        assertEquals("Resolved Real Co", updatedCsvRow[2]);
        assertEquals("REJECTED", updatedCsvRow[7]);
    }

    @Test
    @DisplayName("Should handle commas, escaped quotes, fake delimiter sequence and newlines with OpenCSV CSVReader")
    void testCsvHandlesCommasQuotesAndMultilineFields() {
        JobPosting tricky = job(
                10L,
                "Senior \"Java\",\"Spring\"\nBackend Engineer",
                "Acme, Cloud & Co.",
                "Chennai, Tamil Nadu, India",
                "https://www.linkedin.com/jobs/view/999001?trk=email",
                MatchStatus.QUALIFIED,
                DescriptionStatus.DESCRIPTION_AVAILABLE,
                "95"
        );
        service.recordJobEvaluation(tricky, result("95", MatchStatus.QUALIFIED, List.of("Java"), List.of()));

        // Evaluate same job again via different tracking query param to prove OpenCSV parses existing URL cleanly
        tricky.setOriginalUrl("https://www.linkedin.com/jobs/view/999001?trk=other");
        tricky.setMatchScore(new BigDecimal("96"));
        service.recordJobEvaluation(tricky, result("96", MatchStatus.QUALIFIED, List.of("Java"), List.of()));

        OutputFileService.CsvReadResult csv = service.readCsvRows(Path.of(properties.getOutput().getCsvFile()));
        assertFalse(csv.hadDuplicates());
        assertEquals(1, csv.rows().size());
        String[] row = csv.rows().get("https://www.linkedin.com/jobs/view/999001");
        assertEquals("Senior \"Java\",\"Spring\"\nBackend Engineer", row[1]);
        assertEquals("Acme, Cloud & Co.", row[2]);
        assertEquals("Chennai, Tamil Nadu, India", row[3]);
        assertEquals("96", row[6]);
    }

    @Test
    @DisplayName("Full syncOutputs should purge stale manual-review entries and rebuild matched, near-miss and CSV from DB")
    void testFullDbSyncPurgesStaleOutputs() throws Exception {
        // Pre-populate stale files before sync
        JobPosting oldManual = job(20L, "Stale Old Title", "Unknown Company", "Unknown",
                "https://www.linkedin.com/jobs/view/777111", MatchStatus.NEEDS_MANUAL_REVIEW,
                DescriptionStatus.NEEDS_MANUAL_REVIEW, "0");
        service.recordJobEvaluation(oldManual, result("0", MatchStatus.NEEDS_MANUAL_REVIEW, List.of(), List.of()));

        JobPosting dbQualified = job(20L, "Clean Java Backend Role", "GoodTech", "Chennai",
                "https://www.linkedin.com/jobs/view/777111", MatchStatus.QUALIFIED,
                DescriptionStatus.DESCRIPTION_AVAILABLE, "93");
        dbQualified.getSkillMatches().add(new JobSkillMatch(dbQualified, "Java", true, true, 1));
        dbQualified.getSkillMatches().add(new JobSkillMatch(dbQualified, "Spring Boot", true, true, 1));

        JobPosting dbNearMiss = job(21L, "Java Near Miss Role", "AlmostCo", "Remote India",
                "https://www.linkedin.com/jobs/view/777222", MatchStatus.NEAR_MISS,
                DescriptionStatus.DESCRIPTION_AVAILABLE, "82");
        dbNearMiss.getSkillMatches().add(new JobSkillMatch(dbNearMiss, "Kafka", false, false, 1));

        service.syncOutputs(List.of(dbQualified, dbNearMiss));

        String manualTxt = Files.readString(Path.of(properties.getOutput().getManualReviewFile()));
        assertFalse(manualTxt.contains("Unknown Company"));
        assertFalse(manualTxt.contains("777111"));
        assertTrue(manualTxt.contains("No jobs currently in this list."));

        String matchedTxt = Files.readString(Path.of(properties.getOutput().getMatchedFile()));
        assertTrue(matchedTxt.contains("Clean Java Backend Role"));
        assertTrue(matchedTxt.contains("Java, Spring Boot"));

        String nearMissTxt = Files.readString(Path.of(properties.getOutput().getNearMissFile()));
        assertTrue(nearMissTxt.contains("Java Near Miss Role"));
        assertTrue(nearMissTxt.contains("Kafka"));

        OutputFileService.CsvReadResult csv = service.readCsvRows(Path.of(properties.getOutput().getCsvFile()));
        assertEquals(2, csv.rows().size());
        assertEquals("GoodTech", csv.rows().get("https://www.linkedin.com/jobs/view/777111")[2]);
        assertEquals("QUALIFIED", csv.rows().get("https://www.linkedin.com/jobs/view/777111")[7]);
    }

    private static JobPosting job(Long id, String title, String company, String location, String url,
                                  MatchStatus status, DescriptionStatus descStatus, String score) {
        JobPosting job = new JobPosting();
        job.setId(id);
        job.setTitle(title);
        job.setCompany(company);
        job.setLocation(location);
        job.setWorkMode(WorkMode.HYBRID);
        job.setOriginalUrl(url);
        job.setNormalizedUrl(com.smartjobfinder.util.UrlNormalizationUtils.normalizeUrl(url));
        job.setMatchStatus(status);
        job.setDescriptionStatus(descStatus);
        job.setMatchScore(new BigDecimal(score));
        job.setSource("LINKEDIN_EMAIL");
        return job;
    }

    private static MatchResultDto result(String score, MatchStatus status, List<String> matched, List<String> missing) {
        MatchResultDto dto = new MatchResultDto();
        dto.setMatchScore(new BigDecimal(score));
        dto.setMatchStatus(status);
        dto.setMatchedSkills(matched);
        dto.setMissingSkills(missing);
        return dto;
    }
}
