package com.smartjobfinder.controller;

import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.exception.JobFinderException;
import com.smartjobfinder.integration.gmail.LinkedInEmailParser;
import com.smartjobfinder.repository.JobPostingRepository;
import com.smartjobfinder.service.job.EmailReprocessingService;
import com.smartjobfinder.service.job.ScanExecutionService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private static final String LINKEDIN = "LINKEDIN_EMAIL";

    private final EmailReprocessingService reprocessingService;
    private final ScanExecutionService scanExecutionService;
    private final JobPostingRepository jobRepository;

    public AdminController(EmailReprocessingService reprocessingService,
                           ScanExecutionService scanExecutionService,
                           JobPostingRepository jobRepository) {
        this.reprocessingService = reprocessingService;
        this.scanExecutionService = scanExecutionService;
        this.jobRepository = jobRepository;
    }

    @PostMapping("/reprocess-emails")
    public ResponseEntity<Map<String, Object>> reprocessEmails(
            @RequestParam(defaultValue = "dry-run") String mode,
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(defaultValue = "0") long afterId,
            @RequestParam(required = false) String confirm) {
        boolean apply = "apply".equalsIgnoreCase(mode);
        if (!apply && !"dry-run".equalsIgnoreCase(mode)) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "mode must be dry-run or apply."));
        }
        if (apply && !EmailReprocessingService.APPLY_CONFIRMATION.equals(confirm)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", "Back up the database first, then repeat with confirm=I-HAVE-A-BACKUP."));
        }
        try {
            EmailReprocessingService.ReprocessReport report = scanExecutionService.runWhileNoScan(
                    () -> reprocessingService.reprocess(apply, limit, afterId));
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("success", true);
            response.put("report", report);
            return ResponseEntity.ok(response);
        } catch (JobFinderException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("success", false, "message", e.getMessage()));
        }
    }

    @GetMapping("/extraction-quality")
    public ResponseEntity<Map<String, Object>> extractionQuality() {
        long total = jobRepository.countBySource(LINKEDIN);
        long unknownCompany = jobRepository.countBySourceAndCompany(LINKEDIN, LinkedInEmailParser.UNKNOWN_COMPANY);
        long mergedTitles = jobRepository.countMergedTitles(LINKEDIN, "%\u00B7%");
        long unknownLocation = jobRepository.countBySourceAndLocation(LINKEDIN, LinkedInEmailParser.UNKNOWN_LOCATION);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("linkedInJobs", total);
        response.put("jobsWithCompany", total - unknownCompany);
        response.put("jobsWithUnknownCompany", unknownCompany);
        response.put("jobsWithSeparatedTitle", total - mergedTitles);
        response.put("jobsWithMergedCardTitle", mergedTitles);
        response.put("jobsWithLocation", total - unknownLocation);
        response.put("jobsWithUnknownLocation", unknownLocation);
        return ResponseEntity.ok(response);
    }
}
