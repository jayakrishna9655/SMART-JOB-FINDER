package com.smartjobfinder.integration.gmail;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.enums.PostedDateSource;
import com.smartjobfinder.enums.WorkMode;
import com.smartjobfinder.util.UrlNormalizationUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class LinkedInEmailParser {

    private static final Logger log = LoggerFactory.getLogger(LinkedInEmailParser.class);
    private static final ZoneId ZONE_KOLKATA = ZoneId.of("Asia/Kolkata");

    public static final String UNKNOWN_COMPANY = "Unknown Company";
    public static final String UNKNOWN_LOCATION = "Location Unspecified";
    public static final String LAYOUT_CARD_LINK = "CARD_LINK";
    public static final String LAYOUT_TITLE_LINK = "TITLE_LINK";
    public static final String LAYOUT_LINK_TEXT = "LINK_TEXT";

    private static final Pattern FIELD_SEPARATOR = Pattern.compile("\\s+[\u00B7\u2022\u22C5]\\s+");
    private static final Pattern BADGE = Pattern.compile(
            "(?i)^(actively recruiting|easy apply|promoted|be an early applicant|new|viewed|top applicant|fast growing|in your network|hiring|urgently hiring|reposted|applied|saved|apply with (your )?(resume|profile).*|your profile matches.*|response insights.*|\\d+\\+?\\s+(connections?|school alumni|alumni|company alumni|applicants?)(\\s+work here)?|.*\\bconnections? works? here)$"
    );
    private static final Pattern GENERIC_LINK_TEXT = Pattern.compile("(?i)^(view job|see job|apply|apply now|view|see more|easy apply)$");
    private static final Pattern SALARY = Pattern.compile("(?i)(\u20B9|\\$|€|£|\\bINR\\b|\\bUSD\\b|\\bLPA\\b|\\blakhs?\\b|/\\s*(yr|year|month|mo|hr|hour)\\b)");
    private static final Pattern EXPERIENCE = Pattern.compile("(?i)^\\d+(\\.\\d+)?\\s*(\\+|-\\s*\\d+(\\.\\d+)?)?\\s*(years?|yrs?)\\b.*$");
    private static final Pattern WORK_MODE_LABEL = Pattern.compile("(?i)^(remote|hybrid|on-?site|in-office)$");
    private static final Pattern WORK_MODE_IN_PARENS = Pattern.compile("(?i)\\s*\\((remote|hybrid|on-?site)\\)\\s*$");
    private static final Pattern RELATIVE_HOURS_PATTERN = Pattern.compile("(\\d+)\\s*(?:hours?|hrs?)\\s*ago", Pattern.CASE_INSENSITIVE);
    private static final Pattern RELATIVE_MINS_PATTERN = Pattern.compile("(\\d+)\\s*(?:minutes?|mins?)\\s*ago", Pattern.CASE_INSENSITIVE);
    private static final Pattern RELATIVE_DAYS_PATTERN = Pattern.compile("(\\d+)\\s*(?:days?)\\s*ago", Pattern.CASE_INSENSITIVE);

    private static final List<String> MANAGEMENT_PHRASES = List.of(
            "turned off your job alert",
            "continue receiving job alerts",
            "keep receiving job alerts",
            "keep getting job alerts",
            "your job alert has been created",
            "your job alert was created",
            "job alert has been turned off",
            "paused your job alert",
            "unsubscribed from job alert",
            "there are no new jobs",
            "no new jobs match"
    );

    public List<DiscoveredJobDto> parseEmail(String emailBody, LocalDateTime emailReceivedAt) {
        if (emailBody == null || emailBody.isBlank()) {
            return Collections.emptyList();
        }

        Document doc = Jsoup.parse(emailBody);
        Map<String, List<Element>> linksByJob = new LinkedHashMap<>();
        for (Element link : doc.select("a[href*=/jobs/view/], a[href*=currentJobId=]")) {
            String jobId = UrlNormalizationUtils.extractLinkedInJobId(link.attr("href"));
            if (jobId != null) {
                linksByJob.computeIfAbsent(jobId, id -> new ArrayList<>()).add(link);
            }
        }

        List<DiscoveredJobDto> jobs = new ArrayList<>();
        for (Map.Entry<String, List<Element>> entry : linksByJob.entrySet()) {
            Element card = cardFor(entry.getValue(), entry.getKey(), linksByJob.keySet());
            Optional<CardFields> fields = readCardLink(entry.getValue())
                    .or(() -> readTitleLink(entry.getValue(), card))
                    .or(() -> readLinkText(entry.getValue()));
            if (fields.isPresent()) {
                jobs.add(toJob(entry.getKey(), entry.getValue(), card, fields.get(), emailReceivedAt));
            }
        }

        log.info("Extracted {} unique jobs from LinkedIn email", jobs.size());
        if (jobs.isEmpty()) {
            log.warn("No jobs found in LinkedIn email: {} links, {} job links. Link shapes: {}",
                    doc.select("a[href]").size(), linksByJob.size(), linkShapes(doc));
        }
        return jobs;
    }

    public boolean isJobAlertManagementNotice(String subject, String emailBody) {
        String text = ((subject != null ? subject : "") + " " + (emailBody != null ? Jsoup.parse(emailBody).text() : ""))
                .toLowerCase(Locale.ROOT)
                .replace('\u2019', '\'');
        return MANAGEMENT_PHRASES.stream().anyMatch(text::contains);
    }

    private Element cardFor(List<Element> links, String jobId, Set<String> allJobIds) {
        Element card = links.get(0);
        while (card.parent() != null
                && !"body".equals(card.parent().normalName())
                && !containsOtherJob(card.parent(), jobId, allJobIds)) {
            card = card.parent();
        }
        return card;
    }

    private boolean containsOtherJob(Element element, String jobId, Set<String> allJobIds) {
        if (allJobIds.size() < 2) {
            return false;
        }
        for (Element link : element.select("a[href*=/jobs/view/], a[href*=currentJobId=]")) {
            String id = UrlNormalizationUtils.extractLinkedInJobId(link.attr("href"));
            if (id != null && !id.equals(jobId)) {
                return true;
            }
        }
        return false;
    }

    private Optional<CardFields> readCardLink(List<Element> links) {
        Element best = null;
        List<String> bestLines = List.of();
        for (Element link : links) {
            List<String> lines = JobCardLines.of(link);
            if (lines.size() > bestLines.size()) {
                best = link;
                bestLines = lines;
            }
        }
        List<String> content = withoutBadges(bestLines);
        return best != null && content.size() >= 2
                ? Optional.of(details(content.get(0), content.subList(1, content.size()), logoNames(best), LAYOUT_CARD_LINK))
                : Optional.empty();
    }

    private Optional<CardFields> readTitleLink(List<Element> links, Element card) {
        for (Element link : links) {
            List<String> linkLines = withoutBadges(JobCardLines.of(link));
            if (linkLines.size() == 1 && !GENERIC_LINK_TEXT.matcher(linkLines.get(0)).matches()) {
                String title = linkLines.get(0);
                Element area = link;
                while (area != card && area.parent() != null) {
                    area = area.parent();
                    List<String> lines = JobCardLines.of(area);
                    int titleAt = lines.indexOf(title);
                    if (titleAt >= 0) {
                        List<String> after = withoutBadges(lines.subList(titleAt + 1, lines.size()));
                        if (after.stream().anyMatch(line -> FIELD_SEPARATOR.matcher(line).find())) {
                            return Optional.of(details(title, after, logoNames(card), LAYOUT_TITLE_LINK));
                        }
                    }
                }
                return Optional.of(new CardFields(title, null, null, null, null, null, null, LAYOUT_LINK_TEXT));
            }
        }
        return Optional.empty();
    }

    private Optional<CardFields> readLinkText(List<Element> links) {
        for (Element link : links) {
            String text = link.text().trim();
            if (!text.isEmpty() && !GENERIC_LINK_TEXT.matcher(text).matches()) {
                return Optional.of(new CardFields(text, null, null, null, null, null, null, LAYOUT_LINK_TEXT));
            }
        }
        return Optional.empty();
    }

    private CardFields details(String title, List<String> lines, Set<String> logoNames, String layout) {
        String company = null;
        String location = null;
        String workMode = null;
        String salary = null;
        String experience = null;
        String postedAgo = null;
        List<String> plainLines = new ArrayList<>();

        for (String line : lines) {
            if (company == null && FIELD_SEPARATOR.matcher(line).find()) {
                String[] parts = FIELD_SEPARATOR.split(line);
                company = blankToNull(parts[0]);
                for (int i = 1; i < parts.length; i++) {
                    String part = parts[i].trim();
                    if (isPostedAgo(part)) {
                        postedAgo = part;
                    } else if (WORK_MODE_LABEL.matcher(part).matches()) {
                        workMode = part;
                    } else if (SALARY.matcher(part).find() && part.matches(".*\\d.*")) {
                        salary = part;
                    } else if (location == null) {
                        location = part;
                    }
                }
            } else if (isPostedAgo(line)) {
                postedAgo = line;
            } else if (WORK_MODE_LABEL.matcher(line).matches()) {
                workMode = line;
            } else if (salary == null && SALARY.matcher(line).find() && line.matches(".*\\d.*")) {
                salary = line;
            } else if (experience == null && EXPERIENCE.matcher(line).matches()) {
                experience = line;
            } else {
                plainLines.add(line);
            }
        }

        if (company == null && !plainLines.isEmpty() && logoNames.contains(plainLines.get(0).toLowerCase(Locale.ROOT))) {
            company = plainLines.get(0);
            if (plainLines.size() > 1) {
                location = plainLines.get(1);
            }
        }

        if (location != null) {
            Matcher inParens = WORK_MODE_IN_PARENS.matcher(location);
            if (inParens.find()) {
                workMode = inParens.group(1);
                location = location.substring(0, inParens.start()).trim();
            }
        }

        return new CardFields(title, company, blankToNull(location), workMode, salary, experience, postedAgo, layout);
    }

    private DiscoveredJobDto toJob(String jobId, List<Element> links, Element card, CardFields fields, LocalDateTime emailReceivedAt) {
        String rawUrl = links.get(0).attr("href");
        LocalDateTime postedAt = fields.postedAgo() != null ? parsePostingDate(fields.postedAgo(), emailReceivedAt) : null;

        DiscoveredJobDto job = new DiscoveredJobDto();
        job.setExternalJobId(jobId);
        job.setTitle(fields.title());
        job.setCompany(fields.company() != null ? fields.company() : UNKNOWN_COMPANY);
        job.setLocation(fields.location() != null ? fields.location() : UNKNOWN_LOCATION);
        String modeText = fields.workModeLabel() != null ? fields.workModeLabel() : fields.location();
        job.setWorkMode(modeText != null ? WorkMode.fromString(modeText) : WorkMode.UNKNOWN);
        job.setSalaryInformation(fields.salary());
        job.setExperienceRequired(fields.experience());
        job.setOriginalUrl(rawUrl);
        job.setNormalizedUrl(UrlNormalizationUtils.normalizeUrl(rawUrl));
        job.setPostedAt(postedAt);
        job.setPostedAtSource(postedAt != null ? PostedDateSource.EMAIL_TEXT : null);
        job.setEmailReceivedAt(emailReceivedAt);
        job.setEmailSnippet(String.join(" | ", JobCardLines.of(card)));
        job.setSource(JobSourceType.LINKEDIN_EMAIL);
        job.setDescriptionStatus(DescriptionStatus.PENDING_ENRICHMENT);
        job.setParseLayout(fields.layout());
        return job;
    }

    private static List<String> withoutBadges(List<String> lines) {
        return lines.stream().filter(line -> !BADGE.matcher(line).matches()).toList();
    }

    private static Set<String> logoNames(Element element) {
        Set<String> names = new HashSet<>();
        for (Element img : element.select("img[alt]")) {
            String alt = img.attr("alt").trim();
            if (!alt.isEmpty()) {
                names.add(alt.toLowerCase(Locale.ROOT));
            }
        }
        return names;
    }

    private static boolean isPostedAgo(String text) {
        return RELATIVE_HOURS_PATTERN.matcher(text).find()
                || RELATIVE_MINS_PATTERN.matcher(text).find()
                || RELATIVE_DAYS_PATTERN.matcher(text).find()
                || text.equalsIgnoreCase("just now");
    }

    private static String blankToNull(String value) {
        return value != null && !value.isBlank() ? value.trim() : null;
    }

    private List<String> linkShapes(Document doc) {
        return doc.select("a[href]").stream()
                .map(link -> link.attr("href").split("[?#]")[0])
                .map(url -> url.substring(0, Math.min(url.length(), 70)))
                .distinct()
                .limit(8)
                .toList();
    }

    private LocalDateTime parsePostingDate(String text, LocalDateTime emailReceivedAt) {
        LocalDateTime base = emailReceivedAt != null ? emailReceivedAt : LocalDateTime.now(ZONE_KOLKATA);
        Matcher mHours = RELATIVE_HOURS_PATTERN.matcher(text);
        if (mHours.find()) {
            return base.minusHours(Integer.parseInt(mHours.group(1)));
        }
        Matcher mMins = RELATIVE_MINS_PATTERN.matcher(text);
        if (mMins.find()) {
            return base.minusMinutes(Integer.parseInt(mMins.group(1)));
        }
        Matcher mDays = RELATIVE_DAYS_PATTERN.matcher(text);
        if (mDays.find()) {
            return base.minusDays(Integer.parseInt(mDays.group(1)));
        }
        return text.equalsIgnoreCase("just now") ? base : null;
    }

    record CardFields(
            String title,
            String company,
            String location,
            String workModeLabel,
            String salary,
            String experience,
            String postedAgo,
            String layout) {
    }
}
