package com.smartjobfinder.integration.http;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Runs the real client against a local test server on 127.0.0.1; waits are recorded, not slept. */
class GuardedJobBoardHttpClientTest {

    private record Answer(int status, String retryAfter, String location) {
    }

    private HttpServer server;
    private final Queue<Answer> answers = new ConcurrentLinkedQueue<>();
    private final AtomicInteger requests = new AtomicInteger();
    private final List<Long> waits = new ArrayList<>();
    private String base;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            Answer answer = answers.isEmpty() ? new Answer(200, null, null) : answers.poll();
            if (answer.retryAfter() != null) {
                exchange.getResponseHeaders().add("Retry-After", answer.retryAfter());
            }
            if (answer.location() != null) {
                exchange.getResponseHeaders().add("Location", answer.location());
            }
            byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(answer.status(), body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort() + "/jobs";
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private GuardedJobBoardHttpClient client() {
        return new GuardedJobBoardHttpClient() {
            @Override
            void pause(long millis) {
                waits.add(millis);
            }
        };
    }

    @Test
    @DisplayName("Server errors are retried with exponential backoff, at most 3 attempts")
    void testServerErrorBackoff() throws IOException {
        answers.add(new Answer(503, null, null));
        answers.add(new Answer(502, null, null));
        answers.add(new Answer(500, null, null));

        JobBoardHttpClient.Response response = client().get(base);

        assertEquals(500, response.status());
        assertEquals(3, requests.get());
        assertEquals(List.of(1000L, 2000L), waits);
    }

    @Test
    @DisplayName("A rate limit with a short Retry-After waits that long, once")
    void testRetryAfterIsRespected() throws IOException {
        answers.add(new Answer(429, "2", null));

        JobBoardHttpClient.Response response = client().get(base);

        assertEquals(200, response.status());
        assertEquals(2, requests.get());
        assertEquals(List.of(2000L), waits);
    }

    @Test
    @DisplayName("A rate limit without Retry-After, or with a long one, is not asked again")
    void testRateLimitStops() throws IOException {
        answers.add(new Answer(429, null, null));
        assertEquals(429, client().get(base).status());
        answers.add(new Answer(429, "3600", null));
        assertEquals(429, client().get(base).status());

        assertEquals(2, requests.get());
        assertTrue(waits.isEmpty());
    }

    @Test
    @DisplayName("A redirect to LinkedIn is refused")
    void testRedirectToLinkedInRefused() {
        answers.add(new Answer(302, null, "https://www.linkedin.com/jobs/view/1"));

        IOException error = assertThrows(IOException.class, () -> client().get(base));

        assertTrue(error.getMessage().contains("LinkedIn"));
        assertEquals(1, requests.get());
    }

    @Test
    @DisplayName("Retry-After is read as seconds or as an HTTP date")
    void testRetryAfterFormats() {
        Instant now = Instant.parse("2026-11-02T10:00:00Z");
        assertEquals(5000, RetryPolicy.parseRetryAfter("5", now));
        assertEquals(30000, RetryPolicy.parseRetryAfter("Mon, 02 Nov 2026 10:00:30 GMT", now));
        assertEquals(-1, RetryPolicy.parseRetryAfter("soon", now));
        assertEquals(-1, RetryPolicy.delayBeforeRetry(3, 503, null, now));
        assertEquals(-1, RetryPolicy.delayBeforeRetry(1, 404, null, now));
    }
}
