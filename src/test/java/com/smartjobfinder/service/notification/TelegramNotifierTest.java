package com.smartjobfinder.service.notification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.entity.JobPosting;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class TelegramNotifierTest {

    private HttpServer server;
    private final List<String> paths = Collections.synchronizedList(new ArrayList<>());
    private final List<JsonNode> bodies = Collections.synchronizedList(new ArrayList<>());
    private volatile int responseStatus = 200;
    private JobFinderProperties properties;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            paths.add(exchange.getRequestURI().getPath());
            bodies.add(new ObjectMapper().readTree(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            exchange.sendResponseHeaders(responseStatus, -1);
            exchange.close();
        });
        server.start();

        properties = new JobFinderProperties();
        properties.getTelegram().setBotToken("secret-token");
        properties.getTelegram().setChatId("12345");
        properties.getTelegram().setApiBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private JobPosting job(String title) {
        JobPosting job = new JobPosting();
        job.setTitle(title);
        job.setCompany("Acme");
        job.setLocation("Chennai");
        job.setMatchScore(new BigDecimal("93.50"));
        job.setOriginalUrl("https://example.com/" + title);
        return job;
    }

    @Test
    @DisplayName("Should send the title, company, score and link of each new match")
    void testSendsMatches() {
        Optional<String> problem = new TelegramNotifier(properties).notifyNewMatches(List.of(job("Java_Developer")));

        assertTrue(problem.isEmpty());
        assertEquals("/botsecret-token/sendMessage", paths.get(0));
        assertEquals("12345", bodies.get(0).get("chat_id").asText());
        String text = bodies.get(0).get("text").asText();
        assertTrue(text.startsWith("1 new job match"), text);
        assertTrue(text.contains("Java_Developer - Acme"), text);
        assertTrue(text.contains("93.50%"), text);
        assertTrue(text.contains("https://example.com/Java_Developer"), text);
    }

    @Test
    @DisplayName("Should split long lists into several messages under Telegram's limit")
    void testSplitsLongLists() {
        List<JobPosting> jobs = IntStream.range(0, 60).mapToObj(i -> job("Job_" + i + "_" + "x".repeat(100))).toList();

        assertTrue(new TelegramNotifier(properties).notifyNewMatches(jobs).isEmpty());

        assertTrue(bodies.size() > 1);
        bodies.forEach(body -> assertTrue(body.get("text").asText().length() <= 4096));
        String all = String.join("\n", bodies.stream().map(b -> b.get("text").asText()).toList());
        assertTrue(all.contains("Job_59_"));
    }

    @Test
    @DisplayName("Should report a refused alert without revealing the bot token")
    void testReportsFailureWithoutToken() {
        responseStatus = 401;

        Optional<String> problem = new TelegramNotifier(properties).notifyNewMatches(List.of(job("Java_Developer")));

        assertTrue(problem.isPresent());
        assertTrue(problem.get().contains("401"));
        assertFalse(problem.get().contains("secret-token"));
    }

    @Test
    @DisplayName("Should not reveal the bot token when the connection fails")
    void testConnectionFailureHidesToken() {
        server.stop(0);

        Optional<String> problem = new TelegramNotifier(properties).notifyScanFailed("token expired");

        assertTrue(problem.isPresent());
        assertFalse(problem.get().contains("secret-token"));
    }

    @Test
    @DisplayName("Should do nothing until a token and chat ID are set")
    void testDisabledWithoutSettings() {
        properties.getTelegram().setBotToken("");

        assertTrue(new TelegramNotifier(properties).notifyNewMatches(List.of(job("Java_Developer"))).isEmpty());
        assertTrue(paths.isEmpty());
    }
}
