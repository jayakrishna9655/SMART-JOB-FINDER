package com.smartjobfinder.controller;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    private byte[] createSamplePdf() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 700);
                cs.showText("Arun Kumar - Java Developer with Spring Boot and MySQL.");
                cs.endText();
            }
            doc.save(baos);
        }
        return baos.toByteArray();
    }

    @Test
    @DisplayName("GET /api/health returns application status")
    void testHealthEndpoint() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("UP")))
                .andExpect(jsonPath("$.application", is("Smart Job Finder")));
    }

    @Test
    @DisplayName("GET /api/config returns non-secret configurations")
    void testConfigEndpoint() throws Exception {
        mockMvc.perform(get("/api/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleTimezone", is("Asia/Kolkata")))
                .andExpect(jsonPath("$.minimumMatchScore", is(90)));
    }

    @Test
    @DisplayName("GET /api/jobs returns job list")
    void testJobsEndpoint() throws Exception {
        mockMvc.perform(get("/api/jobs"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("POST /api/resume/upload extracts profile and persists")
    void testResumeUpload() throws Exception {
        byte[] pdf = createSamplePdf();
        MockMultipartFile file = new MockMultipartFile(
                "file", "my_resume.pdf", "application/pdf", pdf);

        mockMvc.perform(multipart("/api/resume/upload").file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.fileName", is("my_resume.pdf")))
                .andExpect(jsonPath("$.profileId", notNullValue()));
    }

    @Test
    @DisplayName("GET /api/resume/profile returns active profile after upload")
    void testGetActiveProfile() throws Exception {
        byte[] pdf = createSamplePdf();
        MockMultipartFile file = new MockMultipartFile(
                "file", "active_resume.pdf", "application/pdf", pdf);

        mockMvc.perform(multipart("/api/resume/upload").file(file))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/resume/profile"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileName", is("active_resume.pdf")))
                .andExpect(jsonPath("$.skills", notNullValue()));
    }

    @Test
    @DisplayName("POST /api/scan/run triggers manual scan")
    void testManualScanEndpoint() throws Exception {
        mockMvc.perform(post("/api/scan/run"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)));
    }

    @Test
    @DisplayName("POST /api/jobs/manual queues a job for the next scan")
    void testManualJobIsStoredByNextScan() throws Exception {
        String url = "https://example.com/manual/" + System.nanoTime();
        String body = """
                {"title": "Java Developer", "company": "Acme", "location": "Chennai",
                 "description": "Java and Spring Boot role building REST APIs for a large backend platform.",
                 "url": "%s"}
                """.formatted(url);

        mockMvc.perform(post("/api/jobs/manual").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.success", is(true)));

        mockMvc.perform(post("/api/scan/run"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.discovered", is(1)));

        mockMvc.perform(get("/api/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].originalUrl", hasItem(url)));
    }

    @Test
    @DisplayName("POST /api/jobs/manual rejects incomplete jobs")
    void testManualJobValidation() throws Exception {
        mockMvc.perform(post("/api/jobs/manual").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"Java Developer\", \"url\": \"not-a-url\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/scan/run says when no job source is enabled")
    void testScanReportsNoSources() throws Exception {
        mockMvc.perform(post("/api/scan/run"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings", containsString("No job sources are enabled")));
    }

    @Test
    @DisplayName("POST /api/gmail/authorize fails cleanly without credentials")
    void testGmailAuthorizeWithoutCredentials() throws Exception {
        mockMvc.perform(post("/api/gmail/authorize"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)));
    }
}
