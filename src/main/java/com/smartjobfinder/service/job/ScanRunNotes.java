package com.smartjobfinder.service.job;

import java.nio.charset.StandardCharsets;

/**
 * UTF-8 byte-safe truncation helper for MySQL TEXT columns (65,535-byte hard limit).
 */
public final class ScanRunNotes {

    public static final int MAX_ERROR_MESSAGE_BYTES = 60_000;
    private static final String TRUNCATED_SUFFIX = "\n... [truncated]";

    private ScanRunNotes() {
    }

    public static String truncateUtf8(String text) {
        return truncateUtf8(text, MAX_ERROR_MESSAGE_BYTES);
    }

    public static String truncateUtf8(String text, int maxBytes) {
        if (text == null) {
            return null;
        }
        if (maxBytes <= 0) {
            return "";
        }
        byte[] full = text.getBytes(StandardCharsets.UTF_8);
        if (full.length <= maxBytes) {
            return text;
        }

        byte[] suffixBytes = TRUNCATED_SUFFIX.getBytes(StandardCharsets.UTF_8);
        if (maxBytes <= suffixBytes.length) {
            return sliceByCodePoints(text, maxBytes);
        }
        return sliceByCodePoints(text, maxBytes - suffixBytes.length) + TRUNCATED_SUFFIX;
    }

    public static String appendTruncated(String existing, String addition) {
        if (addition == null || addition.isBlank()) {
            return truncateUtf8(existing);
        }
        if (existing == null || existing.isBlank()) {
            return truncateUtf8(addition);
        }
        if (existing.contains(addition)) {
            return truncateUtf8(existing);
        }
        return truncateUtf8(existing + "\n" + addition);
    }

    private static String sliceByCodePoints(String text, int maxBytes) {
        int usedBytes = 0;
        int endIndex = 0;
        while (endIndex < text.length()) {
            int cp = text.codePointAt(endIndex);
            int charCount = Character.charCount(cp);
            int cpBytes = utf8ByteLength(cp);
            if (usedBytes + cpBytes > maxBytes) {
                break;
            }
            usedBytes += cpBytes;
            endIndex += charCount;
        }
        return text.substring(0, endIndex);
    }

    private static int utf8ByteLength(int codePoint) {
        if (codePoint <= 0x7F) {
            return 1;
        }
        if (codePoint <= 0x7FF) {
            return 2;
        }
        if (Character.isSupplementaryCodePoint(codePoint)) {
            return 4;
        }
        if (Character.isSurrogate((char) codePoint)) {
            return 1;
        }
        return 3;
    }
}
