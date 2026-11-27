package com.smartjobfinder.integration.gmail;

import com.google.api.services.gmail.model.MessagePart;
import com.google.api.services.gmail.model.MessagePartBody;
import com.google.api.services.gmail.model.MessagePartHeader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GmailMessageBodiesTest {

    @Test
    @DisplayName("Should prefer nested text/html part over text/plain")
    void testPrefersHtmlOverPlain() {
        MessagePart plain = part("text/plain", "Plain body", StandardCharsets.UTF_8, null);
        MessagePart html = part("text/html", "<p>HTML body</p>", StandardCharsets.UTF_8, null);
        MessagePart alternative = new MessagePart()
                .setMimeType("multipart/alternative")
                .setParts(List.of(plain, html));
        MessagePart root = new MessagePart()
                .setMimeType("multipart/mixed")
                .setParts(List.of(alternative));

        assertEquals("<p>HTML body</p>", GmailMessageBodies.bestBody(root));
    }

    @Test
    @DisplayName("Should fall back to text/plain when no HTML part exists")
    void testFallsBackToPlain() {
        MessagePart plain = part("text/plain", "Plain only", StandardCharsets.UTF_8, null);
        MessagePart root = new MessagePart()
                .setMimeType("multipart/mixed")
                .setParts(List.of(plain));

        assertEquals("Plain only", GmailMessageBodies.bestBody(root));
    }

    @Test
    @DisplayName("Should decode part using declared Content-Type charset and fall back safely to UTF-8")
    void testCharsetHandling() {
        String text = "Bengaluru \u00B7 \u00E9";
        MessagePart latin1Part = part(
                "text/html",
                text,
                StandardCharsets.ISO_8859_1,
                "text/html; charset=\"ISO-8859-1\"");
        MessagePart invalidCharsetPart = new MessagePart()
                .setHeaders(List.of(new MessagePartHeader().setName("Content-Type").setValue("text/plain; charset=not-a-real-charset")));

        assertEquals(text, GmailMessageBodies.bestBody(latin1Part));
        assertEquals(StandardCharsets.ISO_8859_1, GmailMessageBodies.charsetOf(latin1Part));
        assertEquals(StandardCharsets.UTF_8, GmailMessageBodies.charsetOf(invalidCharsetPart));
        assertEquals("", GmailMessageBodies.bestBody(null));
    }

    private static MessagePart part(String mimeType, String text, Charset charset, String contentTypeHeader) {
        String encoded = Base64.getUrlEncoder().encodeToString(text.getBytes(charset));
        MessagePart part = new MessagePart()
                .setMimeType(mimeType)
                .setBody(new MessagePartBody().setData(encoded));
        if (contentTypeHeader != null) {
            part.setHeaders(List.of(new MessagePartHeader().setName("Content-Type").setValue(contentTypeHeader)));
        }
        return part;
    }
}
