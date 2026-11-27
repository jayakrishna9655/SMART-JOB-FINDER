package com.smartjobfinder.controller;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.dto.ManualDescriptionRequest;
import com.smartjobfinder.dto.ManualJobRequest;
import com.smartjobfinder.dto.RecoverySummary;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.entity.ResumeProfile;
import com.smartjobfinder.entity.ResumeSkill;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.enums.ScanStatus;
import com.smartjobfinder.enums.TriggerType;
import com.smartjobfinder.enums.WorkMode;
import com.smartjobfinder.exception.InvalidFileException;
import com.smartjobfinder.exception.JobFinderException;
import com.smartjobfinder.integration.gmail.GmailClientService;
import com.smartjobfinder.integration.manual.ManualJobSource;
import com.smartjobfinder.repository.JobPostingRepository;
import com.smartjobfinder.repository.ScanRunRepository;
import com.smartjobfinder.service.job.PendingJobRecoveryService;
import com.smartjobfinder.service.job.ScanExecutionService;
import com.smartjobfinder.service.resume.ResumeProfileService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;

@RestController
@RequestMapping("/api")
public class ApiController {

    private final ScanExecutionService scanExecutionService;
    private final ScanRunRepository scanRunRepository;
    private final JobPostingRepository jobPostingRepository;
    private final ResumeProfileService resumeProfileService;
    private final JobFinderProperties properties;
    private final ManualJobSource manualJobSource;
    private final GmailClientService gmailClientService;
    private final PendingJobRecoveryService recoveryService;

