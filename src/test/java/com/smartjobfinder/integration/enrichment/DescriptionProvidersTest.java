package com.smartjobfinder.integration.enrichment;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.integration.greenhouse.GreenhouseJobSource;
import com.smartjobfinder.integration.lever.LeverJobSource;
import com.smartjobfinder.service.job.JobDeduplicationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DescriptionProvidersTest {

    private static DiscoveredJobDto linkedInJob(String title, String company, String location) {
        DiscoveredJobDto job = new DiscoveredJobDto();
        job.setExternalJobId("4012345678");
        job.setTitle(title);
        job.setCompany(company);
        job.setLocation(location);
        job.setOriginalUrl("https://www.linkedin.com/comm/jobs/view/4012345678/?trackingId=abc");
        job.setNormalizedUrl("https://www.linkedin.com/jobs/view/4012345678");
        job.setSource(JobSourceType.LINKEDIN_EMAIL);
        job.setEmailSnippet(title + " · " + company + " · " + location);
        job.setDescriptionStatus(DescriptionStatus.PENDING_ENRICHMENT);
        return job;
    }

    private static GreenhouseJobDescriptionProvider greenhouse(FakeJobBoards boards) {
        return new GreenhouseJobDescriptionProvider(new GreenhouseJobSource(boards, true, List.of("acme")));
    }

    private static LeverJobDescriptionProvider lever(FakeJobBoards boards) {
        return new LeverJobDescriptionProvider(new LeverJobSource(boards, true, List.of("globex=Globex Technologies")));
    }

    private static JobEnrichmentService service(FakeJobBoards boards) {
        JobDeduplicationService dedup = mock(JobDeduplicationService.class);
        when(dedup.findDuplicate(any())).thenReturn(Optional.empty());
        return new JobEnrichmentService(List.of(new ManualJobDescriptionProvider(dedup), greenhouse(boards), lever(boards)));
    }

    @Test
    @DisplayName("No LinkedIn address is ever requested while finding a LinkedIn job's description")
    void testNoLinkedInRequests() {
        FakeJobBoards boards = new FakeJobBoards().withGreenhouse().withLever();
        JobEnrichmentService service = service(boards);

        for (DiscoveredJobDto job : List.of(
                linkedInJob("Java Developer", "Acme Corp", "Chennai, Tamil Nadu, India"),
                linkedInJob("Spring Boot Engineer", "Globex Technologies", "India (Remote)"),
                linkedInJob("Java Developer", "Unknown Company", "Location Unspecified"))) {
            service.enrich(job);
        }

        assertFalse(boards.requested.isEmpty());
        assertTrue(boards.requested.stream().noneMatch(url -> url.toLowerCase().contains("linkedin")), boards.requested.toString());
    }

    @Test
    @DisplayName("The HTTP client refuses LinkedIn addresses before connecting")
    void testClientRefusesLinkedIn() {
        for (String url : List.of("https://www.linkedin.com/jobs/view/1", "https://linkedin.com/jobs-guest/jobs/api/jobPosting/1",
                "http://in.linkedin.com/x", "https://lnkd.in/abc", "https://media.licdn.com/x.png")) {
            IOException error = assertThrows(IOException.class,
                    () -> new com.smartjobfinder.integration.http.GuardedJobBoardHttpClient().get(url), url);
            assertTrue(error.getMessage().contains("LinkedIn"), url);
        }
        assertDoesNotThrow(() -> com.smartjobfinder.integration.http.GuardedJobBoardHttpClient.requireAllowed(
                "https://boards-api.greenhouse.io/v1/boards/acme/jobs"));
    }

    @Test
    @DisplayName("Greenhouse: same company and exact title, with the location deciding between two offices")
    void testGreenhouseMatch() throws Exception {
        FakeJobBoards boards = new FakeJobBoards().withGreenhouse();

        Optional<DescriptionMatch> match = greenhouse(boards).findDescription(
                linkedInJob("Java Developer", "Acme Corp Pvt Ltd", "Chennai, Tamil Nadu, India"));

        assertTrue(match.isPresent());
        assertEquals(DescriptionSource.GREENHOUSE, match.get().source());
        assertEquals("https://boards.greenhouse.io/acme/jobs/101", match.get().sourceUrl());
        assertTrue(match.get().description().contains("Spring Boot"));
        assertEquals(2026, match.get().postedAt().getYear());
    }

    @Test
    @DisplayName("Greenhouse: a similar title, another company or an unclear location is not a match")
    void testGreenhouseRefusesUnsureMatches() throws Exception {
        GreenhouseJobDescriptionProvider provider = greenhouse(new FakeJobBoards().withGreenhouse());

        assertTrue(provider.findDescription(linkedInJob("Java Developer II", "Acme Corp", "Chennai")).isEmpty());
        assertTrue(provider.findDescription(linkedInJob("Java Developer", "Acme Software", "Chennai")).isEmpty());
        assertTrue(provider.findDescription(linkedInJob("Java Developer", "Acme Corp", "Location Unspecified")).isEmpty());
        assertTrue(provider.findDescription(linkedInJob("Java Developer", "Unknown Company", "Chennai")).isEmpty());
    }

    @Test
    @DisplayName("Greenhouse: a job link naming a Greenhouse job is matched by its ID")
    void testGreenhouseMatchByJobId() throws Exception {
        DiscoveredJobDto job = linkedInJob("Some Other Title", "Different Name", "Pune");
        job.setSource(JobSourceType.MANUAL);
        job.setOriginalUrl("https://boards.greenhouse.io/acme/jobs/102");

        Optional<DescriptionMatch> match = greenhouse(new FakeJobBoards().withGreenhouse()).findDescription(job);

        assertTrue(match.isPresent());
        assertTrue(match.get().description().startsWith("Pune team."));
    }

    @Test
    @DisplayName("Lever: matched through the configured company name")
    void testLeverMatch() throws Exception {
        Optional<DescriptionMatch> match = lever(new FakeJobBoards().withLever()).findDescription(
                linkedInJob("Spring Boot Engineer", "Globex Technologies", "India (Remote)"));

        assertTrue(match.isPresent());
        assertEquals(DescriptionSource.LEVER, match.get().source());
        assertEquals("https://jobs.lever.co/globex/0b6a1c1e-7d1c-4c55-9a64-2d3f0e9a1b11", match.get().sourceUrl());
    }

    @Test
    @DisplayName("Lever: the site token alone does not match a differently named company")
    void testLeverNeedsTheCompanyName() throws Exception {
        LeverJobDescriptionProvider provider = new LeverJobDescriptionProvider(
                new LeverJobSource(new FakeJobBoards().withLever(), true, List.of("globex")));

        assertTrue(provider.findDescription(linkedInJob("Spring Boot Engineer", "Globex Technologies", "India")).isEmpty());
        assertTrue(provider.findDescription(linkedInJob("Spring Boot Engineer", "Globex", "India")).isPresent());
    }

    @Test
    @DisplayName("A board that failed is asked once per scan, not once per job")
    void testFailedBoardIsNotAskedAgain() {
        FakeJobBoards boards = new FakeJobBoards();
        boards.answers.put(FakeJobBoards.GREENHOUSE_BOARD, "{\"name\": \"Acme Corp\"}");
        boards.failures.put(FakeJobBoards.GREENHOUSE_JOBS, new IOException("Greenhouse is down"));
        JobEnrichmentService service = service(boards);
        service.startScan();

        for (int i = 0; i < 5; i++) {
            service.enrich(linkedInJob("Java Developer", "Acme Corp", "Chennai"));
        }

        assertEquals(1, boards.requested.stream().filter(FakeJobBoards.GREENHOUSE_JOBS::equals).count());
        assertEquals(1, service.consumeErrors().size());
    }

    @Test
    @DisplayName("A posting date from Greenhouse is kept with its source")
    void testPostedDateKeepsItsSource() {
        DiscoveredJobDto job = linkedInJob("Java Developer", "Acme Corp", "Chennai, Tamil Nadu, India");

        service(new FakeJobBoards().withGreenhouse()).enrich(job);

        assertNotNull(job.getPostedAt());
        assertEquals(com.smartjobfinder.enums.PostedDateSource.GREENHOUSE, job.getPostedAtSource());
        assertNull(job.getEmailReceivedAt());
    }

    @Test
    @DisplayName("A failing provider is reported and the next provider still finds the description")
    void testFailedProviderDoesNotStopOthers() {
        FakeJobBoards boards = new FakeJobBoards().withLever();
        boards.answers.put(FakeJobBoards.GREENHOUSE_BOARD, "{\"name\": \"Acme Corp\"}");
        boards.failures.put(FakeJobBoards.GREENHOUSE_JOBS, new IOException("Greenhouse is down"));
        JobDeduplicationService dedup = mock(JobDeduplicationService.class);
        when(dedup.findDuplicate(any())).thenReturn(Optional.empty());
        // The same company has a Greenhouse board and a Lever site
        JobEnrichmentService service = new JobEnrichmentService(List.of(new ManualJobDescriptionProvider(dedup), greenhouse(boards),
                new LeverJobDescriptionProvider(new LeverJobSource(boards, true, List.of("globex=Acme Corp")))));
        service.startScan();

        DiscoveredJobDto job = linkedInJob("Spring Boot Engineer", "Acme Corp", "India (Remote)");
        JobEnrichmentService.EnrichmentResult result = service.enrich(job);

        assertTrue(boards.requested.contains(FakeJobBoards.GREENHOUSE_JOBS));
        assertEquals(DescriptionSource.LEVER, result.source());
        assertEquals(DescriptionStatus.DESCRIPTION_AVAILABLE, job.getDescriptionStatus());
        // The failed board is still recorded for the scan report
        assertTrue(service.consumeErrors().get(0).contains("Greenhouse is down"));
    }

    @Test
    @DisplayName("A failing provider with no other source for the job is reported, and the job waits")
    void testFailedProviderIsReported() {
        FakeJobBoards boards = new FakeJobBoards();
        boards.answers.put(FakeJobBoards.GREENHOUSE_BOARD, "{\"name\": \"Acme Corp\"}");
        boards.failures.put(FakeJobBoards.GREENHOUSE_JOBS, new IOException("Greenhouse is down"));
        JobEnrichmentService service = service(boards);
        service.startScan();

        DiscoveredJobDto job = linkedInJob("Java Developer", "Acme Corp", "Chennai");
        service.enrich(job);

        assertEquals(DescriptionStatus.NEEDS_MANUAL_REVIEW, job.getDescriptionStatus());
        assertTrue(service.consumeErrors().get(0).contains("Greenhouse is down"));
    }

    @Test
    @DisplayName("A job no source has goes to manual review, keeping its email preview")
    void testNotFoundGoesToManualReview() {
        DiscoveredJobDto job = linkedInJob("Java Developer", "Nobody Inc", "Chennai");

        JobEnrichmentService.EnrichmentResult result = service(new FakeJobBoards().withGreenhouse().withLever()).enrich(job);

        assertFalse(result.found());
        assertEquals(DescriptionStatus.NEEDS_MANUAL_REVIEW, job.getDescriptionStatus());
        assertNull(job.getJobDescription());
        assertEquals("Java Developer · Nobody Inc · Chennai", job.getEmailSnippet());
    }

    @Test
    @DisplayName("A posting found without a usable description is marked SOURCE_UNAVAILABLE")
    void testPostingWithoutDescription() {
        FakeJobBoards boards = new FakeJobBoards();
        boards.answers.put(FakeJobBoards.GREENHOUSE_BOARD, "{\"name\": \"Acme Corp\"}");
        boards.answers.put(FakeJobBoards.GREENHOUSE_JOBS, """
                {"jobs": [{"id": 1, "title": "Java Developer", "location": {"name": "Chennai"},
                           "absolute_url": "https://boards.greenhouse.io/acme/jobs/1", "content": "Apply now"}]}
                """);
        DiscoveredJobDto job = linkedInJob("Java Developer", "Acme Corp", "Chennai");

        service(boards).enrich(job);

        assertEquals(DescriptionStatus.SOURCE_UNAVAILABLE, job.getDescriptionStatus());
    }

    @Test
    @DisplayName("Company and title rules ignore legal suffixes but not real differences")
    void testMatchingRules() {
        assertTrue(JobMatchingRules.sameCompany("Acme Technologies Pvt. Ltd.", "acme technologies"));
        assertFalse(JobMatchingRules.sameCompany("Acme Technologies", "Acme"));
        assertFalse(JobMatchingRules.sameCompany("Unknown Company", "Unknown Company"));
        assertTrue(JobMatchingRules.sameTitle("Java Developer - Backend", "java developer backend"));
        assertFalse(JobMatchingRules.sameTitle("Java Developer", "Senior Java Developer"));
    }
}
