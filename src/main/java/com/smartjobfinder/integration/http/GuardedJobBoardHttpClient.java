package com.smartjobfinder.integration.http;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Reads public job board APIs. Never contacts LinkedIn, even through a redirect. */
@Component
public class GuardedJobBoardHttpClient implements JobBoardHttpClient {

    private static final Logger log = LoggerFactory.getLogger(GuardedJobBoardHttpClient.class);
    private static final Set<String> BLOCKED_DOMAINS = Set.of("linkedin.com", "lnkd.in", "licdn.com");
    private static final String USER_AGENT = "SmartJobFinder/1.0 (personal job search tool)";
    private static final int MAX_REDIRECTS = 3;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @Override
    public Response get(String url) throws IOException {
        URI uri = requireAllowed(url);
        for (int redirects = 0; ; redirects++) {
            HttpResponse<String> response = sendWithRetry(uri);
            Optional<String> location = response.headers().firstValue("Location");
            if (response.statusCode() / 100 != 3 || location.isEmpty()) {
                return new Response(response.statusCode(), response.body());
            }
            if (redirects >= MAX_REDIRECTS) {
                throw new IOException("Too many redirects from " + url);
            }
            // Redirects are checked too, so a board cannot send the app to LinkedIn
            uri = requireAllowed(uri.resolve(location.get()).toString());
        }
    }

    public static URI requireAllowed(String url) throws IOException {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IOException("Invalid address: " + url, e);
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (host == null || scheme == null || !(scheme.equalsIgnoreCase("https") || scheme.equalsIgnoreCase("http"))) {
            throw new IOException("Unsupported address: " + url);
        }
        String lowerHost = host.toLowerCase(Locale.ROOT);
        for (String domain : BLOCKED_DOMAINS) {
            if (lowerHost.equals(domain) || lowerHost.endsWith("." + domain)) {
                throw new IOException("The app does not send requests to LinkedIn (" + host + ").");
            }
        }
        return uri;
    }

    /** Retries as RetryPolicy allows; the last answer is returned as it is, so callers see the real status. */
    private HttpResponse<String> sendWithRetry(URI uri) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json, text/plain;q=0.9, */*;q=0.5")
                .GET()
                .build();
        for (int attempt = 1; ; attempt++) {
            HttpResponse<String> response;
            try {
                response = send(request);
            } catch (IOException e) {
                long delay = RetryPolicy.delayBeforeRetry(attempt, RetryPolicy.NO_RESPONSE, null, Instant.now());
                log.warn("Request to {} failed (attempt {}): {}{}", uri.getHost(), attempt, e.getMessage(),
                        delay >= 0 ? "; trying again in " + delay + " ms" : "; giving up");
                if (delay < 0) {
                    throw e;
                }
                pause(delay);
                continue;
            }
            int status = response.statusCode();
            if (status != 429 && status < 500) {
                return response;
            }
            String retryAfter = response.headers().firstValue("Retry-After").orElse(null);
            long delay = RetryPolicy.delayBeforeRetry(attempt, status, retryAfter, Instant.now());
            log.warn("{} answered HTTP {} (attempt {}{}){}", uri.getHost(), status, attempt,
                    retryAfter != null ? ", Retry-After " + retryAfter : "",
                    delay >= 0 ? "; trying again in " + delay + " ms" : "; not asking again in this scan");
            if (delay < 0) {
                return response;
            }
            pause(delay);
        }
    }

    HttpResponse<String> send(HttpRequest request) throws IOException {
        try {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while reading " + request.uri().getHost(), e);
        }
    }

    void pause(long millis) throws IOException {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting to retry", e);
        }
    }
}
