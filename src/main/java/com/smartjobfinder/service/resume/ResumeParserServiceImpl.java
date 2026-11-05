package com.smartjobfinder.service.resume;

import com.smartjobfinder.exception.InvalidFileException;
import com.smartjobfinder.exception.ResumeParsingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.List;

@Service
public class ResumeParserServiceImpl implements ResumeParserService {

    private static final Logger log = LoggerFactory.getLogger(ResumeParserServiceImpl.class);

    private final List<ResumeParser> parsers;

    public ResumeParserServiceImpl(List<ResumeParser> parsers) {
        this.parsers = parsers;
    }

    @Override
    public boolean isSupported(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return false;
        }
        return parsers.stream().anyMatch(p -> p.supports(fileName));
    }

    @Override
    public String extractText(InputStream inputStream, String fileName) throws ResumeParsingException {
        if (fileName == null || fileName.isBlank()) {
            throw new InvalidFileException("Resume file name cannot be empty");
        }
        if (inputStream == null) {
            throw new InvalidFileException("Resume input stream cannot be null");
        }

        ResumeParser matchedParser = parsers.stream()
                .filter(p -> p.supports(fileName))
                .findFirst()
                .orElseThrow(() -> new InvalidFileException("Unsupported resume file format for: " + fileName + ". Only PDF and DOCX files are supported."));

        log.info("Parsing resume '{}' with {}", fileName, matchedParser.getClass().getSimpleName());
        return matchedParser.parse(inputStream);
    }
}

