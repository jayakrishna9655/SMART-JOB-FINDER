package com.smartjobfinder.integration.enrichment;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/** Strict rules for deciding that two postings are the same job. */
public final class JobMatchingRules {

    private static final Set<String> COMPANY_SUFFIXES = Set.of(
            "inc", "incorporated", "ltd", "limited", "llc", "llp", "pvt", "private",
            "plc", "corp", "corporation", "co", "company", "gmbh", "the");
    private static final Set<String> UNKNOWN_LOCATIONS = Set.of("", "location unspecified", "unknown location");

    private JobMatchingRules() {
    }

    public static String normalizeCompany(String name) {
        if (name == null) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        for (String word : name.toLowerCase(Locale.ROOT).replace("&", " and ").split("[^a-z0-9]+")) {
            if (!word.isEmpty() && !COMPANY_SUFFIXES.contains(word)) {
                result.append(result.length() > 0 ? " " : "").append(word);
            }
        }
        return result.toString();
    }

    /** Equal after removing case, punctuation and legal suffixes such as "Pvt Ltd". */
    public static boolean sameCompany(String a, String b) {
        String left = normalizeCompany(a);
        return !left.isEmpty() && !left.equals("unknown") && left.equals(normalizeCompany(b));
    }

    public static String normalizeTitle(String title) {
        if (title == null) {
            return "";
        }
        return title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9+#]+", " ").trim();
    }

    /** Exactly the same title apart from case and punctuation. "Senior Java Developer" is not "Java Developer". */
    public static boolean sameTitle(String a, String b) {
        String left = normalizeTitle(a);
        return !left.isEmpty() && left.equals(normalizeTitle(b));
    }

    private static boolean isKnown(String location) {
        return location != null && !UNKNOWN_LOCATIONS.contains(normalizeTitle(location));
    }

    /** True when both name the same city or region; unknown locations never match. */
    public static boolean compatibleLocation(String jobLocation, String candidateLocation) {
        String job = normalizeTitle(jobLocation);
        String candidate = normalizeTitle(candidateLocation);
        if (UNKNOWN_LOCATIONS.contains(job) || UNKNOWN_LOCATIONS.contains(candidate)) {
            return false;
        }
        String jobCity = normalizeTitle(jobLocation.split("[,·|/(]")[0]);
        String candidateCity = normalizeTitle(candidateLocation.split("[,·|/(]")[0]);
        return (!jobCity.isEmpty() && candidate.contains(jobCity)) || (!candidateCity.isEmpty() && job.contains(candidateCity));
    }

    /**
     * The one candidate with exactly the job's title. When several share the title, the location must pick one.
     * Anything still ambiguous is not a match.
     */
    public static <T> Optional<T> uniqueMatch(String title, String location, List<T> candidates,
                                              Function<T, String> titleOf, Function<T, String> locationOf) {
        List<T> sameTitle = candidates.stream().filter(c -> sameTitle(title, titleOf.apply(c))).toList();
        if (sameTitle.size() == 1) {
            String candidateLocation = locationOf.apply(sameTitle.get(0));
            boolean bothKnown = isKnown(location) && isKnown(candidateLocation);
            return bothKnown && !compatibleLocation(location, candidateLocation)
                    ? Optional.empty()
                    : Optional.of(sameTitle.get(0));
        }
        List<T> sameLocation = sameTitle.stream()
                .filter(c -> location != null && compatibleLocation(location, locationOf.apply(c)))
                .toList();
        return sameLocation.size() == 1 ? Optional.of(sameLocation.get(0)) : Optional.empty();
    }
}
