package com.smartjobfinder.service.storage;

import com.opencsv.CSVWriter;
import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.MatchResultDto;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.MatchStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class OutputFileService {

    private static final Logger log = LoggerFactory.getLogger(OutputFileService.class);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss");

    private final JobFinderProperties properties;

    public OutputFileService(JobFinderProperties properties) {
        this.properties = properties;
    }

    public synchronized void recordJobEvaluation(JobPosting job, MatchResultDto matchResult) {
        ensureOutputDirectoryExists();

        // 1. If Qualified (>=90%) on a full description, record in matched_jobs.txt
        if (job.getMatchStatus() == MatchStatus.QUALIFIED && job.getDescriptionStatus() == DescriptionStatus.DESCRIPTION_AVAILABLE) {
            appendJobToTextFile(properties.getOutput().getMatchedFile(), "MATCHED JOBS", job, matchResult);
        }

        // 2. If Needs Manual Review, record in manual_review_jobs.txt
        if (job.getMatchStatus() == MatchStatus.NEEDS_MANUAL_REVIEW) {
            appendJobToTextFile(properties.getOutput().getManualReviewFile(), "MANUAL REVIEW JOBS", job, matchResult);
        }

        // 3. If it only just missed the score, record in near_miss_jobs.txt
        if (job.getMatchStatus() == MatchStatus.NEAR_MISS) {
            appendJobToTextFile(properties.getOutput().getNearMissFile(), "NEAR MISS JOBS", job, matchResult);
        }

        // 4. Record all scanned jobs into all_scanned_jobs.csv
        appendJobToCsv(properties.getOutput().getCsvFile(), job);
    }

    public synchronized void writeScanSummary(ScanRun scanRun) {
        ensureOutputDirectoryExists();
        Path summaryPath = Paths.get(properties.getOutput().getSummaryFile());

        StringBuilder sb = new StringBuilder();
        sb.append("================================================\n");
        sb.append("SMART JOB FINDER — SCAN RUN SUMMARY\n");
        sb.append("================================================\n\n");
        sb.append("Scan Run ID:        ").append(scanRun.getId() != null ? scanRun.getId() : "N/A").append("\n");
        sb.append("Trigger Type:       ").append(scanRun.getTriggerType()).append("\n");
        sb.append("Status:             ").append(scanRun.getStatus()).append("\n");
        sb.append("Started At:         ").append(scanRun.getStartedAt() != null ? scanRun.getStartedAt().format(TIME_FORMATTER) : "N/A").append("\n");
        sb.append("Completed At:       ").append(scanRun.getCompletedAt() != null ? scanRun.getCompletedAt().format(TIME_FORMATTER) : "In Progress").append("\n\n");

        sb.append("--- JOB STATISTICS ---\n");
        sb.append("Gmail IDs Listed:   ").append(scanRun.getGmailIdsDiscovered()).append("\n");
        sb.append("Gmail Skipped:      ").append(scanRun.getGmailMessagesSkipped()).append(" (already processed)\n");
        sb.append("Gmail Fetched:      ").append(scanRun.getGmailMessagesFetched()).append("\n");
        sb.append("Gmail Processed:    ").append(scanRun.getGmailMessagesProcessed()).append("\n");
        sb.append("Gmail Still To Do:  ").append(scanRun.getGmailMessagesPending()).append("\n");
        sb.append("Full Requests:      ").append(scanRun.getGmailFullRequests())
                .append(" (about ").append(scanRun.getGmailQuotaUnits()).append(" quota units)\n");
        sb.append("Rate Limit Errors:  ").append(scanRun.getGmailRateLimitErrors()).append("\n");
        sb.append("Discovered Jobs:    ").append(scanRun.getJobsDiscovered()).append("\n");
        sb.append("From Greenhouse:    ").append(scanRun.getJobsEnrichedGreenhouse()).append("\n");
        sb.append("From Lever:         ").append(scanRun.getJobsEnrichedLever()).append("\n");
        sb.append("Recovered Jobs:     ").append(scanRun.getJobsRecovered()).append("\n");
        sb.append("No Description Yet: ").append(scanRun.getJobsAwaitingDescription()).append("\n");
        sb.append("Qualified (>= 90%): ").append(scanRun.getJobsQualified()).append("\n");
        sb.append("Near Misses:        ").append(scanRun.getJobsNearMiss()).append("\n");
        sb.append("Manual Review:      ").append(scanRun.getJobsManualReview()).append("\n");
        sb.append("Rejected:           ").append(scanRun.getJobsRejected()).append("\n");
        sb.append("Duplicates Skipped: ").append(scanRun.getDuplicatesSkipped()).append("\n");

        if (scanRun.getErrorMessage() != null) {
            sb.append("\nErrors / Notes:\n").append(scanRun.getErrorMessage()).append("\n");
        }
        sb.append("\n================================================\n");

        writeAtomically(summaryPath, sb.toString());
    }

    private void appendJobToTextFile(String filePathStr, String headerTitle, JobPosting job, MatchResultDto matchResult) {
        Path path = Paths.get(filePathStr);
        Set<String> existingUrls = readExistingUrlsFromTextFile(path);

        if (existingUrls.contains(job.getNormalizedUrl()) || existingUrls.contains(job.getOriginalUrl())) {
            log.debug("Job URL {} already present in {}, skipping text output append.",
                    job.getNormalizedUrl(), filePathStr);
            return;
        }

        boolean fileExists = Files.exists(path) && path.toFile().length() > 0;
        int nextIndex = countExistingJobs(path) + 1;

        StringBuilder sb = new StringBuilder();
        if (!fileExists) {
            sb.append("================================================\n");
            sb.append("SMART JOB FINDER\n");
            sb.append(headerTitle).append("\n");
            sb.append("================================================\n\n");
            sb.append("Date: ").append(LocalDateTime.now().format(DATE_FORMATTER)).append("\n\n");
        } else {
            sb.append("\n------------------------------------------------\n\n");
        }

        sb.append(nextIndex).append(". ").append(job.getTitle()).append("\n\n");
        sb.append("Company: ").append(job.getCompany()).append("\n");
        sb.append("Location: ").append(job.getLocation()).append("\n");
        sb.append("Work Mode: ").append(job.getWorkMode() != null ? job.getWorkMode() : "Unknown").append("\n");
        sb.append("Experience: ").append(job.getExperienceRequired() != null && !job.getExperienceRequired().isBlank() ?
                job.getExperienceRequired() : "Not specified").append("\n");
        sb.append("Match Score: ").append(job.getDescriptionStatus() == DescriptionStatus.DESCRIPTION_AVAILABLE
                ? String.format("%.0f%%", job.getMatchScore().doubleValue())
                : "Not scored (full description missing)").append("\n");
        sb.append("Description: ").append(job.getDescriptionStatus())
                .append(job.getDescriptionSource() != null ? " from " + job.getDescriptionSource() : "").append("\n");
        sb.append("Posted: ").append(formatRelativeTime(job.getPostedAt())).append("\n\n");

        sb.append("Matched Skills:\n");
        sb.append(matchResult.getMatchedSkills().isEmpty() ? "None\n" : String.join(", ", matchResult.getMatchedSkills()) + "\n\n");

        sb.append("Missing Skills:\n");
        sb.append(matchResult.getMissingSkills().isEmpty() ? "None\n" : String.join(", ", matchResult.getMissingSkills()) + "\n\n");

        sb.append("Salary:\n");
        sb.append(job.getSalaryInformation() != null && !job.getSalaryInformation().isBlank() ?
                job.getSalaryInformation() : "Not disclosed").append("\n\n");

        sb.append("Source:\n");
        sb.append(job.getSource()).append("\n\n");

        sb.append("Job URL:\n");
        sb.append(job.getOriginalUrl()).append("\n");

        safeAppendToFile(path, sb.toString());
    }

    private void appendJobToCsv(String filePathStr, JobPosting job) {
        Path path = Paths.get(filePathStr);
        Set<String> existingUrls = readExistingUrlsFromCsv(path);

        if (existingUrls.contains(job.getNormalizedUrl()) || existingUrls.contains(job.getOriginalUrl())) {
            return;
        }

        boolean fileExists = Files.exists(path) && path.toFile().length() > 0;
        try (FileWriter fw = new FileWriter(path.toFile(), StandardCharsets.UTF_8, true);
             CSVWriter csvWriter = new CSVWriter(fw)) {

            if (!fileExists) {
                // Header
                csvWriter.writeNext(new String[]{
                        "ID", "Title", "Company", "Location", "WorkMode",
                        "Experience", "MatchScore", "MatchStatus", "Source",
                        "PostedAt", "JobUrl", "ScannedAt"
                });
            }

            csvWriter.writeNext(new String[]{
                    String.valueOf(job.getId()),
                    job.getTitle(),
                    job.getCompany(),
                    job.getLocation(),
                    String.valueOf(job.getWorkMode()),
                    job.getExperienceRequired() != null ? job.getExperienceRequired() : "",
                    job.getMatchScore() != null ? job.getMatchScore().toString() : "0",
                    job.getMatchStatus() != null ? job.getMatchStatus().name() : "",
                    job.getSource(),
                    job.getPostedAt() != null ? job.getPostedAt().format(TIME_FORMATTER) : "",
                    job.getOriginalUrl(),
                    LocalDateTime.now().format(TIME_FORMATTER)
            });
        } catch (Exception e) {
            log.error("Failed to write to CSV file {}: {}", filePathStr, e.getMessage(), e);
        }
    }

    private synchronized void safeAppendToFile(Path targetPath, String content) {
        try {
            Files.writeString(targetPath, content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            log.error("Error writing to file {}: {}", targetPath, e.getMessage(), e);
        }
    }

    private synchronized void writeAtomically(Path targetPath, String content) {
        Path tempPath = Paths.get(targetPath.toString() + ".tmp");
        try {
            Files.writeString(tempPath, content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            Files.move(tempPath, targetPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.error("Failed atomic write to {}: {}", targetPath, e.getMessage(), e);
        }
    }

    private Set<String> readExistingUrlsFromTextFile(Path path) {
        Set<String> urls = new HashSet<>();
        if (!Files.exists(path)) return urls;
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i).trim();
                if (line.equalsIgnoreCase("Job URL:") && i + 1 < lines.size()) {
                    urls.add(lines.get(i + 1).trim());
                }
            }
        } catch (Exception ignored) {
        }
        return urls;
    }

    private Set<String> readExistingUrlsFromCsv(Path path) {
        Set<String> urls = new HashSet<>();
        if (!Files.exists(path)) return urls;
        try (BufferedReader br = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            boolean firstLine = true;
            while ((line = br.readLine()) != null) {
                if (firstLine) { firstLine = false; continue; }
                String[] parts = line.split("\",\"");
                if (parts.length >= 11) {
                    urls.add(parts[10].replace("\"", "").trim());
                }
            }
        } catch (Exception ignored) {
        }
        return urls;
    }

    private int countExistingJobs(Path path) {
        if (!Files.exists(path)) return 0;
        int count = 0;
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            for (String line : lines) {
                if (line.trim().matches("^\\d+\\..+")) {
                    count++;
                }
            }
        } catch (Exception ignored) {
        }
        return count;
    }

    private String formatRelativeTime(LocalDateTime time) {
        if (time == null) return "Unknown";
        Duration d = Duration.between(time, LocalDateTime.now(ZoneId.of("Asia/Kolkata")));
        if (d.toHours() < 1) {
            return Math.max(1, d.toMinutes()) + " minutes ago";
        } else if (d.toHours() < 24) {
            return d.toHours() + " hours ago";
        } else {
            return (d.toHours() / 24) + " days ago";
        }
    }

    private void ensureOutputDirectoryExists() {
        try {
            Path outDir = Paths.get(properties.getOutput().getDirectory());
            if (!Files.exists(outDir)) {
                Files.createDirectories(outDir);
            }
        } catch (IOException e) {
            log.error("Failed to create output directory: {}", e.getMessage(), e);
        }
    }
}

