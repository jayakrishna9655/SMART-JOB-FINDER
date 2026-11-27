package com.smartjobfinder.integration.gmail;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.enums.PostedDateSource;
import com.smartjobfinder.enums.WorkMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LinkedInEmailParserV9Test {

    private final LinkedInEmailParser parser = new LinkedInEmailParser();

    @Test
    @DisplayName("Should parse card link layout with middle-dot salary, location, work mode and badges stripped")
    void testCardLinkLayout() {
        String html = """
                <html><body>
                  <div>
                    <a href="https://www.linkedin.com/comm/jobs/view/4028911111?trk=em">
                      <div>Java Backend Developer</div>
                      <div>Acme Fintech \u00B7 Chennai, Tamil Nadu \u00B7 Hybrid \u00B7 \u20B912 LPA \u00B7 2 hours ago</div>
                      <div>Actively recruiting</div>
                      <div>Easy Apply</div>
                    </a>
                  </div>
                </body></html>
                """;

        LocalDateTime received = LocalDateTime.of(2026, 11, 26, 10, 0);
        List<DiscoveredJobDto> jobs = parser.parseEmail(html, received);

        assertEquals(1, jobs.size());
        DiscoveredJobDto job = jobs.get(0);
        assertEquals("4028911111", job.getExternalJobId());
        assertEquals("Java Backend Developer", job.getTitle());
        assertEquals("Acme Fintech", job.getCompany());
        assertEquals("Chennai, Tamil Nadu", job.getLocation());
        assertEquals(WorkMode.HYBRID, job.getWorkMode());
        assertEquals("\u20B912 LPA", job.getSalaryInformation());
        assertEquals(received.minusHours(2), job.getPostedAt());
        assertEquals(PostedDateSource.EMAIL_TEXT, job.getPostedAtSource());
        assertEquals(LinkedInEmailParser.LAYOUT_CARD_LINK, job.getParseLayout());
    }

    @Test
    @DisplayName("Should parse title link layout without leaking into adjacent job card")
    void testTitleLinkLayout() {
        String html = """
                <html><body>
                  <table>
                    <tr><td>
                      <a href="https://www.linkedin.com/jobs/view/4028922222">Senior Java Engineer</a>
                      <div>Beta Cloud \u2022 Bengaluru (Remote)</div>
                      <div>3 years experience</div>
                    </td></tr>
                    <tr><td>
                      <a href="https://www.linkedin.com/jobs/view/4028933333">Frontend Engineer</a>
                      <div>Other Corp \u2022 Mumbai</div>
                    </td></tr>
                  </table>
                </body></html>
                """;

        List<DiscoveredJobDto> jobs = parser.parseEmail(html, LocalDateTime.of(2026, 11, 26, 10, 0));

        assertEquals(2, jobs.size());
        DiscoveredJobDto first = jobs.get(0);
        assertEquals("Senior Java Engineer", first.getTitle());
        assertEquals("Beta Cloud", first.getCompany());
        assertEquals("Bengaluru", first.getLocation());
        assertEquals(WorkMode.REMOTE, first.getWorkMode());
        assertEquals("3 years experience", first.getExperienceRequired());
        assertEquals(LinkedInEmailParser.LAYOUT_TITLE_LINK, first.getParseLayout());

        DiscoveredJobDto second = jobs.get(1);
        assertEquals("Frontend Engineer", second.getTitle());
        assertEquals("Other Corp", second.getCompany());
        assertEquals("Mumbai", second.getLocation());
    }

    @Test
    @DisplayName("Should fall back to LINK_TEXT and avoid guessing unknown company or location")
    void testLinkTextFallbackNoGuesses() {
        String html = """
                <html><body>
                  <a href="https://www.linkedin.com/jobs/view/4028944444">Spring Boot Developer</a>
                  <a href="https://www.linkedin.com/jobs/view/4028944444">View job</a>
                </body></html>
                """;

        List<DiscoveredJobDto> jobs = parser.parseEmail(html, LocalDateTime.of(2026, 11, 26, 10, 0));

        assertEquals(1, jobs.size());
        DiscoveredJobDto job = jobs.get(0);
        assertEquals("Spring Boot Developer", job.getTitle());
        assertEquals(LinkedInEmailParser.UNKNOWN_COMPANY, job.getCompany());
        assertEquals(LinkedInEmailParser.UNKNOWN_LOCATION, job.getLocation());
        assertEquals(LinkedInEmailParser.LAYOUT_LINK_TEXT, job.getParseLayout());
        assertNull(job.getPostedAt());
    }

    @Test
    @DisplayName("Should recognize job alert management notices with straight or curly apostrophes")
    void testManagementNoticeDetection() {
        assertTrue(parser.isJobAlertManagementNotice(
                "We\u2019ve turned off your job alert",
                "<p>Click to continue receiving job alerts.</p>"));
        assertTrue(parser.isJobAlertManagementNotice(
                "Java Backend alerts",
                "<p>There are no new jobs matching your alert today.</p>"));
        assertFalse(parser.isJobAlertManagementNotice(
                "10 new jobs for Java Developer in Chennai",
                "<p><a href='https://www.linkedin.com/jobs/view/123456'>Java Developer</a></p>"));
    }
}