    public ApiController(ScanExecutionService scanExecutionService,
                         ScanRunRepository scanRunRepository,
                         JobPostingRepository jobPostingRepository,
                         ResumeProfileService resumeProfileService,
                         JobFinderProperties properties,
                         ManualJobSource manualJobSource,
                         GmailClientService gmailClientService,
                         PendingJobRecoveryService recoveryService) {
        this.scanExecutionService = scanExecutionService;
        this.scanRunRepository = scanRunRepository;
        this.jobPostingRepository = jobPostingRepository;
        this.resumeProfileService = resumeProfileService;
        this.properties = properties;
        this.manualJobSource = manualJobSource;
        this.gmailClientService = gmailClientService;
        this.recoveryService = recoveryService;
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> getHealth() {
        Optional<ScanRun> latestScan = scanRunRepository.findFirstByOrderByStartedAtDesc();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", "UP");
        response.put("timestamp", LocalDateTime.now());
        response.put("application", "Smart Job Finder");
        response.put("version", "1.0.0");
        response.put("scanInProgress", scanExecutionService.isScanInProgress());
        response.put("activeScanRunId", scanExecutionService.getActiveScanRunId());
        response.put("inProgressScansInDb", scanRunRepository.countByStatus(com.smartjobfinder.enums.ScanStatus.IN_PROGRESS));
        response.put("interruptedScansCount", scanRunRepository.countByStatus(com.smartjobfinder.enums.ScanStatus.INTERRUPTED));
        response.put("lastScanId", latestScan.map(ScanRun::getId).orElse(null));
        response.put("lastScanStatus", latestScan.map(r -> r.getStatus().name()).orElse(null));
        response.put("lastScanStartedAt", latestScan.map(ScanRun::getStartedAt).orElse(null));
        response.put("lastScanHeartbeatAt", latestScan.map(ScanRun::getLastHeartbeatAt).orElse(null));
        response.put("activeResumeProfile", resumeProfileService.getActiveProfile()
                .map(ResumeProfile::getFileName).orElse("No resume uploaded"));
        return ResponseEntity.ok(response);
    }

    @PostMapping("/scan/run")
    public ResponseEntity<Map<String, Object>> runScan() {
        Map<String, Object> response = new LinkedHashMap<>();
        try {
            ScanRun run = scanExecutionService.executeScan(TriggerType.MANUAL);
            boolean failed = run.getStatus() == ScanStatus.FAILED;
            response.put("success", !failed);
            response.put("status", run.getStatus());
            response.put("message", failed ? "Manual job scan failed."
                    : run.getErrorMessage() != null ? "Manual job scan completed with warnings."
                    : "Manual job scan completed successfully.");
            response.put("scanRunId", run.getId());
            response.put("emailsRetrieved", run.getEmailsRetrieved());
            response.put("gmailIdsDiscovered", run.getGmailIdsDiscovered());
            response.put("gmailMessagesFetched", run.getGmailMessagesFetched());
            response.put("gmailMessagesProcessed", run.getGmailMessagesProcessed());
            response.put("gmailMessagesSkipped", run.getGmailMessagesSkipped());
            response.put("gmailMessagesPending", run.getGmailMessagesPending());
            response.put("gmailFullRequests", run.getGmailFullRequests());
            response.put("gmailQuotaUnits", run.getGmailQuotaUnits());
            response.put("gmailRateLimitErrors", run.getGmailRateLimitErrors());
            response.put("discovered", run.getJobsDiscovered());
            response.put("enrichedGreenhouse", run.getJobsEnrichedGreenhouse());
            response.put("enrichedLever", run.getJobsEnrichedLever());
            response.put("enrichedCompanyCareers", run.getJobsEnrichedCompany());
            response.put("enrichedSmartRecruiters", run.getJobsEnrichedSmartRecruiters());
            response.put("recovered", run.getJobsRecovered());
            response.put("awaitingDescription", run.getJobsAwaitingDescription());
            response.put("jobsDiscoveredThisScan", run.getJobsDiscovered());
            response.put("totalJobsStored", run.getTotalJobsStored());
            response.put("totalJobsAwaitingDescription", run.getTotalJobsAwaitingDescription());
            response.put("jobsNewlyPending", run.getJobsNewlyPending());
            response.put("failedJobSaves", run.getFailedJobSaves());
            response.put("jobsWithCompany", run.getJobsWithCompany());
            response.put("jobsUnknownCompany", run.getJobsUnknownCompany());
            response.put("jobsTitleSeparated", run.getJobsTitleSeparated());
            response.put("jobsWithLocation", run.getJobsWithLocation());
            response.put("emailsIgnoredNonJob", run.getEmailsIgnoredNonJob());
            response.put("duplicatesSkipped", run.getDuplicatesSkipped());
            response.put("qualified", run.getJobsQualified());
            response.put("nearMiss", run.getJobsNearMiss());
            response.put("manualReview", run.getJobsManualReview());
            response.put("rejected", run.getJobsRejected());
            response.put("warnings", run.getErrorMessage());
            return ResponseEntity.ok(response);
        } catch (JobFinderException jfe) {
            response.put("success", false);
            response.put("message", jfe.getMessage());
            return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
        }
    }

    @PostMapping("/gmail/authorize")
    public ResponseEntity<Map<String, Object>> authorizeGmail() {
        Map<String, Object> response = new LinkedHashMap<>();
        try {
            gmailClientService.authorizeInteractively();
            response.put("success", true);
            response.put("message", "Gmail authorized.");
            return ResponseEntity.ok(response);
        } catch (JobFinderException jfe) {
            response.put("success", false);
            response.put("message", jfe.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }
    }

    @PostMapping("/jobs/manual")
    public ResponseEntity<Map<String, Object>> submitManualJob(@Valid @RequestBody ManualJobRequest request) {
        LocalDateTime postedAt;
        try {
            postedAt = parsePostedAt(request.postedAt());
        } catch (DateTimeParseException e) {
            return badRequest("postedAt must look like 2026-11-02 or 2026-11-02T09:30.");
        }
        manualJobSource.submitJob(request.title(), request.company(), request.location(),
                WorkMode.fromString(request.workMode()), request.experience(), request.description(), request.url(), postedAt);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", true);
        response.put("message", "Job queued. It will be evaluated on the next scan.");
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    /** Saves a full description copied from the job's page, then scores the job again. */
    @PostMapping("/jobs/{id}/description")
    public ResponseEntity<Map<String, Object>> addJobDescription(@PathVariable Long id,
                                                                 @RequestBody ManualDescriptionRequest request) {
        LocalDateTime postedAt;
        try {
            postedAt = parsePostedAt(request.postedAt());
        } catch (DateTimeParseException e) {
            return badRequest("postedAt must look like 2026-11-02 or 2026-11-02T09:30.");
        }
        if (jobPostingRepository.findById(id).isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("success", false, "message", "Job " + id + " was not found."));
        }
        try {
            JobPosting saved = scanExecutionService.runWhileNoScan(() ->
                    recoveryService.applyManualDescription(id, request.description(), request.sourceUrl(), postedAt));
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("success", true);
            response.put("message", "Description saved. The job is now " + saved.getMatchStatus() + ".");
            response.put("jobId", saved.getId());
            response.put("descriptionStatus", saved.getDescriptionStatus());
            response.put("matchStatus", saved.getMatchStatus());
            response.put("matchScore", saved.getMatchScore());
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return badRequest(e.getMessage());
        } catch (JobFinderException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("success", false, "message", e.getMessage()));
        }
    }

    /** Tries the description sources again for every stored job that still has no full description. */
    @PostMapping("/jobs/recover")
    public ResponseEntity<Map<String, Object>> recoverPendingJobs() {
        try {
            RecoverySummary summary = scanExecutionService.runWhileNoScan(recoveryService::recoverPendingJobs);
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("success", true);
            response.put("message", "Checked " + summary.checked() + " jobs: " + summary.recovered() + " recovered, "
                    + summary.awaitingDescription() + " still need a description, " + summary.rejected() + " rejected.");
            response.put("checked", summary.checked());
            response.put("recovered", summary.recovered());
            response.put("awaitingDescription", summary.awaitingDescription());
            response.put("rejected", summary.rejected());
            response.put("recoveredBySource", summary.recoveredBySource());
            return ResponseEntity.ok(response);
        } catch (JobFinderException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("success", false, "message", e.getMessage()));
        }
    }

