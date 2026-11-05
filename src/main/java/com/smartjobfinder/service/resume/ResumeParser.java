package com.smartjobfinder.service.resume;

import com.smartjobfinder.exception.ResumeParsingException;
import java.io.InputStream;

public interface ResumeParser {

    boolean supports(String fileName);

    String parse(InputStream inputStream) throws ResumeParsingException;
}

