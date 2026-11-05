package com.smartjobfinder.integration.greenhouse;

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
import org.jsoup.parser.Parser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
public class GreenhouseJobSource implements JobSourceProvider {

    private static final Logger log = LoggerFactory.getLogger(GreenhouseJobSource.class);
    private static final String API_TEMPLATE = "https://boards-api.greenhouse.io/v1/boards/%s/jobs?content=true";
    private static final String BOARD_TEMPLATE = "https://boards-api.greenhouse.io/v1/boards/%s";
    private static final ZoneId ZONE_KOLKATA = ZoneId.of("Asia/Kolkata");

    private final JobBoardHttpClient httpClient;
    private final boolean enabled;
    private final List<BoardEntry> boards;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<String> errors = new CopyOnWriteArrayList<>();
    private final Map<String, String> boardNames = new ConcurrentHashMap<>();

    public GreenhouseJobSource(JobBoardHttpClient httpClient,
                               @Value("${jobfinder.greenhouse.enabled:true}") boolean enabled,
                               @Value("${jobfinder.greenhouse.boards:}") List<String> boards) {
        this.httpClient = httpClient;
        this.enabled = enabled;
        this.boards = BoardEntry.parseAll(boards);
    }

    @Override
    public JobSourceType getSourceType() {
        return JobSourceType.GREENHOUSE;
    }

    @Override
    public boolean isEnabled() {
        return enabled && !boards.isEmpty();
    }

    public List<BoardEntry> getBoards() {
        return boards;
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
        for (BoardEntry board : boards) {
            try {
                discovered.addAll(fetchBoardJobs(board));
            } catch (Exception e) {
                log.error("Failed to fetch Greenhouse jobs for board '{}': {}", board.token(), e.getMessage());
                errors.add("board '" + board.token() + "': " + e.getMessage());
            }
        }
        return discovered;
    }

    public List<DiscoveredJobDto> fetchBoardJobs(BoardEntry board) throws Exception {
        JobBoardHttpClient.Response response = httpClient.get(String.format(API_TEMPLATE, board.token()));
        if (response.status() != 200) {
            throw new IOException("Greenhouse API returned HTTP " + response.status());
        }
        try (InputStream is = new ByteArrayInputStream(response.body().getBytes(StandardCharsets.UTF_8))) {
            return parseGreenhousePayload(is, companyName(board));
        }
    }

    /** The configured name, else the name the company gives its Greenhouse board, else the board token. */
    public String companyName(BoardEntry board) {
        if (board.companyName() != null) {
            return board.companyName();
        }
        return boardNames.computeIfAbsent(board.token(), token -> {
            try {
                JobBoardHttpClient.Response response = httpClient.get(String.format(BOARD_TEMPLATE, token));
                if (response.status() == 200) {
                    String name = objectMapper.readTree(response.body()).path("name").asText("");
                    if (!name.isBlank()) {
                        return name.trim();
                    }
                }
            } catch (Exception e) {
                log.warn("Could not read the company name of Greenhouse board '{}': {}", token, e.getMessage());
            }
            return token;
        });
    }

    public List<DiscoveredJobDto> parseGreenhousePayload(InputStream is, String companyName) throws Exception {
        List<DiscoveredJobDto> list = new ArrayList<>();
        JsonNode root = objectMapper.readTree(is);
        JsonNode jobsNode = root.get("jobs");
        if (jobsNode != null && jobsNode.isArray()) {
            for (JsonNode node : jobsNode) {
                String id = node.path("id").asText();
                String title = node.path("title").asText();
                String location = node.path("location").path("name").asText("Unknown Location");
                String absoluteUrl = node.path("absolute_url").asText();
                String contentHtml = node.path("content").asText("");
                // Greenhouse sends the HTML with its tags entity-escaped
                String plainTextDescription = HtmlTextUtils.toPlainText(Parser.unescapeEntities(contentHtml, false));

                // updated_at changes on any edit, so only first_published says when the job was posted
                LocalDateTime postedAt = null;
                String firstPublished = node.path("first_published").asText("");
                if (!firstPublished.isEmpty()) {
                    try {
                        postedAt = OffsetDateTime.parse(firstPublished).atZoneSameInstant(ZONE_KOLKATA).toLocalDateTime();
                    } catch (Exception e) {
                        log.warn("Unreadable first_published '{}' on Greenhouse job {}", firstPublished, id);
                    }
                }

                DiscoveredJobDto job = new DiscoveredJobDto();
                job.setExternalJobId(id);
                job.setTitle(title);
                job.setCompany(companyName);
                job.setLocation(location);
                job.setWorkMode(WorkMode.fromString(location + " " + plainTextDescription));
                job.setOriginalUrl(absoluteUrl);
                job.setNormalizedUrl(UrlNormalizationUtils.normalizeUrl(absoluteUrl));
                job.setJobDescription(plainTextDescription);
                job.setPostedAt(postedAt);
                job.setPostedAtSource(postedAt != null ? PostedDateSource.GREENHOUSE : null);
                job.setSource(JobSourceType.GREENHOUSE);
                job.setDescriptionStatus(DescriptionStatus.DESCRIPTION_AVAILABLE);
                job.setDescriptionSource(DescriptionSource.GREENHOUSE);
                job.setDescriptionSourceUrl(absoluteUrl);

                list.add(job);
            }
        }
        return list;
    }
}
