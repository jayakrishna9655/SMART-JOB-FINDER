package com.smartjobfinder.integration.enrichment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.PostedDateSource;
import com.smartjobfinder.integration.http.JobBoardHttpClient;
import com.smartjobfinder.util.HtmlTextUtils;
import org.jsoup.parser.Parser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class SmartRecruitersJobDescriptionProvider implements JobDescriptionProvider {

    private static final Logger log = LoggerFactory.getLogger(SmartRecruitersJobDescriptionProvider.class);
    private static final String API = "https://api.smartrecruiters.com/v1/companies/";
    private static final int PAGE_SIZE = 100;
    private static final int MAX_PAGES = 20;
    static final long MIN_REQUEST_INTERVAL_MS = 1000L;
    private static final ZoneId ZONE_KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final Pattern POSTING_URL = Pattern.compile(
            "(?i)(?:jobs|careers)\\.smartrecruiters\\.com/([^/?#]+)/(\\d{6,})");

    private final JobBoardHttpClient httpClient;
    private final List<BoardEntry> companies;
    private final LongSupplier clock;
    private final Sleeper sleeper;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, List<Posting>> listings = new ConcurrentHashMap<>();
    private final Map<String, Exception> failedCompanies = new ConcurrentHashMap<>();
    private final Map<String, Optional<DescriptionMatch>> details = new ConcurrentHashMap<>();
    private long nextRequestAt;

    @Autowired
    public SmartRecruitersJobDescriptionProvider(
            JobBoardHttpClient httpClient,
            @Value("${jobfinder.smartrecruiters.companies:}") List<String> companies) {
        this(httpClient, companies, System::currentTimeMillis, Thread::sleep);
    }

    SmartRecruitersJobDescriptionProvider(
            JobBoardHttpClient httpClient,
            List<String> companies,
            LongSupplier clock,
            Sleeper sleeper) {
        this.httpClient = httpClient;
        this.companies = BoardEntry.parseAll(companies);
        this.clock = clock;
        this.sleeper = sleeper;
    }

    @Override
    public DescriptionSource getSource() {
        return DescriptionSource.SMARTRECRUITERS;
    }

    @Override
    public boolean isEnabled() {
        return !companies.isEmpty();
    }

    @Override
    public void startScan() {
        listings.clear();
        failedCompanies.clear();
        details.clear();
    }

    static String companyName(BoardEntry entry) {
        return entry.companyName() != null ? entry.companyName() : entry.token();
    }

    @Override
    public Optional<DescriptionMatch> findDescription(DiscoveredJobDto job) throws Exception {
        Matcher url = POSTING_URL.matcher(job.getOriginalUrl() != null ? job.getOriginalUrl() : "");
        if (url.find()) {
            for (BoardEntry entry : companies) {
                if (entry.token().equalsIgnoreCase(url.group(1))) {
                    String id = url.group(2);
                    boolean listedPublicly = postings(entry).stream().anyMatch(p -> p.id().equals(id));
                    return listedPublicly
                            ? detail(entry, id, "SmartRecruiters posting ID " + id)
                            : Optional.empty();
                }
            }
            return Optional.empty();
        }

        Exception failure = null;
        for (BoardEntry entry : companies) {
            if (JobMatchingRules.sameCompany(job.getCompany(), companyName(entry))) {
                List<Posting> postings;
                try {
                    postings = postings(entry);
                } catch (Exception e) {
                    failure = e;
                    continue;
                }
                Optional<Posting> match = JobMatchingRules.uniqueMatch(
                                job.getTitle(),
                                job.getLocation(),
                                postings,
                                Posting::title,
                                Posting::location)
                        .filter(posting -> JobMatchingRules.compatibleLocation(job.getLocation(), posting.location()));
                if (match.isPresent()) {
                    return detail(
                            entry,
                            match.get().id(),
                            "same company, exact title and compatible location on SmartRecruiters '"
                                    + entry.token() + "' (posting " + match.get().id() + ")");
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
        return Optional.empty();
    }

    private List<Posting> postings(BoardEntry entry) throws Exception {
        Exception failed = failedCompanies.get(entry.token());
        if (failed != null) {
            throw failed;
        }
        List<Posting> cached = listings.get(entry.token());
        if (cached != null) {
            return cached;
        }
        try {
            cached = listAll(entry.token());
        } catch (Exception e) {
            failedCompanies.put(entry.token(), e);
            throw e;
        }
        listings.put(entry.token(), cached);
        return cached;
    }

    private List<Posting> listAll(String company) throws IOException {
        Map<String, Posting> byId = new LinkedHashMap<>();
        int total = Integer.MAX_VALUE;
        for (int page = 0; page < MAX_PAGES && page * PAGE_SIZE < total; page++) {
            JobBoardHttpClient.Response response = get(
                    API + encode(company) + "/postings?destination=PUBLIC&limit=" + PAGE_SIZE + "&offset=" + (page * PAGE_SIZE));
            if (response.status() != 200) {
                throw new IOException("SmartRecruiters returned HTTP " + response.status() + " for company '" + company + "'");
            }
            JsonNode root = objectMapper.readTree(response.body());
            total = root.path("totalFound").asInt(0);
            for (JsonNode node : root.path("content")) {
                String id = node.path("id").asText("");
                String title = node.path("name").asText("").trim();
                if (!id.isEmpty() && !title.isEmpty()) {
                    byId.putIfAbsent(id, new Posting(id, title, location(node.path("location"))));
                }
            }
            if (!root.path("content").elements().hasNext()) {
                break;
            }
        }
        log.info("SmartRecruiters '{}': {} public postings listed.", company, byId.size());
        return new ArrayList<>(byId.values());
    }

    private Optional<DescriptionMatch> detail(BoardEntry entry, String postingId, String evidence) throws IOException {
        Optional<DescriptionMatch> cached = details.get(postingId);
        if (cached != null) {
            return cached;
        }
        JobBoardHttpClient.Response response = get(API + encode(entry.token()) + "/postings/" + encode(postingId));
        Optional<DescriptionMatch> result;
        if (response.status() == 404) {
            result = Optional.empty();
        } else {
            if (response.status() != 200) {
                throw new IOException("SmartRecruiters returned HTTP " + response.status() + " for posting " + postingId);
            }
            result = toMatch(objectMapper.readTree(response.body()), entry, postingId, evidence);
        }
        details.put(postingId, result);
        return result;
    }

    Optional<DescriptionMatch> toMatch(JsonNode posting, BoardEntry entry, String postingId, String evidence) {
        if (!"PUBLIC".equalsIgnoreCase(posting.path("visibility").asText(""))) {
            log.info("SmartRecruiters posting {} is not public; not used.", postingId);
            return Optional.empty();
        }
        if (!posting.path("active").asBoolean(true) || !postingId.equals(posting.path("id").asText(postingId))) {
            log.info("SmartRecruiters posting {} is inactive or has another ID; not used.", postingId);
            return Optional.empty();
        }
        String companyIdentifier = posting.path("company").path("identifier").asText("");
        if (!companyIdentifier.isEmpty() && !companyIdentifier.equalsIgnoreCase(entry.token())) {
            log.info("SmartRecruiters posting {} belongs to '{}', not '{}'; not used.",
                    postingId, companyIdentifier, entry.token());
            return Optional.empty();
        }

        JsonNode sections = posting.path("jobAd").path("sections");
        StringBuilder text = new StringBuilder();
        for (String section : List.of("jobDescription", "qualifications", "additionalInformation")) {
            JsonNode part = sections.path(section);
            String body = HtmlTextUtils.toPlainText(Parser.unescapeEntities(part.path("text").asText(""), false)).trim();
            if (!body.isEmpty()) {
                String heading = part.path("title").asText("").trim();
                text.append(heading.isEmpty() ? "" : heading + "\n").append(body).append("\n\n");
            }
        }

        LocalDateTime postedAt = null;
        String released = posting.path("releasedDate").asText("");
        if (!released.isEmpty()) {
            try {
                postedAt = OffsetDateTime.parse(released).atZoneSameInstant(ZONE_KOLKATA).toLocalDateTime();
            } catch (Exception e) {
                log.warn("Unreadable releasedDate '{}' on SmartRecruiters posting {}", released, postingId);
            }
        }

        String url = posting.path("postingUrl").asText(posting.path("applyUrl").asText(""));
        return Optional.of(new DescriptionMatch(
                DescriptionSource.SMARTRECRUITERS,
                text.toString().trim(),
                url,
                postedAt,
                postedAt != null ? PostedDateSource.SMARTRECRUITERS : null,
                location(posting.path("location")),
                evidence,
                postingId
        ));
    }

    private synchronized JobBoardHttpClient.Response get(String url) throws IOException {
        long wait = nextRequestAt - clock.getAsLong();
        if (wait > 0L) {
            try {
                sleeper.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while waiting between SmartRecruiters requests", e);
            }
        }
        try {
            return httpClient.get(url);
        } finally {
            nextRequestAt = clock.getAsLong() + MIN_REQUEST_INTERVAL_MS;
        }
    }

    private static String location(JsonNode location) {
        String full = location.path("fullLocation").asText("").trim();
        if (!full.isEmpty()) {
            return full;
        }
        List<String> parts = new ArrayList<>();
        for (String field : List.of("city", "region", "country")) {
            String value = location.path(field).asText("").trim();
            if (!value.isEmpty()) {
                parts.add(field.equals("country") ? value.toUpperCase(Locale.ROOT) : value);
            }
        }
        if (location.path("remote").asBoolean(false)) {
            parts.add("Remote");
        }
        return parts.isEmpty() ? null : String.join(", ", parts);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    record Posting(String id, String title, String location) {
    }

    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }
}
