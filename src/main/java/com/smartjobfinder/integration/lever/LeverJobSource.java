package com.smartjobfinder.integration.lever;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.enums.PostedDateSource;
import com.smartjobfinder.enums.WorkMode;
import com.smartjobfinder.integration.JobSourceProvider;
import com.smartjobfinder.integration.enrichment.BoardEntry;
import com.smartjobfinder.integration.http.JobBoardHttpClient;
import com.smartjobfinder.util.HtmlTextUtils;
import com.smartjobfinder.util.UrlNormalizationUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
public class LeverJobSource implements JobSourceProvider {

    private static final Logger log = LoggerFactory.getLogger(LeverJobSource.class);
    private static final String API_TEMPLATE = "https://api.lever.co/v0/postings/%s?mode=json";

    private final JobBoardHttpClient httpClient;
    private final boolean enabled;
    private final List<BoardEntry> sites;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<String> errors = new CopyOnWriteArrayList<>();

    public LeverJobSource(JobBoardHttpClient httpClient,
                          @Value("${jobfinder.lever.enabled:true}") boolean enabled,
                          @Value("${jobfinder.lever.sites:}") List<String> sites) {
        this.httpClient = httpClient;
        this.enabled = enabled;
        this.sites = BoardEntry.parseAll(sites);
    }

    @Override
    public JobSourceType getSourceType() {
        return JobSourceType.LEVER;
    }

    @Override
    public boolean isEnabled() {
        return enabled && !sites.isEmpty();
    }

    public List<BoardEntry> getSites() {
        return sites;
    }

    @Override
    public List<String> consumeErrors() {
        List<String> current = new ArrayList<>(errors);
        errors.clear();
        return current;
    }

    @Override
    public List<DiscoveredJobDto> fetchJobs(LocalDateTime since) {
        if (!isEnabled()) {
            return Collections.emptyList();
        }

        List<DiscoveredJobDto> discovered = new ArrayList<>();
        for (BoardEntry site : sites) {
            try {
                discovered.addAll(fetchSiteJobs(site));
            } catch (Exception e) {
                log.error("Failed to fetch Lever jobs for site '{}': {}", site.token(), e.getMessage());
                errors.add("site '" + site.token() + "': " + e.getMessage());
            }
        }
        return discovered;
    }

    public List<DiscoveredJobDto> fetchSiteJobs(BoardEntry site) throws Exception {
        JobBoardHttpClient.Response response = httpClient.get(String.format(API_TEMPLATE, site.token()));
        if (response.status() != 200) {
            throw new IOException("Lever API returned HTTP " + response.status());
        }
        try (InputStream is = new ByteArrayInputStream(response.body().getBytes(StandardCharsets.UTF_8))) {
            return parseLeverPayload(is, companyName(site));
        }
    }

    /** Lever has no company name field, so this is the configured name or the site token. */
    public String companyName(BoardEntry site) {
        return site.companyName() != null ? site.companyName() : site.token();
    }

    /** The requirements are in "lists" and "additional", not in the main description. */
    private String fullDescription(JsonNode node) {
        StringBuilder text = new StringBuilder(node.path("descriptionPlain").asText(
                HtmlTextUtils.toPlainText(node.path("description").asText(""))));
        for (JsonNode list : node.path("lists")) {
            text.append("\n").append(list.path("text").asText(""))
                    .append("\n").append(HtmlTextUtils.toPlainText(list.path("content").asText("")));
        }
        String additional = node.path("additionalPlain").asText("");
        if (!additional.isBlank()) {
            text.append("\n").append(additional);
        }
        return text.toString().trim();
    }

    public List<DiscoveredJobDto> parseLeverPayload(InputStream is, String companyName) throws Exception {
        List<DiscoveredJobDto> list = new ArrayList<>();
        JsonNode root = objectMapper.readTree(is);
        if (root != null && root.isArray()) {
            for (JsonNode node : root) {
                String id = node.path("id").asText();
                String title = node.path("text").asText();
                String hostedUrl = node.path("hostedUrl").asText();
                String description = fullDescription(node);
                String location = node.path("categories").path("location").asText("Unknown Location");
                String commitment = node.path("categories").path("commitment").asText("");

                LocalDateTime postedAt = null;
                if (node.has("createdAt")) {
                    long epoch = node.path("createdAt").asLong();
                    postedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(epoch), ZoneId.of("Asia/Kolkata"));
                }

                DiscoveredJobDto job = new DiscoveredJobDto();
                job.setExternalJobId(id);
                job.setTitle(title);
                job.setCompany(companyName);
                job.setLocation(location);
                job.setWorkMode(WorkMode.fromString(location + " " + commitment + " " + description));
                job.setOriginalUrl(hostedUrl);
                job.setNormalizedUrl(UrlNormalizationUtils.normalizeUrl(hostedUrl));
                job.setJobDescription(description);
                job.setPostedAt(postedAt);
                job.setPostedAtSource(postedAt != null ? PostedDateSource.LEVER : null);
                job.setSource(JobSourceType.LEVER);
                job.setDescriptionStatus(DescriptionStatus.DESCRIPTION_AVAILABLE);
                job.setDescriptionSource(DescriptionSource.LEVER);
                job.setDescriptionSourceUrl(hostedUrl);

                list.add(job);
            }
        }
        return list;
    }
}
