package com.smartjobfinder.service.resume;

import com.smartjobfinder.entity.ResumeProfile;
import com.smartjobfinder.entity.ResumeSkill;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ResumeProfileServiceTest {

    @Autowired
    private ResumeProfileService resumeProfileService;

    private byte[] createSyntheticPdf(String text) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 700);
                cs.showText(text);
                cs.endText();
            }
            doc.save(baos);
        }
        return baos.toByteArray();
    }

    @Test
    @DisplayName("Should process resume, persist profile, and extract skills")
    void testProcessAndSaveResume() throws IOException {
        byte[] pdf = createSyntheticPdf("Java Developer with Spring Boot, MySQL, REST APIs and Git.");
        ResumeProfile profile = resumeProfileService.processAndSaveResume(
                new ByteArrayInputStream(pdf), "candidate_resume.pdf");

        assertNotNull(profile.getId());
        assertEquals("candidate_resume.pdf", profile.getFileName());
        assertTrue(profile.getActive());
        assertEquals(1, profile.getVersion());

        Optional<ResumeProfile> active = resumeProfileService.getActiveProfile();
        assertTrue(active.isPresent());
        assertEquals(profile.getId(), active.get().getId());

        List<ResumeSkill> skills = resumeProfileService.getActiveSkills();
        assertFalse(skills.isEmpty());
        assertTrue(skills.stream().anyMatch(s -> s.getSkillName().equalsIgnoreCase("Java")));
        assertTrue(skills.stream().anyMatch(s -> s.getSkillName().equalsIgnoreCase("Spring Boot")));
    }

    @Test
    @DisplayName("Should increment version when new resume is uploaded")
    void testResumeVersioning() throws IOException {
        byte[] pdf1 = createSyntheticPdf("Java Developer v1 with Spring Boot");
        ResumeProfile p1 = resumeProfileService.processAndSaveResume(
                new ByteArrayInputStream(pdf1), "v1.pdf");
        assertEquals(1, p1.getVersion());

        byte[] pdf2 = createSyntheticPdf("Java Developer v2 with Spring Boot, Docker, AWS");
        ResumeProfile p2 = resumeProfileService.processAndSaveResume(
                new ByteArrayInputStream(pdf2), "v2.pdf");

        assertEquals(2, p2.getVersion());
        assertTrue(p2.getActive());

        Optional<ResumeProfile> currentActive = resumeProfileService.getActiveProfile();
        assertTrue(currentActive.isPresent());
        assertEquals(p2.getId(), currentActive.get().getId());
    }
}

