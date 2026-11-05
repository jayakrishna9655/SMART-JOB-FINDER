package com.smartjobfinder.service.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.entity.JobPosting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class TelegramNotifier {

    private static final Logger log = LoggerFactory.getLogger(TelegramNotifier.class);
    private static final int MAX_MESSAGE_LENGTH = 4000;
    private static final int MAX_FAILURE_DETAIL_LENGTH = 1000;

    private final JobFinderProperties.Telegram settings;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public TelegramNotifier(JobFinderProperties properties) {
        this.settings = properties.getTelegram();
    }

    public boolean isEnabled() {
        return settings.getBotToken() != null && !settings.getBotToken().isBlank()
                && settings.getChatId() != null && !settings.getChatId().isBlank();
    }

    /** Returns a problem description if the alert could not be sent. */
    public Optional<String> notifyNewMatches(List<JobPosting> jobs) {
        if (!isEnabled() || jobs.isEmpty()) {
            return Optional.empty();
        }
        List<String> entries = new ArrayList<>();
        for (int i = 0; i < jobs.size(); i++) {
            JobPosting job = jobs.get(i);
            entries.add(String.format("%d. %s - %s%n%s | %s%%%n%s", i + 1, job.getTitle(), job.getCompany(),
                    job.getLocation(), job.getMatchScore(), job.getOriginalUrl()));
        }
        return send(jobs.size() + " new job match" + (jobs.size() == 1 ? "" : "es"), entries);
    }

    /** Returns a problem description if the alert could not be sent. */
    public Optional<String> notifyScanFailed(String reason) {
        if (!isEnabled()) {
            return Optional.empty();
        }
        String detail = reason.length() > MAX_FAILURE_DETAIL_LENGTH ? reason.substring(0, MAX_FAILURE_DETAIL_LENGTH) : reason;
        return send("Smart Job Finder scan failed", List.of(detail));
    }

    private Optional<String> send(String heading, List<String> entries) {
        StringBuilder message = new StringBuilder(heading);
        try {
            for (String entry : entries) {
                if (message.length() + entry.length() + 2 > MAX_MESSAGE_LENGTH) {
                    post(message.toString());
                    message = new StringBuilder();
                }
                if (message.length() > 0) {
                    message.append("\n\n");
                }
                message.append(entry);
            }
            post(message.toString());
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.of("Telegram alert was interrupted");
        } catch (Exception e) {
            // Only the type and our own messages are reported: other messages could contain the URL, and so the token
            String problem = e instanceof TelegramResponseException ? e.getMessage() : e.getClass().getSimpleName();
            log.warn("Telegram alert failed: {}", problem);
            return Optional.of("Telegram alert failed: " + problem);
        }
    }

    private void post(String text) throws IOException, InterruptedException {
        String body = objectMapper.writeValueAsString(Map.of(
                "chat_id", settings.getChatId(),
                "text", text,
                "disable_web_page_preview", true));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(settings.getApiBaseUrl() + "/bot" + settings.getBotToken() + "/sendMessage"))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        int status = httpClient.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        if (status != 200) {
            throw new TelegramResponseException("Telegram returned HTTP " + status + "; check TELEGRAM_BOT_TOKEN and TELEGRAM_CHAT_ID");
        }
    }

    private static class TelegramResponseException extends IOException {
        TelegramResponseException(String message) {
            super(message);
        }
    }
}
