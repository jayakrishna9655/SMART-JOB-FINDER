package com.smartjobfinder.enums;

public enum WorkMode {
    REMOTE,
    HYBRID,
    ONSITE,
    UNKNOWN;

    public static WorkMode fromString(String val) {
        if (val == null || val.isBlank()) {
            return UNKNOWN;
        }
        String clean = val.trim().toUpperCase();
        if (clean.contains("REMOTE")) return REMOTE;
        if (clean.contains("HYBRID")) return HYBRID;
        if (clean.contains("ONSITE") || clean.contains("ON-SITE") || clean.contains("OFFICE")) return ONSITE;
        return UNKNOWN;
    }
}

