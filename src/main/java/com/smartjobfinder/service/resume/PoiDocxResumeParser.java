package com.smartjobfinder.service.resume;

import com.smartjobfinder.exception.ResumeParsingException;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.InputStream;

@Component
public class PoiDocxResumeParser implements ResumeParser {

    private static final Logger log = LoggerFactory.getLogger(PoiDocxResumeParser.class);

    @Override
    public boolean supports(String fileName) {
        return fileName != null && fileName.trim().toLowerCase().endsWith(".docx");
    }

    @Override
    public String parse(InputStream inputStream) throws ResumeParsingException {
        if (inputStream == null) {
            throw new ResumeParsingException("Input stream is null");
        }
        try {
            byte[] bytes = inputStream.readAllBytes();
            if (bytes.length == 0) {
                throw new ResumeParsingException("DOCX file is empty");
            }
            try (java.io.ByteArrayInputStream bais = new java.io.ByteArrayInputStream(bytes);
                 XWPFDocument document = new XWPFDocument(bais);
                 XWPFWordExtractor extractor = new XWPFWordExtractor(document)) {
                String text = extractor.getText();
                if (text == null || text.trim().isEmpty()) {
                    throw new ResumeParsingException("DOCX contained no readable text");
                }
                log.info("Successfully parsed DOCX resume. Extracted {} characters.", text.length());
                return text;
            }
        } catch (ResumeParsingException rpe) {
            throw rpe;
        } catch (Exception e) {
            log.error("Failed to parse DOCX resume: {}", e.getMessage(), e);
            throw new ResumeParsingException("Failed to extract text from DOCX: " + e.getMessage(), e);
        }
    }
}

