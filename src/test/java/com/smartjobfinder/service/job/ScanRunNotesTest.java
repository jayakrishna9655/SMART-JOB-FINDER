package com.smartjobfinder.service.job;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScanRunNotesTest {

    @Test
    @DisplayName("Should return null or fit short messages untouched")
    void testShortAndNullInputs() {
        assertNull(ScanRunNotes.truncateUtf8(null));
        assertEquals("short message", ScanRunNotes.truncateUtf8("short message"));
    }

    @Test
    @DisplayName("Should keep UTF-8 byte length below MySQL TEXT 65,535-byte limit with 3-byte symbols")
    void testThreeByteCharactersFitWithinMySqlTextLimit() {
        // 30,000 * 3 bytes = 90,000 bytes (over 65,535) despite only 30,000 Java chars
        String rupees = "\u20B9".repeat(30_000);
        String truncated = ScanRunNotes.truncateUtf8(rupees);

        byte[] utf8 = truncated.getBytes(StandardCharsets.UTF_8);
        assertTrue(utf8.length <= ScanRunNotes.MAX_ERROR_MESSAGE_BYTES);
        assertTrue(utf8.length < 65_535);
        assertTrue(truncated.endsWith("[truncated]"));
        // Verify valid UTF-8 round-trip (no partial multibyte replacement chars)
        assertFalse(truncated.contains("\uFFFD"));
    }

    @Test
    @DisplayName("Should never split 4-byte supplementary emoji surrogate pairs at truncation boundary")
    void testSupplementaryCodePointsNotSplit() {
        String emojis = "\uD83D\uDE80".repeat(20_000); // 40,000 chars, 80,000 UTF-8 bytes
        String truncated = ScanRunNotes.truncateUtf8(emojis);

        byte[] utf8 = truncated.getBytes(StandardCharsets.UTF_8);
        assertTrue(utf8.length <= ScanRunNotes.MAX_ERROR_MESSAGE_BYTES);
        assertTrue(utf8.length < 65_535);
        String roundTripped = new String(utf8, StandardCharsets.UTF_8);
        assertEquals(truncated, roundTripped);
        for (int i = 0; i < truncated.length(); i++) {
            char c = truncated.charAt(i);
            if (Character.isHighSurrogate(c)) {
                assertTrue(i + 1 < truncated.length() && Character.isLowSurrogate(truncated.charAt(i + 1)));
            }
        }
    }

    @Test
    @DisplayName("appendTruncated should append without duplication and respect byte cap")
    void testAppendTruncated() {
        String base = "x".repeat(59_990);
        String appended = ScanRunNotes.appendTruncated(base, "heartbeat expired \u20B9");
        assertTrue(appended.getBytes(StandardCharsets.UTF_8).length <= ScanRunNotes.MAX_ERROR_MESSAGE_BYTES);

        assertEquals("Existing note", ScanRunNotes.appendTruncated("Existing note", "Existing note"));
    }
}
