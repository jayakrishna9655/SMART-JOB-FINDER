package com.smartjobfinder.integration.enrichment;

import java.util.ArrayList;
import java.util.List;

/**
 * One configured job board: "token" or "token=Company Name".
 * The name is how LinkedIn writes the company, used to match alert email jobs.
 */
public record BoardEntry(String token, String companyName) {

    public static List<BoardEntry> parseAll(List<String> raw) {
        List<BoardEntry> entries = new ArrayList<>();
        if (raw == null) {
            return entries;
        }
        for (String item : raw) {
            if (item == null || item.isBlank()) {
                continue;
            }
            int split = item.indexOf('=');
            String token = (split >= 0 ? item.substring(0, split) : item).trim();
            String name = split >= 0 ? item.substring(split + 1).trim() : "";
            if (!token.isEmpty()) {
                entries.add(new BoardEntry(token, name.isEmpty() ? null : name));
            }
        }
        return entries;
    }
}
