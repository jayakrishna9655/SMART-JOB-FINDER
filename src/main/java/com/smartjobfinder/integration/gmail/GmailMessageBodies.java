package com.smartjobfinder.integration.gmail;

import com.google.api.services.gmail.model.MessagePart;
import com.google.api.services.gmail.model.MessagePartHeader;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GmailMessageBodies {

    private static final Pattern CHARSET = Pattern.compile("(?i)charset\\s*=\\s*\"?([^\";\\s]+)");

    private GmailMessageBodies() {
    }

    public static String bestBody(MessagePart payload) {
        String html = firstPart(payload, "text/html");
        return html.isEmpty() ? firstPart(payload, "text/plain") : html;
    }

    static String firstPart(MessagePart part, String mimeType) {
        if (part == null) {
            return "";
        }
        if (mimeType.equalsIgnoreCase(part.getMimeType())
                && part.getBody() != null
                && part.getBody().getData() != null) {
            byte[] bytes = Base64.getUrlDecoder().decode(part.getBody().getData());
            return new String(bytes, charsetOf(part));
        }
        if (part.getParts() != null) {
            for (MessagePart subPart : part.getParts()) {
                String result = firstPart(subPart, mimeType);
                if (!result.isEmpty()) {
                    return result;
                }
            }
        }
        return "";
    }

    static Charset charsetOf(MessagePart part) {
        if (part.getHeaders() != null) {
            for (MessagePartHeader header : part.getHeaders()) {
                if ("Content-Type".equalsIgnoreCase(header.getName()) && header.getValue() != null) {
                    Matcher matcher = CHARSET.matcher(header.getValue());
                    if (matcher.find()) {
                        try {
                            return Charset.forName(matcher.group(1));
                        } catch (Exception e) {
                            return StandardCharsets.UTF_8;
                        }
                    }
                }
            }
        }
        return StandardCharsets.UTF_8;
    }
}
