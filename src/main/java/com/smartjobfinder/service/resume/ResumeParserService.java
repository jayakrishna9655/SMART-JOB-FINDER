package com.smartjobfinder.service.resume;

import com.smartjobfinder.exception.ResumeParsingException;
import java.io.InputStream;

public interface ResumeParserService {

    String extractText(InputStream inputStream, String fileName) throws ResumeParsingException;

    boolean isSupported(String fileName);
}

