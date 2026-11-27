package com.smartjobfinder.integration.enrichment;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.PostedDateSource;
import com.smartjobfinder.integration.enrichment.SmartRecruitersJobDescriptionProvider.Sleeper;
import com.smartjobfinder.integration.http.JobBoardHttpClient;
import com.smartjobfinder.util.UrlNormalizationUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SmartRecruitersJobDescriptionProviderTest {

    @Test
    @DisplayName("Should match direct SmartRecruiters posting URL and parse sections, date, location and evidence")
    void testDirectUrlMatch() throws Exception {
        Map<String, JobBoardHttpClient.Response> responses = new HashMap<>();
        responses.put("https://api.smartrecruiters.com/v1/companies/acme/postings?destination=PUBLIC&limit=100&offset=0",
                new JobBoardHttpClient.Response(200, """
                        {"totalFound": 1, "content": [
                          {"id": "7440001234", "name": "Java Backend Engineer",
                           "location": {"city": "Chennai", "region": "Tamil Nadu", "country": "in", "remote": false}}
                        ]}
                        """));
        responses.put("https://api.smartrecruiters.com/v1/companies/acme/postings/7440001234",
                new JobBoardHttpClient.Response(200, """
                        {
                          "id": "7440001234",
                          "visibility": "PUBLIC",
                          "active": true,
                          "releasedDate": "2026-11-25T09:30:00Z",
                          "postingUrl": "https://jobs.smartrecruiters.com/acme/7440001234-java-backend-engineer",
                          "company": {"identifier": "acme"},
                          "location": {"fullLocation": "Chennai, Tamil Nadu, India"},
                          "jobAd": {"sections": {
                            "jobDescription": {"title": "Description", "text": "<p>Build Spring Boot microservices.</p>"},
                            "qualifications": {"title": "Requirements", "text": "<ul><li>Java 17</li><li>MySQL</li></ul>"}
                          }}
                        }
                        """));

        RecordingClient client = new RecordingClient(responses);
        AtomicLong clock = new AtomicLong(1000L);
        List<Long> sleeps = new ArrayList<>();
        Sleeper sleeper = ms -> {
            sleeps.add(ms);
            clock.addAndGet(ms);
        };

        SmartRecruitersJobDescriptionProvider provider = new SmartRecruitersJobDescriptionProvider(
                client, List.of("acme=Acme Corp"), clock::get, sleeper);
        provider.startScan();

        DiscoveredJobDto job = new DiscoveredJobDto();
        job.setTitle("Java Backend Engineer");
        job.setCompany("Acme Corp");
        job.setOriginalUrl("https://jobs.smartrecruiters.com/acme/7440001234");
        job.setNormalizedUrl(UrlNormalizationUtils.normalizeUrl(job.getOriginalUrl()));

        Optional<DescriptionMatch> match = provider.findDescription(job);

        assertTrue(match.isPresent());
        DescriptionMatch m = match.get();
        assertEquals(DescriptionSource.SMARTRECRUITERS, m.source());
        assertEquals("7440001234", m.sourcePostingId());
        assertEquals("SmartRecruiters posting ID 7440001234", m.evidence());
        assertTrue(m.description().contains("Description\nBuild Spring Boot microservices."));
        assertTrue(m.description().contains("Requirements\nJava 17\nMySQL"));
        assertEquals("Chennai, Tamil Nadu, India", m.location());
        assertEquals(PostedDateSource.SMARTRECRUITERS, m.postedAtSource());
        assertEquals(LocalDateTime.of(2026, 11, 25, 15, 0), m.postedAt());
        assertEquals(1, sleeps.size());
        assertEquals(SmartRecruitersJobDescriptionProvider.MIN_REQUEST_INTERVAL_MS, sleeps.get(0));
    }

    @Test
    @DisplayName("Should match by company name, title and compatible location across paginated board")
    void testCompanyTitleLocationMatchAndVisibilityGuard() throws Exception {
        Map<String, JobBoardHttpClient.Response> responses = new HashMap<>();
        responses.put("https://api.smartrecruiters.com/v1/companies/acme/postings?destination=PUBLIC&limit=100&offset=0",
                new JobBoardHttpClient.Response(200, """
                        {"totalFound": 2, "content": [
                          {"id": "800001", "name": "Java Developer", "location": {"city": "Chennai", "country": "in"}},
                          {"id": "800002", "name": "Java Developer", "location": {"city": "Pune", "country": "in"}},
                          {"id": "800003", "name": "Private Role", "location": {"city": "Chennai", "country": "in"}}
                        ]}
                        """));
        responses.put("https://api.smartrecruiters.com/v1/companies/acme/postings/800001",
                new JobBoardHttpClient.Response(200, """
                        {
                          "id": "800001",
                          "visibility": "PUBLIC",
                          "active": true,
                          "company": {"identifier": "acme"},
                          "location": {"city": "Chennai", "country": "in", "remote": true},
                          "jobAd": {"sections": {"jobDescription": {"text": "<p>REST APIs</p>"}}}
                        }
                        """));
        responses.put("https://api.smartrecruiters.com/v1/companies/acme/postings/800003",
                new JobBoardHttpClient.Response(200, """
                        {"id": "800003", "visibility": "INTERNAL", "active": true, "company": {"identifier": "acme"}}
                        """));

        SmartRecruitersJobDescriptionProvider provider = new SmartRecruitersJobDescriptionProvider(
                new RecordingClient(responses), List.of("acme=Acme Corporation"), () -> 0L, ms -> {});
        provider.startScan();

        DiscoveredJobDto job = new DiscoveredJobDto();
        job.setTitle("Java Developer");
        job.setCompany("Acme");
        job.setLocation("Chennai, India");
        job.setOriginalUrl("https://www.linkedin.com/jobs/view/999111");

        Optional<DescriptionMatch> match = provider.findDescription(job);
        assertTrue(match.isPresent());
        assertEquals("800001", match.get().sourcePostingId());
        assertEquals("Chennai, IN, Remote", match.get().location());

        DiscoveredJobDto internalJob = new DiscoveredJobDto();
        internalJob.setTitle("Private Role");
        internalJob.setCompany("Acme");
        internalJob.setLocation("Chennai");
        internalJob.setOriginalUrl("https://www.linkedin.com/jobs/view/999112");
        assertTrue(provider.findDescription(internalJob).isEmpty());
    }

    @Test
    @DisplayName("Should propagate board HTTP failures and cache listing failures during a scan")
    void testHttpFailureCachedWithinScan() {
        RecordingClient client = new RecordingClient(Map.of(
                "https://api.smartrecruiters.com/v1/companies/broken/postings?destination=PUBLIC&limit=100&offset=0",
                new JobBoardHttpClient.Response(503, "unavailable")
        ));
        SmartRecruitersJobDescriptionProvider provider = new SmartRecruitersJobDescriptionProvider(
                client, List.of("broken=Broken Co"), () -> 0L, ms -> {});
        provider.startScan();

        DiscoveredJobDto job = new DiscoveredJobDto();
        job.setTitle("Java Engineer");
        job.setCompany("Broken Co");
        job.setOriginalUrl("https://www.linkedin.com/jobs/view/555666");

        assertThrows(IOException.class, () -> provider.findDescription(job));
        assertThrows(IOException.class, () -> provider.findDescription(job));
        assertEquals(1, client.requests);
    }

    private static final class RecordingClient implements JobBoardHttpClient {
        private final Map<String, Response> responses;
        private int requests;

        private RecordingClient(Map<String, Response> responses) {
            this.responses = responses;
        }

        @Override
        public Response get(String url) {
            requests++;
            return responses.getOrDefault(url, new Response(404, ""));
        }
    }
}
