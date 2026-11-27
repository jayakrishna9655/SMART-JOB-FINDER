package com.smartjobfinder.util;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class UrlNormalizationUtils {

    private static final Pattern LINKEDIN_JOB_ID_PATTERN = Pattern.compile(
            "(?:/jobs/view/|currentJobId=)(\\d+)");

    private static final Set<String> TRACKING_PARAMS = Set.of(
            "ref", "refid", "referrer", "source", "src", "gh_src", "trk", "trackingid", "midtoken",
            "fbclid", "gclid", "mc_cid", "mc_eid", "lever-source", "lever-origin", "lever-via");

    private UrlNormalizationUtils() {
    }

    public static String normalizeUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return "";
        }
        String clean = rawUrl.trim();

        // Check if it's a LinkedIn job URL with job ID
        Matcher matcher = LINKEDIN_JOB_ID_PATTERN.matcher(clean);
        if (matcher.find()) {
            String jobId = matcher.group(1);
            return "https://www.linkedin.com/jobs/view/" + jobId;
        }

        try {
            URI uri = new URI(clean);
            String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase() : "https";
            String host = uri.getHost() != null ? uri.getHost().toLowerCase() : "";
            String path = uri.getPath() != null ? uri.getPath() : "";

            // Remove trailing slashes
            while (path.endsWith("/") && path.length() > 1) {
                path = path.substring(0, path.length() - 1);
            }

            String query = identifyingQuery(uri.getRawQuery());
            return scheme + "://" + host + path + (query.isEmpty() ? "" : "?" + query);
        } catch (Exception e) {
            // Strip query string if any
            int qIdx = clean.indexOf('?');
            if (qIdx > 0) {
                clean = clean.substring(0, qIdx);
            }
            int hIdx = clean.indexOf('#');
            if (hIdx > 0) {
                clean = clean.substring(0, hIdx);
            }
            return clean.toLowerCase();
        }
    }

    private static String identifyingQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return "";
        }
        return Arrays.stream(rawQuery.split("&"))
                .filter(param -> {
                    String name = param.split("=", 2)[0].toLowerCase(Locale.ROOT);
                    return !name.isEmpty() && !name.startsWith("utm_") && !TRACKING_PARAMS.contains(name);
                })
                .sorted()
                .collect(Collectors.joining("&"));
    }

    public static String sha256Hex(String text) {
        if (text == null) {
            return null;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    public static String extractLinkedInJobId(String url) {
        if (url == null) return null;
        Matcher matcher = LINKEDIN_JOB_ID_PATTERN.matcher(url);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }
}

