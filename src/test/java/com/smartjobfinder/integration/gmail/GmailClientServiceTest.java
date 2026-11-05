package com.smartjobfinder.integration.gmail;

import com.google.api.client.extensions.java6.auth.oauth2.VerificationCodeReceiver;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.testing.http.MockHttpTransport;
import com.google.api.client.testing.http.MockLowLevelHttpResponse;
import com.google.api.client.googleapis.json.GoogleJsonResponseException;
import com.google.api.client.http.HttpHeaders;
import com.google.api.client.http.HttpResponseException;
import com.google.api.services.gmail.model.ListMessagesResponse;
import com.google.api.services.gmail.model.Message;
import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.exception.JobFinderException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GmailClientServiceTest {

    private static final String TOKEN_JSON = """
            {"access_token": "access", "refresh_token": "refresh", "expires_in": 3600, "token_type": "Bearer"}
            """;

    /** Service with a scripted sign-in: no browser, no network. A null code means the sign-in fails. */
    private static GmailClientService serviceWithSignIn(JobFinderProperties properties, String code) {
        return new GmailClientService(properties) {
            @Override
            HttpTransport newTransport() {
                return new MockHttpTransport.Builder()
                        .setLowLevelHttpResponse(new MockLowLevelHttpResponse().setContentType("application/json").setContent(TOKEN_JSON))
                        .build();
            }

            @Override
            VerificationCodeReceiver newReceiver() {
                return new VerificationCodeReceiver() {
                    @Override
                    public String getRedirectUri() {
                        return "http://localhost:8888/Callback";
                    }

                    @Override
                    public String waitForCode() throws IOException {
                        if (code == null) {
                            throw new IOException("User authorization failed (access_denied)");
                        }
                        return code;
                    }

                    @Override
                    public void stop() {
                    }
                };
            }

            @Override
            void openBrowser(String url) {
            }
        };
    }

    private static JobFinderProperties propertiesIn(Path dir) throws IOException {
        Path credentials = dir.resolve("credentials.json");
        Files.writeString(credentials, """
                {"installed": {"client_id": "id", "client_secret": "secret",
                 "auth_uri": "https://accounts.google.com/o/oauth2/auth",
                 "token_uri": "https://oauth2.googleapis.com/token",
                 "redirect_uris": ["http://localhost"]}}
                """);
        JobFinderProperties properties = new JobFinderProperties();
        properties.getGmail().setCredentialsPath(credentials.toString());
        properties.getGmail().setTokensDir(dir.resolve("tokens").toString());
        return properties;
    }

    /** Records waits instead of sleeping. */
    private static GmailClientService recordingWaits(List<Long> waits) {
        return new GmailClientService(new JobFinderProperties()) {
            @Override
            void pause(long millis) {
                waits.add(millis);
            }
        };
    }

    private static GoogleJsonResponseException googleError(int status, String retryAfter) {
        return googleError(status, retryAfter, null, null);
    }

    /** A Google API error as Gmail sends it, with an optional reason and raw response body. */
    private static GoogleJsonResponseException googleError(int status, String retryAfter, String reason, String content) {
        HttpHeaders headers = new HttpHeaders();
        if (retryAfter != null) {
            headers.set("Retry-After", retryAfter);
        }
        HttpResponseException.Builder builder = new HttpResponseException.Builder(status, "error", headers);
        if (content != null) {
            builder.setContent(content);
        }
        com.google.api.client.googleapis.json.GoogleJsonError details = null;
        if (reason != null) {
            details = new com.google.api.client.googleapis.json.GoogleJsonError();
            details.setCode(status);
            com.google.api.client.googleapis.json.GoogleJsonError.ErrorInfo info = new com.google.api.client.googleapis.json.GoogleJsonError.ErrorInfo();
            info.setReason(reason);
            details.setErrors(List.of(info));
        }
        return new GoogleJsonResponseException(builder, details);
    }

    @Test
    @DisplayName("Gmail listing follows every page, so older alert emails are not left out")
    void testListsAllPages() {
        List<String> tokensAsked = new ArrayList<>();
        List<Message> all = GmailClientService.listAllPages(5000, token -> {
            tokensAsked.add(token);
            int page = token == null ? 0 : Integer.parseInt(token);
            List<Message> messages = new ArrayList<>();
            for (int i = 0; i < 500; i++) {
                messages.add(new Message().setId(page + "-" + i));
            }
            return new ListMessagesResponse().setMessages(messages).setNextPageToken(page < 2 ? String.valueOf(page + 1) : null);
        });

        assertEquals(1500, all.size());
        assertEquals(java.util.Arrays.asList(null, "1", "2"), tokensAsked);
        // The limit stops an endless run of pages
        assertEquals(1200, GmailClientService.listAllPages(1200, token ->
                new ListMessagesResponse().setMessages(List.of(new Message().setId("x"))).setNextPageToken("more")).size());
    }

    @Test
    @DisplayName("Gmail calls retry network failures with growing waits, then give up")
    void testGmailRetryBacksOff() {
        List<Long> waits = new ArrayList<>();
        AtomicInteger calls = new AtomicInteger();

        String result = recordingWaits(waits).withRetry("test", () -> {
            if (calls.incrementAndGet() < 3) {
                throw new IOException("timeout");
            }
            return "ok";
        });

        assertEquals("ok", result);
        assertEquals(List.of(1000L, 2000L), waits);

        AtomicInteger failing = new AtomicInteger();
        assertThrows(JobFinderException.class, () -> recordingWaits(new ArrayList<>()).withRetry("test", () -> {
            failing.incrementAndGet();
            throw new IOException("down");
        }));
        assertEquals(3, failing.get());
    }

    @Test
    @DisplayName("Gmail quota errors are recognised in every form Gmail sends them")
    void testQuotaErrorsRecognised() {
        assertTrue(GmailClientService.isQuotaError(googleError(429, null)));
        assertTrue(GmailClientService.isQuotaError(googleError(403, null, "rateLimitExceeded", null)));
        assertTrue(GmailClientService.isQuotaError(googleError(403, null, "userRateLimitExceeded", null)));
        assertTrue(GmailClientService.isQuotaError(googleError(403, null, "RATE_LIMIT_EXCEEDED", null)));
        assertTrue(GmailClientService.isQuotaError(googleError(403, null, null,
                "{\"error\": {\"code\": 403, \"status\": \"PERMISSION_DENIED\", \"details\": [{\"reason\": \"RATE_LIMIT_EXCEEDED\", "
                        + "\"metadata\": {\"quota_limit\": \"totalQueryCostPerMinutePerUser\"}}]}}")));

        assertFalse(GmailClientService.isQuotaError(googleError(403, null, "insufficientPermissions", null)));
        assertFalse(GmailClientService.isQuotaError(googleError(403, null, "forbidden", "Request had insufficient authentication scopes.")));
        assertFalse(GmailClientService.isQuotaError(googleError(401, null, "authError", null)));
    }

    @Test
    @DisplayName("A quota error (HTTP 403) pauses Gmail without retrying in a loop and without asking to sign in again")
    void testQuotaErrorPausesGmail() {
        List<Long> waits = new ArrayList<>();
        AtomicInteger calls = new AtomicInteger();
        GmailClientService service = recordingWaits(waits);

        GmailQuotaException error = assertThrows(GmailQuotaException.class, () -> service.withRetry("test", () -> {
            calls.incrementAndGet();
            throw googleError(403, "90", null, "RATE_LIMIT_EXCEEDED totalQueryCostPerMinutePerUser");
        }));

        assertEquals(1, calls.get());
        assertTrue(waits.isEmpty());
        assertFalse(error.getMessage().contains("/api/gmail/authorize"));
        // The cooldown honours Retry-After (90 s), which is longer than the 60 s minimum
        assertTrue(error.getResumeAfter().isAfter(java.time.Instant.now().plusSeconds(85)));
        assertEquals(1, service.usage().rateLimitErrors());
        // While the cooldown runs, no Gmail request is made at all
        assertThrows(GmailQuotaException.class, () -> service.fetchMessages("q", 1));
    }

    @Test
    @DisplayName("An expired sign-in or missing permission is still reported as a sign-in problem, not a quota")
    void testAuthFailuresUnchanged() {
        for (GoogleJsonResponseException failure : List.of(googleError(401, null, "authError", null),
                googleError(403, null, "insufficientPermissions", null))) {
            AtomicInteger calls = new AtomicInteger();
            JobFinderException error = assertThrows(JobFinderException.class, () -> recordingWaits(new ArrayList<>()).withRetry("test", () -> {
                calls.incrementAndGet();
                throw failure;
            }));
            assertFalse(error instanceof GmailQuotaException);
            assertTrue(error.getMessage().contains("/api/gmail/authorize"));
            assertEquals(1, calls.get());
        }
    }

    @Test
    @DisplayName("A token saved by sign-in is found by a scan, without a restart and after a restart")
    void testSignInTokenIsUsedByScans(@TempDir Path dir) throws Exception {
        JobFinderProperties properties = propertiesIn(dir);
        GmailClientService service = serviceWithSignIn(properties, "code");

        assertThrows(JobFinderException.class, service::getGmailService);

        service.authorizeInteractively();

        assertNotNull(service.getGmailService());
        assertNotNull(serviceWithSignIn(properties, "code").getGmailService());
    }

    @Test
    @DisplayName("A failed sign-in keeps the token that was already saved")
    void testFailedSignInKeepsToken(@TempDir Path dir) throws Exception {
        JobFinderProperties properties = propertiesIn(dir);
        serviceWithSignIn(properties, "code").authorizeInteractively();

        GmailClientService failing = serviceWithSignIn(properties, null);
        JobFinderException error = assertThrows(JobFinderException.class, failing::authorizeInteractively);

        assertTrue(error.getMessage().contains("access_denied"));
        assertDoesNotThrow(failing::getGmailService);
    }

    @Test
    @Timeout(30)
    @DisplayName("Should fail fast instead of waiting for a browser when no token is stored")
    void testUnauthorizedScanDoesNotBlock(@TempDir Path dir) throws Exception {
        Path credentials = dir.resolve("credentials.json");
        Files.writeString(credentials, """
                {"installed": {"client_id": "id", "client_secret": "secret",
                 "auth_uri": "https://accounts.google.com/o/oauth2/auth",
                 "token_uri": "https://oauth2.googleapis.com/token",
                 "redirect_uris": ["http://localhost"]}}
                """);

        JobFinderProperties properties = new JobFinderProperties();
        properties.getGmail().setCredentialsPath(credentials.toString());
        properties.getGmail().setTokensDir(dir.resolve("tokens").toString());

        GmailClientService service = new GmailClientService(properties);

        assertTrue(service.isConfigured());
        JobFinderException error = assertThrows(JobFinderException.class, () -> service.fetchMessages("q", 1));
        assertTrue(error.getMessage().contains("/api/gmail/authorize"));
    }

    @Test
    @DisplayName("Should refuse to authorize without a credentials file")
    void testAuthorizeWithoutCredentials(@TempDir Path dir) {
        JobFinderProperties properties = new JobFinderProperties();
        properties.getGmail().setCredentialsPath(dir.resolve("missing.json").toString());

        GmailClientService service = new GmailClientService(properties);

        assertFalse(service.isConfigured());
        assertThrows(JobFinderException.class, service::authorizeInteractively);
    }
}
