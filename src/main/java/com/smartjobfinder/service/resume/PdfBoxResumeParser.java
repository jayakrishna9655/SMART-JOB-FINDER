package com.smartjobfinder.service.resume;

import com.smartjobfinder.exception.ResumeParsingException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.InputStream;

@Component
public class PdfBoxResumeParser implements ResumeParser {

    private static final Logger log = LoggerFactory.getLogger(PdfBoxResumeParser.class);

    @Override
    public boolean supports(String fileName) {
        return fileName != null && fileName.trim().toLowerCase().endsWith(".pdf");
    }

    @Override
    public String parse(InputStream inputStream) throws ResumeParsingException {
        if (inputStream == null) {
            throw new ResumeParsingException("Input stream is null");
        }
        try {
            byte[] bytes = inputStream.readAllBytes();
            if (bytes.length == 0) {
                throw new ResumeParsingException("PDF file is empty");
            }
            try (PDDocument document = Loader.loadPDF(bytes)) {
                if (document.isEncrypted()) {
                    throw new ResumeParsingException("PDF file is password protected/encrypted");
                }
                PDFTextStripper textStripper = new PDFTextStripper();
                textStripper.setSortByPosition(true);
                String text = textStripper.getText(document);
                if (text == null || text.trim().isEmpty()) {
                    throw new ResumeParsingException("PDF contained no readable text");
                }
                log.info("Successfully parsed PDF resume. Extracted {} characters.", text.length());
                return text;
            }
        } catch (ResumeParsingException rpe) {
            throw rpe;
        } catch (Exception e) {
            log.error("Failed to parse PDF resume: {}", e.getMessage(), e);
            throw new ResumeParsingException("Failed to extract text from PDF: " + e.getMessage(), e);
        }
    }
}