    @GetMapping("/jobs/awaiting-description")
    public ResponseEntity<List<JobPosting>> getJobsAwaitingDescription() {
        return ResponseEntity.ok(jobPostingRepository.findByDescriptionStatusNotAndMatchStatusNot(
                DescriptionStatus.DESCRIPTION_AVAILABLE, MatchStatus.REJECTED));
    }

    private static LocalDateTime parsePostedAt(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.trim();
        return text.length() == 10 ? LocalDate.parse(text).atStartOfDay() : LocalDateTime.parse(text);
    }

    private static ResponseEntity<Map<String, Object>> badRequest(String message) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", false);
        response.put("message", message);
        return ResponseEntity.badRequest().body(response);
    }

    @GetMapping("/scan/history")
    public ResponseEntity<List<ScanRun>> getScanHistory() {
        return ResponseEntity.ok(scanRunRepository.findTop20ByOrderByStartedAtDesc());
    }

    @GetMapping("/jobs")
    public ResponseEntity<List<JobPosting>> getAllJobs() {
        return ResponseEntity.ok(jobPostingRepository.findAllByOrderByCreatedAtDesc());
    }

    @GetMapping("/jobs/matched")
    public ResponseEntity<List<JobPosting>> getMatchedJobs() {
        return ResponseEntity.ok(jobPostingRepository.findByMatchStatusOrderByPostedAtDesc(MatchStatus.QUALIFIED));
    }

    @GetMapping("/jobs/near-miss")
    public ResponseEntity<List<JobPosting>> getNearMissJobs() {
        return ResponseEntity.ok(jobPostingRepository.findByMatchStatusOrderByPostedAtDesc(MatchStatus.NEAR_MISS));
    }

    @GetMapping("/jobs/manual-review")
    public ResponseEntity<List<JobPosting>> getManualReviewJobs() {
        return ResponseEntity.ok(jobPostingRepository.findByMatchStatusOrderByPostedAtDesc(MatchStatus.NEEDS_MANUAL_REVIEW));
    }

    @GetMapping("/jobs/{id}")
    public ResponseEntity<JobPosting> getJobById(@PathVariable Long id) {
        return jobPostingRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/resume/upload")
    public ResponseEntity<Map<String, Object>> uploadResume(@RequestParam("file") MultipartFile file) {
        Map<String, Object> response = new LinkedHashMap<>();
        if (file.isEmpty()) {
            throw new InvalidFileException("Uploaded file cannot be empty");
        }
        try {
            ResumeProfile profile = resumeProfileService.processAndSaveResume(
                    file.getInputStream(), file.getOriginalFilename());

            response.put("success", true);
            response.put("profileId", profile.getId());
            response.put("fileName", profile.getFileName());
            response.put("version", profile.getVersion());
            response.put("skillsExtractedCount", profile.getSkills().size());
            response.put("candidateName", profile.getCandidateName());
            response.put("experienceYears", profile.getExperienceYears());

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", "Failed to upload resume: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }
    }

    @ExceptionHandler(InvalidFileException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidFile(InvalidFileException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                "success", false,
                "message", e.getMessage()
        ));
    }

    @GetMapping("/resume/profile")
    public ResponseEntity<Map<String, Object>> getActiveResumeProfile() {
        Optional<ResumeProfile> profileOpt = resumeProfileService.getActiveProfile();
        if (profileOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        ResumeProfile profile = profileOpt.get();
        List<ResumeSkill> skills = resumeProfileService.getActiveSkills();

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("profileId", profile.getId());
        response.put("fileName", profile.getFileName());
        response.put("version", profile.getVersion());
        response.put("candidateName", profile.getCandidateName());
        response.put("email", profile.getEmail());
        response.put("phone", profile.getPhone());
        response.put("experienceYears", profile.getExperienceYears());
        response.put("education", profile.getEducation());
        response.put("certifications", profile.getCertifications());
        response.put("skills", skills);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/config")
    public ResponseEntity<Map<String, Object>> getNonSecretConfig() {
        Map<String, Object> safeConfig = new LinkedHashMap<>();
        safeConfig.put("scheduleCron", properties.getSchedule().getCron());
        safeConfig.put("scheduleTimezone", properties.getSchedule().getTimezone());
        safeConfig.put("scheduleEnabled", properties.getSchedule().isEnabled());
        safeConfig.put("minimumMatchScore", properties.getMatching().getMinimumScore());
        safeConfig.put("maxAgeHours", properties.getFreshness().getMaxAgeHours());
        safeConfig.put("weights", properties.getMatching().getWeights());
        safeConfig.put("candidatePreferences", properties.getCandidate());
        safeConfig.put("salaryPreference", properties.getSalary());
        return ResponseEntity.ok(safeConfig);
    }
}

