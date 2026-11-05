package com.smartjobfinder.integration.enrichment;

import com.smartjobfinder.integration.http.GuardedJobBoardHttpClient;
import com.smartjobfinder.integration.http.JobBoardHttpClient;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Answers from fixed mock data, records every address asked for, and applies the real LinkedIn guard. */
class FakeJobBoards implements JobBoardHttpClient {

    static final String GREENHOUSE_JOBS = "https://boards-api.greenhouse.io/v1/boards/acme/jobs?content=true";
    static final String GREENHOUSE_BOARD = "https://boards-api.greenhouse.io/v1/boards/acme";
    static final String LEVER_POSTINGS = "https://api.lever.co/v0/postings/globex?mode=json";

    static final String LONG_TEXT = "Build REST APIs with Java 17 and Spring Boot. Work with MySQL, Docker and AWS. "
            + "Requires 1-3 years of experience. Work 5 days a week.";

    final List<String> requested = new ArrayList<>();
    final Map<String, String> answers = new HashMap<>();
    final Map<String, IOException> failures = new HashMap<>();

    FakeJobBoards withGreenhouse() {
        answers.put(GREENHOUSE_BOARD, "{\"name\": \"Acme Corp\"}");
        answers.put(GREENHOUSE_JOBS, """
                {"jobs": [
                  {"id": 101, "title": "Java Developer", "location": {"name": "Chennai, Tamil Nadu, India"},
                   "absolute_url": "https://boards.greenhouse.io/acme/jobs/101",
                   "content": "&lt;p&gt;%s&lt;/p&gt;", "first_published": "2026-11-01T09:00:00+05:30"},
                  {"id": 102, "title": "Java Developer", "location": {"name": "Pune, India"},
                   "absolute_url": "https://boards.greenhouse.io/acme/jobs/102",
                   "content": "&lt;p&gt;Pune team. %s&lt;/p&gt;", "first_published": "2026-11-01T09:00:00+05:30"},
                  {"id": 103, "title": "Senior Java Developer", "location": {"name": "Chennai, India"},
                   "absolute_url": "https://boards.greenhouse.io/acme/jobs/103",
                   "content": "&lt;p&gt;Senior role. %s&lt;/p&gt;"}
                ]}
                """.formatted(LONG_TEXT, LONG_TEXT, LONG_TEXT));
        return this;
    }

    FakeJobBoards withLever() {
        answers.put(LEVER_POSTINGS, """
                [
                  {"id": "0b6a1c1e-7d1c-4c55-9a64-2d3f0e9a1b11", "text": "Spring Boot Engineer",
                   "hostedUrl": "https://jobs.lever.co/globex/0b6a1c1e-7d1c-4c55-9a64-2d3f0e9a1b11",
                   "descriptionPlain": "%s", "categories": {"location": "Remote India", "commitment": "Full-time"},
                   "createdAt": 1793491200000}
                ]
                """.formatted(LONG_TEXT));
        return this;
    }

    @Override
    public Response get(String url) throws IOException {
        requested.add(url);
        GuardedJobBoardHttpClient.requireAllowed(url);
        if (failures.containsKey(url)) {
            throw failures.get(url);
        }
        String body = answers.get(url);
        return body != null ? new Response(200, body) : new Response(404, "");
    }
}
