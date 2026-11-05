package com.smartjobfinder.service.resume;

import com.smartjobfinder.exception.InvalidFileException;
import com.smartjobfinder.exception.ResumeParsingException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ResumeParserTest {

    private PdfBoxResumeParser pdfParser;
    private PoiDocxResumeParser docxParser;
    private ResumeParserServiceImpl service;

    @BeforeEach
    void setUp() {
        pdfParser = new PdfBoxResumeParser();
        docxParser = new PoiDocxResumeParser();
        service = new ResumeParserServiceImpl(List.of(pdfParser, docxParser));
    }

    private byte[] createSamplePdf(String content) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 700);
                cs.showText(content);
                cs.endText();
            }
            doc.save(baos);
        }
        return baos.toByteArray();
    }

    private byte[] createSampleDocx(String content) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (XWPFDocument doc = new XWPFDocument()) {
            XWPFParagraph p = doc.createParagraph();
            XWPFRun r = p.createRun();
            r.setText(content);
            doc.write(baos);
        }
        return baos.toByteArray();
    }

    @Test
    @DisplayName("Should parse valid PDF resume")
    void testParseValidPdf() throws Exception {
        byte[] pdfBytes = createSamplePdf("Candidate Name: John Doe. Java Backend Developer with Spring Boot.");
        String text = service.extractText(new ByteArrayInputStream(pdfBytes), "resume.pdf");

        assertNotNull(text);
        assertTrue(text.contains("Java Backend Developer"));
        assertTrue(text.contains("Spring Boot"));
    }

    @Test
    @DisplayName("Should parse valid DOCX resume")
    void testParseValidDocx() throws Exception {
        byte[] docxBytes = createSampleDocx("Candidate Name: Jane Doe. Core Java, REST APIs and MySQL developer.");
        String text = service.extractText(new ByteArrayInputStream(docxBytes), "resume.docx");

        assertNotNull(text);
        assertTrue(text.contains("Core Java"));
        assertTrue(text.contains("REST APIs"));
    }

    @Test
    @DisplayName("Should reject empty PDF file")
    void testEmptyPdf() {
        assertThrows(ResumeParsingException.class, () ->
                service.extractText(new ByteArrayInputStream(new byte[0]), "empty.pdf"));
    }

    @Test
    @DisplayName("Should reject unsupported file formats")
    void testUnsupportedFormat() {
        assertThrows(InvalidFileException.class, () ->
                service.extractText(new ByteArrayInputStream("some text".getBytes()), "resume.txt"));
    }

    @Test
    @DisplayName("Should reject empty or blank file name")
    void testBlankFileName() {
        assertThrows(InvalidFileException.class, () ->
                service.extractText(new ByteArrayInputStream("some text".getBytes()), "   "));
    }
}

