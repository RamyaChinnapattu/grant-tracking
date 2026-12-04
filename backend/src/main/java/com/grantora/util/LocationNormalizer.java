package com.grantora.util;

import java.util.Locale;
import java.util.Map;

/**
 * Reusable, locale-independent normalization for geographic state and district names.
 * Prevents duplicate analytics rows caused by inconsistent capitalization, leading/trailing
 * spaces, repeated internal whitespace, or common state-name spacing variants.
 */
public final class LocationNormalizer {

    private static final Map<String, String> STATE_KEY_ALIASES = Map.ofEntries(
            Map.entry("tamilnadu", "tamil nadu"),
            Map.entry("uttarpradesh", "uttar pradesh"),
            Map.entry("madhyapradesh", "madhya pradesh"),
            Map.entry("andhrapradesh", "andhra pradesh"),
            Map.entry("westbengal", "west bengal"),
            Map.entry("himachalpradesh", "himachal pradesh"),
            Map.entry("arunachalpradesh", "arunachal pradesh"),
            Map.entry("jammu & kashmir", "jammu and kashmir"),
            Map.entry("j&k", "jammu and kashmir"),
            Map.entry("nct of delhi", "delhi"),
            Map.entry("new delhi", "delhi")
    );

    private static final Map<String, String> STATE_CANONICAL_NAMES = Map.ofEntries(
            Map.entry("tamil nadu", "Tamil Nadu"),
            Map.entry("uttar pradesh", "Uttar Pradesh"),
            Map.entry("madhya pradesh", "Madhya Pradesh"),
            Map.entry("andhra pradesh", "Andhra Pradesh"),
            Map.entry("west bengal", "West Bengal"),
            Map.entry("himachal pradesh", "Himachal Pradesh"),
            Map.entry("arunachal pradesh", "Arunachal Pradesh"),
            Map.entry("jammu and kashmir", "Jammu and Kashmir"),
            Map.entry("delhi", "Delhi")
    );

    private LocationNormalizer() {
    }

    /**
     * Collapses consecutive whitespace, trims ends, and lowercases using {@link Locale#ROOT}.
     */
    public static String normalizeKey(String value) {
        if (value == null) {
            return "";
        }
        String collapsed = value.trim().replaceAll("\\s+", " ");
        return collapsed.toLowerCase(Locale.ROOT);
    }

    /**
     * Strips all whitespace and non-alphanumeric punctuation for resilient alias/typo matching.
     */
    public static String compactKey(String value) {
        if (value == null) {
            return "";
        }
        String ascii = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT);
        return ascii.replaceAll("[^a-z0-9]", "");
    }

    /**
     * Normalizes a state name into a canonical lookup key, mapping known spacing variants.
     */
    public static String normalizeStateKey(String state) {
        String base = normalizeKey(state);
        if (base.isEmpty()) {
            return "unknown state";
        }
        return STATE_KEY_ALIASES.getOrDefault(base, base);
    }

    /**
     * Normalizes a district name into a canonical lookup key.
     */
    public static String normalizeDistrictKey(String district) {
        String base = normalizeKey(district);
        return base.isEmpty() ? "unknown district" : base;
    }

    /**
     * Returns a clean, canonical Title Case display string for a state name.
     */
    public static String canonicalStateName(String state) {
        String key = normalizeStateKey(state);
        if ("unknown state".equals(key)) {
            return "Unknown State";
        }
        String mapped = STATE_CANONICAL_NAMES.get(key);
        return mapped != null ? mapped : toTitleCase(key);
    }

    /**
     * Returns a clean, canonical Title Case display string for a district name.
     */
    public static String canonicalDistrictName(String district) {
        String key = normalizeDistrictKey(district);
        if ("unknown district".equals(key)) {
            return "Unknown District";
        }
        return toTitleCase(key);
    }

    /**
     * Converts a normalized lowercase string into Title Case using {@link Locale#ROOT}.
     */
    public static String toTitleCase(String normalized) {
        if (normalized == null || normalized.isBlank()) {
            return "";
        }
        String[] words = normalized.trim().replaceAll("\\s+", " ").split(" ");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            String w = words[i];
            if (w.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(w.charAt(0)));
            if (w.length() > 1) {
                sb.append(w.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return sb.toString();
    }
}
