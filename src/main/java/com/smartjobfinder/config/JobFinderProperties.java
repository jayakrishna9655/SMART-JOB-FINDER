package com.smartjobfinder.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Configuration
@ConfigurationProperties(prefix = "jobfinder")
public class JobFinderProperties {

    private Schedule schedule = new Schedule();
    private Matching matching = new Matching();
    private Freshness freshness = new Freshness();
    private Candidate candidate = new Candidate();
    private Salary salary = new Salary();
    private Output output = new Output();
    private Storage storage = new Storage();
    private Gmail gmail = new Gmail();
    private Telegram telegram = new Telegram();

    public static class Schedule {
        private boolean enabled = true;
        private String cron = "0 0 8,20 * * *";
        private String timezone = "Asia/Kolkata";
        private int catchUpHours = 12;
        private int heartbeatIntervalSeconds = 60;
        private int staleTimeoutMinutes = 5;

        public int getHeartbeatIntervalSeconds() { return heartbeatIntervalSeconds; }
        public void setHeartbeatIntervalSeconds(int heartbeatIntervalSeconds) { this.heartbeatIntervalSeconds = heartbeatIntervalSeconds; }
        public int getStaleTimeoutMinutes() { return staleTimeoutMinutes; }
        public void setStaleTimeoutMinutes(int staleTimeoutMinutes) { this.staleTimeoutMinutes = staleTimeoutMinutes; }
        public int getCatchUpHours() { return catchUpHours; }
        public void setCatchUpHours(int catchUpHours) { this.catchUpHours = catchUpHours; }
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getCron() { return cron; }
        public void setCron(String cron) { this.cron = cron; }
        public String getTimezone() { return timezone; }
        public void setTimezone(String timezone) { this.timezone = timezone; }
    }

    public static class Matching {
        private BigDecimal minimumScore = new BigDecimal("90");
        private BigDecimal nearMissScore = new BigDecimal("75");
        private Weights weights = new Weights();

        public BigDecimal getNearMissScore() { return nearMissScore; }
        public void setNearMissScore(BigDecimal nearMissScore) { this.nearMissScore = nearMissScore; }
        public BigDecimal getMinimumScore() { return minimumScore; }
        public void setMinimumScore(BigDecimal minimumScore) { this.minimumScore = minimumScore; }
        public Weights getWeights() { return weights; }
        public void setWeights(Weights weights) { this.weights = weights; }
    }

    public static class Weights {
        private int technicalSkills = 45;
        private int roleAlignment = 20;
        private int experienceAlignment = 15;
        private int responsibilities = 10;
        private int locationCompatibility = 5;
        private int workSchedule = 5;

        public int getTechnicalSkills() { return technicalSkills; }
        public void setTechnicalSkills(int technicalSkills) { this.technicalSkills = technicalSkills; }
        public int getRoleAlignment() { return roleAlignment; }
        public void setRoleAlignment(int roleAlignment) { this.roleAlignment = roleAlignment; }
        public int getExperienceAlignment() { return experienceAlignment; }
        public void setExperienceAlignment(int experienceAlignment) { this.experienceAlignment = experienceAlignment; }
        public int getResponsibilities() { return responsibilities; }
        public void setResponsibilities(int responsibilities) { this.responsibilities = responsibilities; }
        public int getLocationCompatibility() { return locationCompatibility; }
        public void setLocationCompatibility(int locationCompatibility) { this.locationCompatibility = locationCompatibility; }
        public int getWorkSchedule() { return workSchedule; }
        public void setWorkSchedule(int workSchedule) { this.workSchedule = workSchedule; }
    }

    public static class Freshness {
        private int maxAgeHours = 72;

        public int getMaxAgeHours() { return maxAgeHours; }
        public void setMaxAgeHours(int maxAgeHours) { this.maxAgeHours = maxAgeHours; }
    }

    public static class Candidate {
        private String name = "Candidate";
        private BigDecimal experienceYears = new BigDecimal("1.5");
        private List<String> preferredLocations = new ArrayList<>();
        private List<String> targetRoles = new ArrayList<>();
        private List<String> coreTechnologies = new ArrayList<>();
        private List<String> additionalTechnologies = new ArrayList<>();

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public BigDecimal getExperienceYears() { return experienceYears; }
        public void setExperienceYears(BigDecimal experienceYears) { this.experienceYears = experienceYears; }
        public List<String> getPreferredLocations() { return preferredLocations; }
        public void setPreferredLocations(List<String> preferredLocations) { this.preferredLocations = preferredLocations; }
        public List<String> getTargetRoles() { return targetRoles; }
        public void setTargetRoles(List<String> targetRoles) { this.targetRoles = targetRoles; }
        public List<String> getCoreTechnologies() { return coreTechnologies; }
        public void setCoreTechnologies(List<String> coreTechnologies) { this.coreTechnologies = coreTechnologies; }
        public List<String> getAdditionalTechnologies() { return additionalTechnologies; }
        public void setAdditionalTechnologies(List<String> additionalTechnologies) { this.additionalTechnologies = additionalTechnologies; }
    }

    public static class Salary {
        private Integer targetMonthlyInHand = 40000;
        private boolean hardFilter = false;

        public Integer getTargetMonthlyInHand() { return targetMonthlyInHand; }
        public void setTargetMonthlyInHand(Integer targetMonthlyInHand) { this.targetMonthlyInHand = targetMonthlyInHand; }
        public boolean isHardFilter() { return hardFilter; }
        public void setHardFilter(boolean hardFilter) { this.hardFilter = hardFilter; }
    }

