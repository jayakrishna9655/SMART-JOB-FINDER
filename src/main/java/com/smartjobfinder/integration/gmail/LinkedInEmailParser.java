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
import org.jsoup.select.Elements;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class LinkedInEmailParser {

    private static final Logger log = LoggerFactory.getLogger(LinkedInEmailParser.class);

    private static final ZoneId ZONE_KOLKATA = ZoneId.of("Asia/Kolkata");

    private static final Pattern RELATIVE_HOURS_PATTERN = Pattern.compile(
            "(\\d+)\\s*(?:hours?|hrs?)\\s*ago", Pattern.CASE_INSENSITIVE);
    private static final Pattern RELATIVE_MINS_PATTERN = Pattern.compile(
            "(\\d+)\\s*(?:minutes?|mins?)\\s*ago", Pattern.CASE_INSENSITIVE);
    private static final Pattern RELATIVE_DAYS_PATTERN = Pattern.compile(
            "(\\d+)\\s*(?:days?)\\s*ago", Pattern.CASE_INSENSITIVE);

    public List<DiscoveredJobDto> parseEmail(String emailBody, LocalDateTime emailReceivedAt) {
        if (emailBody == null || emailBody.isBlank()) {
            return Collections.emptyList();
        }

        List<DiscoveredJobDto> jobs = new ArrayList<>();
        Document doc = Jsoup.parse(emailBody);

        // Find all links containing linkedin job view URLs
        Elements jobLinks = doc.select("a[href*=/jobs/view/], a[href*=currentJobId=]");
        Set<String> seenJobIds = new HashSet<>();

        for (Element link : jobLinks) {
            String rawUrl = link.attr("href");
            String jobId = UrlNormalizationUtils.extractLinkedInJobId(rawUrl);

            if (jobId == null || seenJobIds.contains(jobId)) {
                continue;
            }

            // A job card often starts with a logo link that has no text, so keep looking for this job's title link
            String title = extractJobTitle(link);
            if (title.isBlank() || title.equalsIgnoreCase("view job") || title.equalsIgnoreCase("apply")) {
                continue;
            }
            seenJobIds.add(jobId);

            Element parentContainer = findJobContainer(link);
            String containerText = parentContainer != null ? parentContainer.text() : link.text();

            String company = extractCompany(parentContainer, title);
            String location = extractLocation(containerText);
            WorkMode workMode = WorkMode.fromString(containerText);
            LocalDateTime postedAt = parsePostingDate(containerText, emailReceivedAt);

            DiscoveredJobDto job = new DiscoveredJobDto();
            job.setExternalJobId(jobId);
            job.setTitle(title);
            job.setCompany(company != null && !company.isBlank() ? company : "Unknown Company");
            job.setLocation(location != null && !location.isBlank() ? location : "Location Unspecified");
            job.setWorkMode(workMode);
            job.setOriginalUrl(rawUrl);
            job.setNormalizedUrl(UrlNormalizationUtils.normalizeUrl(rawUrl));
            job.setPostedAt(postedAt);
            job.setPostedAtSource(postedAt != null ? PostedDateSource.EMAIL_TEXT : null);
            job.setEmailReceivedAt(emailReceivedAt);
            // The email holds only a preview; the full description comes from a description provider
            job.setEmailSnippet(containerText);
            job.setSource(JobSourceType.LINKEDIN_EMAIL);
            job.setDescriptionStatus(DescriptionStatus.PENDING_ENRICHMENT);

            jobs.add(job);
        }

        log.info("Extracted {} unique jobs from LinkedIn email", jobs.size());
        if (jobs.isEmpty()) {
            log.warn("No jobs found in LinkedIn email: {} links, {} job links. Link shapes: {}",
                    doc.select("a[href]").size(), jobLinks.size(), linkShapes(doc));
        }
        return jobs;
    }

    /** Link addresses without their tracking parts, to show why an email could not be read. */
    private List<String> linkShapes(Document doc) {
        return doc.select("a[href]").stream()
                .map(link -> link.attr("href").split("[?#]")[0])
                .map(url -> url.substring(0, Math.min(url.length(), 70)))
                .distinct()
                .limit(8)
                .toList();
    }

    private String extractJobTitle(Element link) {
        String text = link.text().trim();
        if (!text.isEmpty() && !text.equalsIgnoreCase("view job") && !text.equalsIgnoreCase("see job")) {
            return text;
        }

        // Check if there is an enclosing header or bold element
        Element parent = link.parent();
        if (parent != null) {
            Elements headers = parent.select("h1, h2, h3, h4, strong, b");
            for (Element h : headers) {
                if (!h.text().isBlank()) {
                    return h.text().trim();
                }
            }
        }
        return "";
    }

    private Element findJobContainer(Element link) {
        Element curr = link;
        // Traverse up to 4 parents to find a table cell or div container representing the job card
        for (int i = 0; i < 4 && curr.parent() != null; i++) {
            curr = curr.parent();
            if ("td".equalsIgnoreCase(curr.tagName()) || "div".equalsIgnoreCase(curr.tagName()) || "li".equalsIgnoreCase(curr.tagName())) {
                if (curr.text().length() > link.text().length() + 10) {
                    return curr;
                }
            }
        }
        return link.parent();
    }

    private String extractCompany(Element container, String title) {
        if (container == null) return "Unknown Company";
        String text = container.text();

        // Check if title is at the beginning, company often follows
        if (text.contains(title)) {
            String remainder = text.substring(text.indexOf(title) + title.length()).trim();
            // Company name is usually the next phrase before a location or bullet
            String[] parts = remainder.split("[·•|,\n-]");
            if (parts.length > 0 && !parts[0].isBlank()) {
                String potentialCompany = parts[0].trim();
                if (potentialCompany.length() < 50 && !potentialCompany.toLowerCase().contains("ago")) {
                    return potentialCompany;
                }
            }
        }
        return "Unknown Company";
    }

    private String extractLocation(String text) {
        if (text == null) return "Location Unspecified";
        String lower = text.toLowerCase();

        if (lower.contains("remote india") || (lower.contains("remote") && lower.contains("india"))) {
            return "Remote India";
        }
        if (lower.contains("hybrid") && lower.contains("chennai")) {
            return "Hybrid Chennai";
        }
        if (lower.contains("chennai")) {
            return "Chennai";
        }
        if (lower.contains("bengaluru") || lower.contains("bangalore")) {
            return "Bengaluru";
        }
        if (lower.contains("hyderabad")) {
            return "Hyderabad";
        }
        if (lower.contains("pune")) {
            return "Pune";
        }
        if (lower.contains("remote")) {
            return "Remote";
        }
        return "Location Unspecified";
    }

    /** Reads "3 hours ago" from the email, counted from when the email arrived, not from now. */
    private LocalDateTime parsePostingDate(String text, LocalDateTime emailReceivedAt) {
        LocalDateTime base = emailReceivedAt != null ? emailReceivedAt : LocalDateTime.now(ZONE_KOLKATA);
        if (text != null) {
            Matcher mHours = RELATIVE_HOURS_PATTERN.matcher(text);
            if (mHours.find()) {
                int hours = Integer.parseInt(mHours.group(1));
                return base.minusHours(hours);
            }

            Matcher mMins = RELATIVE_MINS_PATTERN.matcher(text);
            if (mMins.find()) {
                int mins = Integer.parseInt(mMins.group(1));
                return base.minusMinutes(mins);
            }

            Matcher mDays = RELATIVE_DAYS_PATTERN.matcher(text);
            if (mDays.find()) {
                int days = Integer.parseInt(mDays.group(1));
                return base.minusDays(days);
            }

            if (text.toLowerCase().contains("just now")) {
                return base;
            }
        }

        // The email's own date is when LinkedIn sent it, not when the job was posted
        return null;
    }
}

