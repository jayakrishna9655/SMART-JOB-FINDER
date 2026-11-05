package com.smartjobfinder.util;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ExperienceRequirementParser {

    public record ExperienceRange(double min, Double max) {
    }

    private static final Pattern YEARS_PATTERN = Pattern.compile(
            "(?i)(?<![\\d.])(?:(\\d+(?:\\.\\d+)?)\\s*(?:-|–|—|to)\\s*)?(\\d+(?:\\.\\d+)?)(\\s*\\+)?\\s*(?:years?|yrs?)\\b");

    private static final Pattern NOT_A_REQUIREMENT_AFTER = Pattern.compile(
            "(?i)^\\s*(?:ago\\b|old\\b|history\\b|warranty\\b|degree\\b|course\\b|program\\b|bachelor|contract\\b|term\\b"
                    + "|of\\s+(?:history|heritage|excellence|operations?|business|service|warranty)\\b"
                    + "|in\\s+(?:business|operation)\\b)");

    private static final Pattern NOT_A_REQUIREMENT_BEFORE = Pattern.compile(
            "(?i)\\b(?:founded|established|since|within|for\\s+over|(?:over|for|in)\\s+the\\s+(?:last|past)"
                    + "|up\\s*to|less\\s+than|under|at\\s+most|maximum\\s+of|max)\\b[^.;!?]{0,25}$");

    private static final Pattern OPTIONAL_SENTENCE = Pattern.compile(
            "(?i)\\b(?:preferred|nice\\s+to\\s+have|good\\s+to\\s+have|bonus|desirable|a\\s+plus|advantage)\\b");

    private ExperienceRequirementParser() {
    }

    /** Returns the most demanding required experience stated in the text. */
    public static Optional<ExperienceRange> parse(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }

        ExperienceRange strictest = null;
        Matcher matcher = YEARS_PATTERN.matcher(text);
        while (matcher.find()) {
            if (!isRequirement(text, matcher.start(), matcher.end())) {
                continue;
            }
            ExperienceRange range = toRange(matcher);
            if (strictest == null || range.min() > strictest.min()) {
                strictest = range;
            }
        }
        return Optional.ofNullable(strictest);
    }

    private static ExperienceRange toRange(Matcher matcher) {
        double upper = Double.parseDouble(matcher.group(2));
        if (matcher.group(1) != null) {
            return new ExperienceRange(Double.parseDouble(matcher.group(1)), upper);
        }
        return new ExperienceRange(upper, null);
    }

    private static boolean isRequirement(String text, int start, int end) {
        if (NOT_A_REQUIREMENT_AFTER.matcher(text.substring(end)).find()
                || NOT_A_REQUIREMENT_BEFORE.matcher(text.substring(Math.max(0, start - 40), start)).find()) {
            return false;
        }
        return !OPTIONAL_SENTENCE.matcher(sentenceAround(text, start, end)).find();
    }

    private static String sentenceAround(String text, int start, int end) {
        int from = start;
        while (from > 0 && !isSentenceEnd(text, from - 1)) {
            from--;
        }
        int to = end;
        while (to < text.length() && !isSentenceEnd(text, to)) {
            to++;
        }
        return text.substring(from, to);
    }

    private static boolean isSentenceEnd(String text, int index) {
        char c = text.charAt(index);
        if (c == '\n' || c == ';' || c == '!' || c == '?') {
            return true;
        }
        return c == '.' && (index + 1 == text.length() || Character.isWhitespace(text.charAt(index + 1)));
    }
}
