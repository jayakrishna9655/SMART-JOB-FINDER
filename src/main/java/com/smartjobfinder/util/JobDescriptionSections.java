package com.smartjobfinder.util;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Separates what a job requires from what it only would like to have. */
public final class JobDescriptionSections {

    public record Sections(String required, String optional) {
    }

    private static final int MAX_HEADING_LENGTH = 60;

    private static final Pattern OPTIONAL_HEADING = Pattern.compile(
            "(?i)^\\W*(?:(?:nice|good|great)[\\s-]+to[\\s-]+have|bonus|preferred|desired|desirable|optional|additional\\s+(?:skills|qualifications))\\b.*");

    private static final Pattern REQUIRED_HEADING = Pattern.compile(
            "(?i)^\\W*(?:must[\\s-]+have|required|requirements?|mandatory|key\\s+skills|skills|technical\\s+skills|qualifications?"
                    + "|responsibilities|what\\s+you|who\\s+you|about|the\\s+role|role|experience|benefits|what\\s+we|why\\b)\\b.*");

    private static final Pattern OPTIONAL_MARKER = Pattern.compile(
            "(?i)\\b(?:nice[\\s-]+to[\\s-]+have|good[\\s-]+to[\\s-]+have|preferred|bonus|desirable|a\\s+plus|added\\s+advantage|optional)\\b");

    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.;!?])\\s+");

    private JobDescriptionSections() {
    }

    public static Sections split(String description) {
        List<String> required = new ArrayList<>();
        List<String> optional = new ArrayList<>();
        if (description == null) {
            return new Sections("", "");
        }

        boolean inOptionalSection = false;
        for (String line : description.split("\n")) {
            if (isHeading(line, OPTIONAL_HEADING)) {
                inOptionalSection = true;
                optional.add(line);
                continue;
            }
            if (isHeading(line, REQUIRED_HEADING)) {
                inOptionalSection = false;
                required.add(line);
                continue;
            }
            if (inOptionalSection) {
                optional.add(line);
                continue;
            }
            for (String sentence : SENTENCE_END.split(line)) {
                (OPTIONAL_MARKER.matcher(sentence).find() ? optional : required).add(sentence);
            }
        }
        return new Sections(String.join("\n", required), String.join("\n", optional));
    }

    private static boolean isHeading(String line, Pattern heading) {
        return line.length() <= MAX_HEADING_LENGTH && heading.matcher(line).matches();
    }
}
