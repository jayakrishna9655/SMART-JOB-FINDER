package com.smartjobfinder.service.storage;

import com.opencsv.CSVReader;
import com.opencsv.CSVWriter;
import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.MatchResultDto;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.entity.JobSkillMatch;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.repository.JobPostingRepository;
import com.smartjobfinder.util.UrlNormalizationUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class OutputFileService {

    private static final Logger log = LoggerFactory.getLogger(OutputFileService.class);
    private static final ZoneId ZONE_KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss");
    private static final String HEADER_DIVIDER = "================================================";
    private static final String BLOCK_DIVIDER = "------------------------------------------------";
    private static final Pattern NUMBERED_TITLE_LINE = Pattern.compile("^\\d+\\.\\s*(.*)$");
    private static final String[] CSV_HEADER = {
            "ID", "Title", "Company", "Location", "WorkMode",
            "Experience", "MatchScore", "MatchStatus", "Source",
            "PostedAt", "JobUrl", "ScannedAt"
    };

    private final JobFinderProperties properties;
    private final JobPostingRepository jobPostingRepository;

    private int batchDepth = 0;
    private final Map<String, QueuedEvaluation> queuedEvaluations = new LinkedHashMap<>();

    public OutputFileService(JobFinderProperties properties) {
        this(properties, null);
    }

    @Autowired
    public OutputFileService(JobFinderProperties properties, JobPostingRepository jobPostingRepository) {
        this.properties = properties;
        this.jobPostingRepository = jobPostingRepository;
    }

    public synchronized void beginBatch() {
        batchDepth++;
    }

    public synchronized void endBatch() {
        if (batchDepth > 0) {
            batchDepth--;
        }
        if (batchDepth > 0) {
            return;
        }
        try {
            if (jobPostingRepository != null) {
                syncOutputs(jobPostingRepository.findAllByOrderByCreatedAtDesc());
            } else if (!queuedEvaluations.isEmpty()) {
                for (QueuedEvaluation eval : queuedEvaluations.values()) {
                    applySingleJobEvaluation(eval.job(), eval.matchedSkills(), eval.missingSkills());
                }
            }
        } finally {
            queuedEvaluations.clear();
        }
    }

    public synchronized void syncAllOutputsFromDatabase() {
        if (jobPostingRepository == null) {
            return;
        }
        syncOutputs(jobPostingRepository.findAllByOrderByCreatedAtDesc());
    }

    public synchronized void syncOutputs(List<JobPosting> databaseJobs) {
        ensureOutputDirectoryExists();
        Map<String, JobPosting> dedupedByUrl = new LinkedHashMap<>();
        if (databaseJobs != null) {
            for (JobPosting job : databaseJobs) {
                if (job == null) {
                    continue;
                }
                String key = canonicalUrlKey(job);
                if (key.isEmpty()) {
                    key = "id:" + job.getId();
                }
                dedupedByUrl.putIfAbsent(key, job);
            }
        }

        Map<String, String> matchedBlocks = new LinkedHashMap<>();
        Map<String, String> manualReviewBlocks = new LinkedHashMap<>();
        Map<String, String> nearMissBlocks = new LinkedHashMap<>();
        Map<String, String[]> csvRows = new LinkedHashMap<>();

        for (Map.Entry<String, JobPosting> entry : dedupedByUrl.entrySet()) {
            String key = entry.getKey();
            JobPosting job = entry.getValue();
            List<String> matchedSkills = extractSkills(job, true);
            List<String> missingSkills = extractSkills(job, false);

            if (isQualifiedJob(job)) {
                matchedBlocks.put(key, formatJobBlockBody(job, matchedSkills, missingSkills));
            } else if (job.getMatchStatus() == MatchStatus.NEEDS_MANUAL_REVIEW) {
                manualReviewBlocks.put(key, formatJobBlockBody(job, matchedSkills, missingSkills));
            } else if (job.getMatchStatus() == MatchStatus.NEAR_MISS) {
                nearMissBlocks.put(key, formatJobBlockBody(job, matchedSkills, missingSkills));
            }

            csvRows.put(key, toCsvRow(job, null));
        }

        writeCategoryTextFile(Paths.get(properties.getOutput().getMatchedFile()), "MATCHED JOBS", matchedBlocks);
        writeCategoryTextFile(Paths.get(properties.getOutput().getManualReviewFile()), "MANUAL REVIEW JOBS", manualReviewBlocks);
        writeCategoryTextFile(Paths.get(properties.getOutput().getNearMissFile()), "NEAR MISS JOBS", nearMissBlocks);
        writeCsvFile(Paths.get(properties.getOutput().getCsvFile()), csvRows);
    }

    public synchronized void recordJobEvaluation(JobPosting job, MatchResultDto matchResult) {
        if (job == null) {
            return;
        }
        ensureOutputDirectoryExists();
        List<String> matchedSkills = matchResult != null && matchResult.getMatchedSkills() != null
                ? new ArrayList<>(matchResult.getMatchedSkills())
                : extractSkills(job, true);
        List<String> missingSkills = matchResult != null && matchResult.getMissingSkills() != null
                ? new ArrayList<>(matchResult.getMissingSkills())
                : extractSkills(job, false);

        if (batchDepth > 0) {
            String key = canonicalUrlKey(job);
            if (key.isEmpty()) {
                key = "obj:" + System.identityHashCode(job);
            }
            queuedEvaluations.put(key, new QueuedEvaluation(job, matchedSkills, missingSkills));
            return;
        }

        applySingleJobEvaluation(job, matchedSkills, missingSkills);
    }

    private void applySingleJobEvaluation(JobPosting job, List<String> matchedSkills, List<String> missingSkills) {
        String key = canonicalUrlKey(job);
        String body = formatJobBlockBody(job, matchedSkills, missingSkills);

        Path matchedPath = Paths.get(properties.getOutput().getMatchedFile());
        Path manualReviewPath = Paths.get(properties.getOutput().getManualReviewFile());
        Path nearMissPath = Paths.get(properties.getOutput().getNearMissFile());

        // 1. Matched Jobs (>=90% on a full description): preserve other qualified jobs, prevent duplicates
        if (isQualifiedJob(job)) {
            upsertJobInTextFile(matchedPath, "MATCHED JOBS", key, body, job.getNormalizedUrl());
        } else {
            removeJobFromTextFile(matchedPath, "MATCHED JOBS", key, job.getOriginalUrl(), job.getNormalizedUrl());
        }

        // 2. Manual Review: add/update when NEEDS_MANUAL_REVIEW, remove stale entries on status change
        if (job.getMatchStatus() == MatchStatus.NEEDS_MANUAL_REVIEW) {
            upsertJobInTextFile(manualReviewPath, "MANUAL REVIEW JOBS", key, body, job.getNormalizedUrl());
        } else {
            removeJobFromTextFile(manualReviewPath, "MANUAL REVIEW JOBS", key, job.getOriginalUrl(), job.getNormalizedUrl());
        }

        // 3. Near Miss: add/update when NEAR_MISS, remove stale entries on status change
        if (job.getMatchStatus() == MatchStatus.NEAR_MISS) {
            upsertJobInTextFile(nearMissPath, "NEAR MISS JOBS", key, body, job.getNormalizedUrl());
        } else {
            removeJobFromTextFile(nearMissPath, "NEAR MISS JOBS", key, job.getOriginalUrl(), job.getNormalizedUrl());
        }

        // 4. All Scanned Jobs CSV: update/insert row atomically using OpenCSV reader & writer
        upsertJobInCsv(Paths.get(properties.getOutput().getCsvFile()), key, job);
    }

    public synchronized void writeScanSummary(ScanRun scanRun) {
        ensureOutputDirectoryExists();
        Path summaryPath = Paths.get(properties.getOutput().getSummaryFile());

        StringBuilder sb = new StringBuilder();
        sb.append(HEADER_DIVIDER).append("\n");
        sb.append("SMART JOB FINDER \u2014 SCAN RUN SUMMARY\n");
        sb.append(HEADER_DIVIDER).append("\n\n");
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
        sb.append("Non-Job Emails:     ").append(scanRun.getEmailsIgnoredNonJob()).append(" (job-alert management emails, ignored)\n");
        sb.append("Company Read:       ").append(scanRun.getJobsWithCompany())
                .append(" jobs (Unknown Company: ").append(scanRun.getJobsUnknownCompany()).append(")\n");
        sb.append("Title Separated:    ").append(scanRun.getJobsTitleSeparated()).append(" jobs\n");
        sb.append("Location Read:      ").append(scanRun.getJobsWithLocation()).append(" jobs\n");
        sb.append("Discovered (scan):  ").append(scanRun.getJobsDiscovered()).append("  jobs found in this scan's sources\n");
        sb.append("Total Jobs Stored:  ").append(scanRun.getTotalJobsStored()).append("  all jobs in the database\n");
        sb.append("Total Awaiting JD:  ").append(scanRun.getTotalJobsAwaitingDescription()).append("  all stored jobs still without a full description\n");
        sb.append("Newly Pending:      ").append(scanRun.getJobsNewlyPending()).append("  jobs from this scan still without a description\n");
        sb.append("Failed Job Saves:   ").append(scanRun.getFailedJobSaves()).append("  their emails are read again next scan\n");
        sb.append("From Greenhouse:    ").append(scanRun.getJobsEnrichedGreenhouse()).append("\n");
        sb.append("From Lever:         ").append(scanRun.getJobsEnrichedLever()).append("\n");
        sb.append("From SmartRecruiters: ").append(scanRun.getJobsEnrichedSmartRecruiters()).append("\n");
        sb.append("Recovered Jobs:     ").append(scanRun.getJobsRecovered()).append("  earlier waiting jobs that got a description\n");
        sb.append("Qualified (>= 90%): ").append(scanRun.getJobsQualified()).append("\n");
        sb.append("Near Misses:        ").append(scanRun.getJobsNearMiss()).append("\n");
        sb.append("Manual Review:      ").append(scanRun.getJobsManualReview()).append("\n");
        sb.append("Rejected:           ").append(scanRun.getJobsRejected()).append("\n");
        sb.append("Duplicates Skipped: ").append(scanRun.getDuplicatesSkipped()).append("\n");

        if (scanRun.getErrorMessage() != null) {
            sb.append("\nErrors / Notes:\n").append(scanRun.getErrorMessage()).append("\n");
        }
        sb.append("\n").append(HEADER_DIVIDER).append("\n");

        writeAtomically(summaryPath, sb.toString());
    }

    private void upsertJobInTextFile(Path path, String headerTitle, String key, String body, String logUrl) {
        Map<String, String> blocks = readTextBlocks(path);
        String existing = blocks.get(key);
        if (existing != null && textBodyMatchesIgnoringPosted(existing, body)) {
            log.debug("Job URL {} already present in {}, skipping text output append.", logUrl, path);
            return;
        }
        blocks.put(key, body);
        writeTextBlocks(path, headerTitle, blocks);
    }

    private void removeJobFromTextFile(Path path, String headerTitle, String canonicalKey,
                                       String originalUrl, String normalizedUrl) {
        if (!Files.exists(path)) {
            return;
        }
        Map<String, String> blocks = readTextBlocks(path);
        boolean removed = blocks.remove(canonicalKey) != null;
        if (originalUrl != null && !originalUrl.isBlank()) {
            removed |= blocks.remove(originalUrl.trim()) != null;
            removed |= blocks.remove(canonicalUrlKey(null, originalUrl)) != null;
        }
        if (normalizedUrl != null && !normalizedUrl.isBlank()) {
            removed |= blocks.remove(normalizedUrl.trim()) != null;
            removed |= blocks.remove(canonicalUrlKey(normalizedUrl, null)) != null;
        }
        if (removed) {
            writeTextBlocks(path, headerTitle, blocks);
        }
    }

    private void writeCategoryTextFile(Path path, String headerTitle, Map<String, String> blocks) {
        if (blocks.isEmpty() && !Files.exists(path)) {
            return;
        }
        writeTextBlocks(path, headerTitle, blocks);
    }

    private void writeTextBlocks(Path path, String headerTitle, Map<String, String> blocks) {
        StringBuilder sb = new StringBuilder();
        sb.append(HEADER_DIVIDER).append("\n");
        sb.append("SMART JOB FINDER\n");
        sb.append(headerTitle).append("\n");
        sb.append(HEADER_DIVIDER).append("\n\n");
        sb.append("Date: ").append(LocalDateTime.now(ZONE_KOLKATA).format(DATE_FORMATTER)).append("\n\n");

        if (blocks.isEmpty()) {
            sb.append("No jobs currently in this list.\n");
        } else {
            int index = 1;
            for (String body : blocks.values()) {
                if (index > 1) {
                    sb.append("\n").append(BLOCK_DIVIDER).append("\n\n");
                }
                sb.append(index++).append(". ").append(body);
            }
        }
        writeAtomically(path, sb.toString());
    }

    private Map<String, String> readTextBlocks(Path path) {
        Map<String, String> blocks = new LinkedHashMap<>();
        if (!Files.exists(path)) {
            return blocks;
        }
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            List<String> currentBlock = new ArrayList<>();
            boolean inBody = false;

            for (String line : lines) {
                if (!inBody) {
                    if (NUMBERED_TITLE_LINE.matcher(line.trim()).matches()) {
                        inBody = true;
                        currentBlock.add(stripLeadingNumber(line));
                    }
                    continue;
                }
                if (line.trim().equals(BLOCK_DIVIDER)) {
                    storeParsedBlock(blocks, currentBlock);
                    currentBlock = new ArrayList<>();
                } else {
                    currentBlock.add(line);
                }
            }
            if (inBody && !currentBlock.isEmpty()) {
                storeParsedBlock(blocks, currentBlock);
            }
        } catch (IOException e) {
            log.warn("Could not read existing text output {}: {}", path, e.getMessage());
        }
        return blocks;
    }

    private void storeParsedBlock(Map<String, String> blocks, List<String> blockLines) {
        while (!blockLines.isEmpty() && blockLines.get(0).isBlank()) {
            blockLines.remove(0);
        }
        while (!blockLines.isEmpty() && blockLines.get(blockLines.size() - 1).isBlank()) {
            blockLines.remove(blockLines.size() - 1);
        }
        if (blockLines.isEmpty()) {
            return;
        }
        blockLines.set(0, stripLeadingNumber(blockLines.get(0)));

        String url = "";
        for (int i = 0; i < blockLines.size(); i++) {
            if (blockLines.get(i).trim().equalsIgnoreCase("Job URL:") && i + 1 < blockLines.size()) {
                url = blockLines.get(i + 1).trim();
                break;
            }
        }
        String key = canonicalUrlKey(null, url);
        if (key.isEmpty()) {
            key = "block:" + blocks.size();
        }
        blocks.put(key, String.join("\n", blockLines) + "\n");
    }

    private static String stripLeadingNumber(String line) {
        Matcher m = NUMBERED_TITLE_LINE.matcher(line);
        return m.matches() ? m.group(1) : line;
    }

    private static boolean textBodyMatchesIgnoringPosted(String existing, String candidate) {
        return stripPostedLine(existing).equals(stripPostedLine(candidate));
    }

    private static String stripPostedLine(String body) {
        return body.replaceAll("(?m)^Posted: .*\\R?", "");
    }

    private String formatJobBlockBody(JobPosting job, List<String> matchedSkills, List<String> missingSkills) {
        StringBuilder sb = new StringBuilder();
        sb.append(safe(job.getTitle())).append("\n\n");
        sb.append("Company: ").append(safe(job.getCompany())).append("\n");
        sb.append("Location: ").append(safe(job.getLocation())).append("\n");
        sb.append("Work Mode: ").append(job.getWorkMode() != null ? job.getWorkMode() : "Unknown").append("\n");
        sb.append("Experience: ").append(job.getExperienceRequired() != null && !job.getExperienceRequired().isBlank()
                ? job.getExperienceRequired()
                : "Not specified").append("\n");
        String scoreText = (job.getDescriptionStatus() == DescriptionStatus.DESCRIPTION_AVAILABLE && job.getMatchScore() != null)
                ? String.format("%.0f%%", job.getMatchScore().doubleValue())
                : "Not scored (full description missing)";
        sb.append("Match Score: ").append(scoreText).append("\n");
        sb.append("Description: ").append(job.getDescriptionStatus())
                .append(job.getDescriptionSource() != null ? " from " + job.getDescriptionSource() : "").append("\n");
        sb.append("Posted: ").append(formatRelativeTime(job.getPostedAt())).append("\n\n");

        sb.append("Matched Skills:\n");
        sb.append(matchedSkills.isEmpty() ? "None\n\n" : String.join(", ", matchedSkills) + "\n\n");

        sb.append("Missing Skills:\n");
        sb.append(missingSkills.isEmpty() ? "None\n\n" : String.join(", ", missingSkills) + "\n\n");

        sb.append("Salary:\n");
        sb.append(job.getSalaryInformation() != null && !job.getSalaryInformation().isBlank()
                ? job.getSalaryInformation()
                : "Not disclosed").append("\n\n");

        sb.append("Source:\n");
        sb.append(safe(job.getSource())).append("\n\n");

        sb.append("Job URL:\n");
        sb.append(safe(job.getOriginalUrl())).append("\n");
        return sb.toString();
    }

    private void upsertJobInCsv(Path path, String key, JobPosting job) {
        CsvReadResult existing = readCsvRows(path);
        String[] updatedRow = toCsvRow(job, existing.rows().get(key));
        String[] prev = existing.rows().get(key);
        if (prev != null && !existing.hadDuplicates() && csvRowsEqualWithoutScannedAt(prev, updatedRow)) {
            return;
        }
        existing.rows().put(key, updatedRow);
        writeCsvFile(path, existing.rows());
    }

    CsvReadResult readCsvRows(Path path) {
        Map<String, String[]> rowsByUrl = new LinkedHashMap<>();
        boolean hadDuplicates = false;
        if (!Files.exists(path)) {
            return new CsvReadResult(rowsByUrl, false);
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8);
             CSVReader csvReader = new CSVReader(reader)) {
            List<String[]> all = csvReader.readAll();
            for (int i = 0; i < all.size(); i++) {
                String[] row = all.get(i);
                if (row == null || row.length == 0) {
                    continue;
                }
                if (i == 0 && "ID".equalsIgnoreCase(row[0] != null ? row[0].trim() : "")) {
                    continue;
                }
                if (row.length < 11) {
                    continue;
                }
                String url = row[10] != null ? row[10].trim() : "";
                String key = canonicalUrlKey(null, url);
                if (key.isEmpty()) {
                    key = "row:" + i;
                }
                if (rowsByUrl.containsKey(key)) {
                    hadDuplicates = true;
                }
                rowsByUrl.put(key, row);
            }
        } catch (Exception e) {
            log.warn("Could not read CSV file {}: {}", path, e.getMessage());
        }
        return new CsvReadResult(rowsByUrl, hadDuplicates);
    }

    private void writeCsvFile(Path path, Map<String, String[]> rowsByUrl) {
        Path parent = path.getParent();
        Path tempPath = (parent != null ? parent : Paths.get("."))
                .resolve(path.getFileName().toString() + ".tmp");
        try {
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
            }
            try (Writer writer = Files.newBufferedWriter(tempPath, StandardCharsets.UTF_8);
                 CSVWriter csvWriter = new CSVWriter(writer)) {
                csvWriter.writeNext(CSV_HEADER);
                for (String[] row : rowsByUrl.values()) {
                    csvWriter.writeNext(row);
                }
            }
            moveAtomically(tempPath, path);
        } catch (Exception e) {
            log.error("Failed to write CSV file {}: {}", path, e.getMessage(), e);
            try {
                Files.deleteIfExists(tempPath);
            } catch (IOException ignored) {
            }
        }
    }

    private static String[] toCsvRow(JobPosting job, String[] existingRow) {
        String existingScannedAt = (existingRow != null && existingRow.length >= 12) ? existingRow[11] : null;
        String[] candidate = {
                job.getId() != null ? String.valueOf(job.getId()) : "",
                safe(job.getTitle()),
                safe(job.getCompany()),
                safe(job.getLocation()),
                job.getWorkMode() != null ? job.getWorkMode().name() : "",
                job.getExperienceRequired() != null ? job.getExperienceRequired() : "",
                job.getMatchScore() != null ? job.getMatchScore().toString() : "0",
                job.getMatchStatus() != null ? job.getMatchStatus().name() : "",
                safe(job.getSource()),
                job.getPostedAt() != null ? job.getPostedAt().format(TIME_FORMATTER) : "",
                safe(job.getOriginalUrl()),
                LocalDateTime.now(ZONE_KOLKATA).format(TIME_FORMATTER)
        };
        if (existingRow != null && existingScannedAt != null && !existingScannedAt.isBlank()
                && csvRowsEqualWithoutScannedAt(existingRow, candidate)) {
            candidate[11] = existingScannedAt;
        }
        return candidate;
    }

    private static boolean csvRowsEqualWithoutScannedAt(String[] a, String[] b) {
        if (a.length < 11 || b.length < 11) {
            return false;
        }
        for (int i = 0; i < 11; i++) {
            if (!safe(a[i]).equals(safe(b[i]))) {
                return false;
            }
        }
        return true;
    }

    private synchronized void writeAtomically(Path targetPath, String content) {
        Path parent = targetPath.getParent();
        Path tempPath = (parent != null ? parent : Paths.get("."))
                .resolve(targetPath.getFileName().toString() + ".tmp");
        try {
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
            }
            Files.writeString(tempPath, content, StandardCharsets.UTF_8);
            moveAtomically(tempPath, targetPath);
        } catch (IOException e) {
            log.error("Failed atomic write to {}: {}", targetPath, e.getMessage(), e);
            try {
                Files.deleteIfExists(tempPath);
            } catch (IOException ignored) {
            }
        }
    }

    private static void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static boolean isQualifiedJob(JobPosting job) {
        return job.getMatchStatus() == MatchStatus.QUALIFIED
                && job.getDescriptionStatus() == DescriptionStatus.DESCRIPTION_AVAILABLE;
    }

    private static List<String> extractSkills(JobPosting job, boolean matched) {
        if (job.getSkillMatches() == null || job.getSkillMatches().isEmpty()) {
            return List.of();
        }
        List<String> skills = new ArrayList<>();
        for (JobSkillMatch sm : job.getSkillMatches()) {
            if (sm != null && sm.getSkillName() != null && (Boolean.TRUE.equals(sm.getMatched()) == matched)) {
                skills.add(sm.getSkillName());
            }
        }
        return skills;
    }

    private static String canonicalUrlKey(JobPosting job) {
        return canonicalUrlKey(job.getNormalizedUrl(), job.getOriginalUrl());
    }

    private static String canonicalUrlKey(String normalizedUrl, String originalUrl) {
        String raw = (normalizedUrl != null && !normalizedUrl.isBlank()) ? normalizedUrl : originalUrl;
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String norm = UrlNormalizationUtils.normalizeUrl(raw);
        return !norm.isBlank() ? norm : raw.trim();
    }

    private static String safe(String val) {
        return val != null ? val : "";
    }

    private String formatRelativeTime(LocalDateTime time) {
        if (time == null) return "Unknown";
        Duration d = Duration.between(time, LocalDateTime.now(ZONE_KOLKATA));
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

    record CsvReadResult(Map<String, String[]> rows, boolean hadDuplicates) {
    }

    private record QueuedEvaluation(JobPosting job, List<String> matchedSkills, List<String> missingSkills) {
    }
}