    public static class Output {
        private String directory = "./output";
        private String matchedFile = "./output/matched_jobs.txt";
        private String manualReviewFile = "./output/manual_review_jobs.txt";
        private String csvFile = "./output/all_scanned_jobs.csv";
        private String summaryFile = "./output/scan_summary.txt";
        private String nearMissFile = "./output/near_miss_jobs.txt";

        public String getDirectory() { return directory; }
        public void setDirectory(String directory) { this.directory = directory; }
        public String getMatchedFile() { return matchedFile; }
        public void setMatchedFile(String matchedFile) { this.matchedFile = matchedFile; }
        public String getManualReviewFile() { return manualReviewFile; }
        public void setManualReviewFile(String manualReviewFile) { this.manualReviewFile = manualReviewFile; }
        public String getCsvFile() { return csvFile; }
        public void setCsvFile(String csvFile) { this.csvFile = csvFile; }
        public String getNearMissFile() { return nearMissFile; }
        public void setNearMissFile(String nearMissFile) { this.nearMissFile = nearMissFile; }
        public String getSummaryFile() { return summaryFile; }
        public void setSummaryFile(String summaryFile) { this.summaryFile = summaryFile; }
    }

    public static class Storage {
        private String resumeUploadDir = "./data/resume";

        public String getResumeUploadDir() { return resumeUploadDir; }
        public void setResumeUploadDir(String resumeUploadDir) { this.resumeUploadDir = resumeUploadDir; }
    }

    public static class Telegram {
        private String botToken = "";
        private String chatId = "";
        private String apiBaseUrl = "https://api.telegram.org";

        public String getBotToken() { return botToken; }
        public void setBotToken(String botToken) { this.botToken = botToken; }
        public String getChatId() { return chatId; }
        public void setChatId(String chatId) { this.chatId = chatId; }
        public String getApiBaseUrl() { return apiBaseUrl; }
        public void setApiBaseUrl(String apiBaseUrl) { this.apiBaseUrl = apiBaseUrl; }
    }

    public static class Gmail {
        private String credentialsPath = "./credentials/credentials.json";
        private String tokensDir = "./credentials/tokens";
        private String applicationName = "SmartJobFinder";
        private RateLimit rateLimit = new RateLimit();

        /** Pace and quota estimate for Gmail full message requests (messages.get, format=full). */
        public static class RateLimit {
            private boolean enabled = true;
            private long minimumIntervalMs = 1200;
            private int maxMessagesPerMinute = 50;
            private long cooldownSeconds = 60;
            private int fullMessageQuotaUnits = 60;
            private int listQuotaUnits = 5;

            public boolean isEnabled() { return enabled; }
            public void setEnabled(boolean enabled) { this.enabled = enabled; }
            public long getMinimumIntervalMs() { return minimumIntervalMs; }
            public void setMinimumIntervalMs(long minimumIntervalMs) { this.minimumIntervalMs = minimumIntervalMs; }
            public int getMaxMessagesPerMinute() { return maxMessagesPerMinute; }
            public void setMaxMessagesPerMinute(int maxMessagesPerMinute) { this.maxMessagesPerMinute = maxMessagesPerMinute; }
            public long getCooldownSeconds() { return cooldownSeconds; }
            public void setCooldownSeconds(long cooldownSeconds) { this.cooldownSeconds = cooldownSeconds; }
            public int getFullMessageQuotaUnits() { return fullMessageQuotaUnits; }
            public void setFullMessageQuotaUnits(int fullMessageQuotaUnits) { this.fullMessageQuotaUnits = fullMessageQuotaUnits; }
            public int getListQuotaUnits() { return listQuotaUnits; }
            public void setListQuotaUnits(int listQuotaUnits) { this.listQuotaUnits = listQuotaUnits; }
        }

        public RateLimit getRateLimit() { return rateLimit; }
        public void setRateLimit(RateLimit rateLimit) { this.rateLimit = rateLimit; }
        public String getCredentialsPath() { return credentialsPath; }
        public void setCredentialsPath(String credentialsPath) { this.credentialsPath = credentialsPath; }
        public String getTokensDir() { return tokensDir; }
        public void setTokensDir(String tokensDir) { this.tokensDir = tokensDir; }
        public String getApplicationName() { return applicationName; }
        public void setApplicationName(String applicationName) { this.applicationName = applicationName; }
    }

    public Schedule getSchedule() { return schedule; }
    public void setSchedule(Schedule schedule) { this.schedule = schedule; }
    public Matching getMatching() { return matching; }
    public void setMatching(Matching matching) { this.matching = matching; }
    public Freshness getFreshness() { return freshness; }
    public void setFreshness(Freshness freshness) { this.freshness = freshness; }
    public Candidate getCandidate() { return candidate; }
    public void setCandidate(Candidate candidate) { this.candidate = candidate; }
    public Salary getSalary() { return salary; }
    public void setSalary(Salary salary) { this.salary = salary; }
    public Output getOutput() { return output; }
    public void setOutput(Output output) { this.output = output; }
    public Storage getStorage() { return storage; }
    public void setStorage(Storage storage) { this.storage = storage; }
    public Telegram getTelegram() { return telegram; }
    public void setTelegram(Telegram telegram) { this.telegram = telegram; }
    public Gmail getGmail() { return gmail; }
    public void setGmail(Gmail gmail) { this.gmail = gmail; }
}

