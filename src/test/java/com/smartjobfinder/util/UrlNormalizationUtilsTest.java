package com.smartjobfinder.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class UrlNormalizationUtilsTest {

    @Test
    @DisplayName("Should normalize LinkedIn job URL with tracking parameters")
    void testNormalizeLinkedInUrl() {
        String raw = "https://www.linkedin.com/jobs/view/4028912345/?trk=flagship-job-alert&trackingId=xyz123&refId=abc789";
        String normalized = UrlNormalizationUtils.normalizeUrl(raw);

        assertEquals("https://www.linkedin.com/jobs/view/4028912345", normalized);
    }

    @Test
    @DisplayName("Should normalize LinkedIn comm URL")
    void testNormalizeCommUrl() {
        String raw = "https://www.linkedin.com/comm/jobs/view/9988776655?midToken=AQE...";
        String normalized = UrlNormalizationUtils.normalizeUrl(raw);

        assertEquals("https://www.linkedin.com/jobs/view/9988776655", normalized);
    }

    @Test
    @DisplayName("Should extract LinkedIn job ID correctly")
    void testExtractLinkedInJobId() {
        String url1 = "https://www.linkedin.com/jobs/view/12345678/";
        String url2 = "https://www.linkedin.com/jobs/search/?currentJobId=87654321";

        assertEquals("12345678", UrlNormalizationUtils.extractLinkedInJobId(url1));
        assertEquals("87654321", UrlNormalizationUtils.extractLinkedInJobId(url2));
    }

    @Test
    @DisplayName("Should normalize standard HTTP URLs by removing trailing slash")
    void testStandardUrlNormalization() {
        String raw = "https://boards.greenhouse.io/acme/jobs/12345/";
        String normalized = UrlNormalizationUtils.normalizeUrl(raw);

        assertEquals("https://boards.greenhouse.io/acme/jobs/12345", normalized);
    }

    @Test
    @DisplayName("Should keep query parameters that identify the job")
    void testKeepsIdentifyingQuery() {
        assertEquals("https://www.acme.com/careers?gh_jid=111",
                UrlNormalizationUtils.normalizeUrl("https://www.acme.com/careers/?gh_jid=111"));
    }

    @Test
    @DisplayName("Should drop tracking parameters regardless of order")
    void testDropsTrackingQuery() {
        assertEquals("https://www.acme.com/careers?gh_jid=111",
                UrlNormalizationUtils.normalizeUrl("https://www.acme.com/careers?utm_source=x&gh_jid=111&gh_src=abc"));
    }

    @Test
    @DisplayName("HTML to text should keep line breaks between blocks")
    void testHtmlKeepsLines() {
        assertEquals("Requirements\nJava\nSpring Boot",
                HtmlTextUtils.toPlainText("<p>Requirements</p><ul><li>Java</li><li>Spring   Boot</li></ul>"));
    }

    @Test
    @DisplayName("Should compute deterministic 64-char SHA-256 hex hashes for long URLs")
    void testSha256Hex() {
        assertNull(UrlNormalizationUtils.sha256Hex(null));
        String longUrlA = "https://www.linkedin.com/jobs/view/4028912345?" + "a=1&".repeat(300);
        String longUrlB = longUrlA + "extra=2";
        String hashA = UrlNormalizationUtils.sha256Hex(longUrlA);
        String hashB = UrlNormalizationUtils.sha256Hex(longUrlB);

        assertEquals(64, hashA.length());
        assertEquals(hashA, UrlNormalizationUtils.sha256Hex(longUrlA));
        assertNotEquals(hashA, hashB);
    }
}
