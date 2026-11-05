package com.smartjobfinder.integration.gmail;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.enums.WorkMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LinkedInEmailParserTest {

    private LinkedInEmailParser parser;

    @BeforeEach
    void setUp() {
        parser = new LinkedInEmailParser();
    }

    @Test
    @DisplayName("Should extract job postings from LinkedIn alert HTML email")
    void testParseLinkedInEmail() {
        String html = """
                <html>
                <body>
                    <div class="job-alert-container">
                        <h2>Jobs matching your alert for 'Java Backend Developer'</h2>
                        <div class="job-card">
                            <a href="https://www.linkedin.com/comm/jobs/view/3891029384?trk=eml-job-alert" class="job-title">
                                Java Backend Developer
                            </a>
                            <p>ABC Technologies · Chennai, Tamil Nadu · Hybrid · 4 hours ago</p>
                            <p>We are looking for a Java Backend Developer with Spring Boot, Microservices, and MySQL experience.</p>
                        </div>
                        <div class="job-card">
                            <a href="https://www.linkedin.com/jobs/view/3920192837" class="job-title">
                                Spring Boot Engineer
                            </a>
                            <p>CloudScale Inc · Remote India · 2 hours ago</p>
                            <p>Immediate opening for Spring Boot and REST API specialist.</p>
                        </div>
                    </div>
                </body>
                </html>
                """;

        LocalDateTime now = LocalDateTime.now();
        List<DiscoveredJobDto> jobs = parser.parseEmail(html, now);

        assertEquals(2, jobs.size());

        DiscoveredJobDto job1 = jobs.get(0);
        assertEquals("3891029384", job1.getExternalJobId());
        assertEquals("Java Backend Developer", job1.getTitle());
        assertTrue(job1.getCompany().contains("ABC Technologies"));
        assertTrue(job1.getLocation().contains("Chennai"));
        assertEquals(WorkMode.HYBRID, job1.getWorkMode());
        assertEquals(JobSourceType.LINKEDIN_EMAIL, job1.getSource());
        assertEquals("https://www.linkedin.com/jobs/view/3891029384", job1.getNormalizedUrl());

        DiscoveredJobDto job2 = jobs.get(1);
        assertEquals("3920192837", job2.getExternalJobId());
        assertEquals("Spring Boot Engineer", job2.getTitle());
        assertTrue(job2.getCompany().contains("CloudScale Inc"));
        assertEquals("Remote India", job2.getLocation());
        assertEquals(WorkMode.REMOTE, job2.getWorkMode());
    }

    @Test
    @DisplayName("Should find the title link when a job card starts with a logo link")
    void testLogoLinkBeforeTitleLink() {
        String html = """
                <table>
                  <tr><td>
                    <a href="https://www.linkedin.com/comm/jobs/view/111/?trackingId=a"><img src="logo.png" alt="ABC"></a>
                    <a href="https://www.linkedin.com/comm/jobs/view/111/?trackingId=b">Java Developer</a>
                    <p>ABC Technologies · Chennai</p>
                  </td></tr>
                  <tr><td>
                    <a href="https://www.linkedin.com/comm/jobs/view/222/?trackingId=c"><img src="logo.png" alt="XYZ"></a>
                    <a href="https://www.linkedin.com/comm/jobs/view/222/?trackingId=d">Spring Boot Engineer</a>
                    <p>XYZ Ltd · Pune</p>
                  </td></tr>
                </table>
                """;

        List<DiscoveredJobDto> jobs = parser.parseEmail(html, LocalDateTime.now());

        assertEquals(2, jobs.size());
        assertEquals("Java Developer", jobs.get(0).getTitle());
        assertEquals("Spring Boot Engineer", jobs.get(1).getTitle());
    }

    @Test
    @DisplayName("Should keep the email details and preview, and never invent a posting date")
    void testKeepsEmailDetailsWithoutInventingDate() {
        String html = """
                <table><tr><td>
                  <a href="https://www.linkedin.com/comm/jobs/view/555/?trackingId=x">Java Developer</a>
                  <p>Acme Corp · Chennai, Tamil Nadu, India</p>
                </td></tr></table>
                """;
        LocalDateTime received = LocalDateTime.of(2026, 11, 2, 9, 0);

        DiscoveredJobDto job = parser.parseEmail(html, received).get(0);

        assertEquals("555", job.getExternalJobId());
        assertEquals("https://www.linkedin.com/comm/jobs/view/555/?trackingId=x", job.getOriginalUrl());
        assertEquals("Java Developer", job.getTitle());
        assertEquals("Acme Corp", job.getCompany());
        assertEquals(received, job.getEmailReceivedAt());
        assertTrue(job.getEmailSnippet().contains("Acme Corp"));
        assertNull(job.getPostedAt());
        assertNull(job.getJobDescription());
        assertEquals(com.smartjobfinder.enums.DescriptionStatus.PENDING_ENRICHMENT, job.getDescriptionStatus());
    }

    @Test
    @DisplayName("Should count 'hours ago' from when the email arrived, and record that the date came from the email")
    void testRelativeDateCountsFromEmail() {
        String html = """
                <table><tr><td>
                  <a href="https://www.linkedin.com/comm/jobs/view/556/">Java Developer</a>
                  <p>Acme Corp · Chennai · 5 hours ago</p>
                </td></tr></table>
                """;
        LocalDateTime received = LocalDateTime.of(2026, 10, 20, 12, 0);

        DiscoveredJobDto job = parser.parseEmail(html, received).get(0);

        assertEquals(LocalDateTime.of(2026, 10, 20, 7, 0), job.getPostedAt());
        assertEquals(com.smartjobfinder.enums.PostedDateSource.EMAIL_TEXT, job.getPostedAtSource());
        assertEquals(received, job.getEmailReceivedAt());
    }

    @Test
    @DisplayName("Should handle empty or invalid email body gracefully")
    void testEmptyEmail() {
        List<DiscoveredJobDto> jobs = parser.parseEmail("", LocalDateTime.now());
        assertTrue(jobs.isEmpty());

        jobs = parser.parseEmail("<html><body>No jobs here</body></html>", LocalDateTime.now());
        assertTrue(jobs.isEmpty());
    }
}

