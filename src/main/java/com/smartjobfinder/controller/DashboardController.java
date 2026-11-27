package com.smartjobfinder.controller;

import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.entity.ResumeProfile;
import com.smartjobfinder.entity.ScanRun;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.MatchStatus;
import com.smartjobfinder.enums.ScanStatus;
import com.smartjobfinder.repository.JobPostingRepository;
import com.smartjobfinder.repository.ScanRunRepository;
import com.smartjobfinder.service.job.ScanExecutionService;
import com.smartjobfinder.service.resume.ResumeProfileService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Controller
public class DashboardController {

    private final JobPostingRepository jobPostingRepository;
    private final ScanRunRepository scanRunRepository;
    private final ResumeProfileService resumeProfileService;
    private final JobFinderProperties properties;
    private final ScanExecutionService scanExecutionService;

    @org.springframework.beans.factory.annotation.Autowired
    public DashboardController(JobPostingRepository jobPostingRepository,
                               ScanRunRepository scanRunRepository,
                               ResumeProfileService resumeProfileService,
                               JobFinderProperties properties,
                               ScanExecutionService scanExecutionService) {
        this.jobPostingRepository = jobPostingRepository;
        this.scanRunRepository = scanRunRepository;
        this.resumeProfileService = resumeProfileService;
        this.properties = properties;
        this.scanExecutionService = scanExecutionService;
    }

    public DashboardController(JobPostingRepository jobPostingRepository,
                               ScanRunRepository scanRunRepository,
                               ResumeProfileService resumeProfileService,
                               JobFinderProperties properties) {
        this(jobPostingRepository, scanRunRepository, resumeProfileService, properties, null);
    }

    @GetMapping({"/", "/dashboard"})
    public String viewDashboard(
            @RequestParam(name = "status", required = false) String statusFilter,
            @RequestParam(name = "minScore", required = false) BigDecimal minScoreFilter,
            @RequestParam(name = "company", required = false) String companyFilter,
            @RequestParam(name = "location", required = false) String locationFilter,
            Model model) {

        // Metric Card Counts
        long totalDiscovered = jobPostingRepository.count();
        long postedWithin24h = jobPostingRepository.countPostedSince(LocalDateTime.now(ZoneId.of("Asia/Kolkata")).minusHours(24));
        long jobsQualified = jobPostingRepository.countByMatchStatus(MatchStatus.QUALIFIED);
        long jobsNearMiss = jobPostingRepository.countByMatchStatus(MatchStatus.NEAR_MISS);
        long jobsManualReview = jobPostingRepository.countByMatchStatus(MatchStatus.NEEDS_MANUAL_REVIEW);
        long jobsRejected = jobPostingRepository.countByMatchStatus(MatchStatus.REJECTED);
        long jobsAwaitingDescription = jobPostingRepository.countByDescriptionStatusNotAndMatchStatusNot(
                DescriptionStatus.DESCRIPTION_AVAILABLE, MatchStatus.REJECTED);

        Optional<ScanRun> lastScan = scanRunRepository.findFirstByOrderByStartedAtDesc();
        Optional<ResumeProfile> activeProfile = resumeProfileService.getActiveProfile();

        // Filter Jobs Table
        List<JobPosting> allJobs = jobPostingRepository.findAllByOrderByCreatedAtDesc();
        List<JobPosting> filteredJobs = allJobs.stream()
                .filter(j -> {
                    if (statusFilter != null && !statusFilter.isBlank() && !statusFilter.equalsIgnoreCase("ALL")) {
                        if (!j.getMatchStatus().name().equalsIgnoreCase(statusFilter)) return false;
                    }
                    if (minScoreFilter != null) {
                        if (j.getMatchScore() == null || j.getMatchScore().compareTo(minScoreFilter) < 0) return false;
                    }
                    if (companyFilter != null && !companyFilter.isBlank()) {
                        if (j.getCompany() == null || !j.getCompany().toLowerCase().contains(companyFilter.toLowerCase().trim())) return false;
                    }
                    if (locationFilter != null && !locationFilter.isBlank()) {
                        if (j.getLocation() == null || !j.getLocation().toLowerCase().contains(locationFilter.toLowerCase().trim())) return false;
                    }
                    return true;
                })
                .collect(Collectors.toList());

        model.addAttribute("totalDiscovered", totalDiscovered);
        model.addAttribute("postedWithin24h", postedWithin24h);
        model.addAttribute("jobsQualified", jobsQualified);
        model.addAttribute("jobsNearMiss", jobsNearMiss);
        model.addAttribute("jobsManualReview", jobsManualReview);
        model.addAttribute("jobsRejected", jobsRejected);
        model.addAttribute("jobsAwaitingDescription", jobsAwaitingDescription);
        model.addAttribute("lastScan", lastScan.orElse(null));
        model.addAttribute("scanInProgress", scanExecutionService != null && scanExecutionService.isScanInProgress());
        model.addAttribute("interruptedScansCount", scanRunRepository.countByStatus(ScanStatus.INTERRUPTED));
        model.addAttribute("inProgressScansInDb", scanRunRepository.countByStatus(ScanStatus.IN_PROGRESS));
        model.addAttribute("nextScan", "08:00 AM / 08:00 PM (Asia/Kolkata)");
        model.addAttribute("currentResumeFile", activeProfile.map(ResumeProfile::getFileName).orElse("None Uploaded"));
        model.addAttribute("candidateExp", activeProfile.map(ResumeProfile::getExperienceYears)
                .orElse(properties.getCandidate().getExperienceYears()));
        model.addAttribute("jobs", filteredJobs);
        model.addAttribute("statusFilter", statusFilter != null ? statusFilter : "ALL");
        model.addAttribute("minScoreFilter", minScoreFilter);
        model.addAttribute("companyFilter", companyFilter);
        model.addAttribute("locationFilter", locationFilter);

        return "dashboard";
    }
}

