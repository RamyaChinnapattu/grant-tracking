package com.grantora.util;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Generates deterministic, readable, unique district codes in the format:
 * STATE_PREFIX-DISTRICT_PREFIX (e.g., KA-DAKS, KA-UDUP, KA-MYSU, KL-ERNA, MH-PUNE).
 */
public final class DistrictCodeGenerator {

    private DistrictCodeGenerator() {
    }

    public static String generateUniqueCode(
            String stateCode,
            String districtName,
            Predicate<String> alreadyExists) {

        String statePrefix = sanitizeAlphaNum(stateCode);
        if (statePrefix.isEmpty()) {
            throw new IllegalArgumentException("State code is required to generate district code.");
        }

        List<String> words = extractAlphaWords(districtName);
        String lettersOnly = String.join("", words);
        if (lettersOnly.isEmpty()) {
            lettersOnly = sanitizeAlphaNum(districtName);
        }
        if (lettersOnly.isEmpty()) {
            throw new IllegalArgumentException("District name must contain alphabetic characters.");
        }

        Set<String> candidatePrefixes = buildCandidatePrefixes(words, lettersOnly);
        for (String prefix : candidatePrefixes) {
            String fullCode = statePrefix + "-" + prefix;
            if (!alreadyExists.test(fullCode)) {
                return fullCode;
            }
        }

        String numericBase = lettersOnly.length() >= 3
                ? lettersOnly.substring(0, 3)
                : lettersOnly;
        for (int suffix = 2; suffix < 10000; suffix++) {
            String fullCode = statePrefix + "-" + numericBase + suffix;
            if (!alreadyExists.test(fullCode)) {
                return fullCode;
            }
        }

        throw new IllegalStateException(
                "Unable to generate a unique district code for " + statePrefix + " / " + districtName);
    }

    private static Set<String> buildCandidatePrefixes(List<String> words, String lettersOnly) {
        Set<String> candidates = new LinkedHashSet<>();

        // 1. Primary readable prefix: first 4 letters (e.g. DAKS, UDUP, MYSU, ERNA, PUNE)
        if (lettersOnly.length() <= 4) {
            candidates.add(lettersOnly);
        } else {
            candidates.add(lettersOnly.substring(0, 4));
        }

        // 2. Multi-word blends so "Bengaluru Urban" -> BENU / BEUR and "Bengaluru Rural" -> BENR / BERU
        if (words.size() >= 2) {
            String w0 = words.get(0);
            String w1 = words.get(1);

            if (w0.length() >= 3 && w1.length() >= 1) {
                candidates.add(w0.substring(0, 3) + w1.charAt(0));
            }
            if (w0.length() >= 2 && w1.length() >= 2) {
                candidates.add(w0.substring(0, 2) + w1.substring(0, 2));
            }
            if (w0.length() >= 1 && w1.length() >= 3) {
                candidates.add(w0.charAt(0) + w1.substring(0, 3));
            }
            if (words.size() >= 3) {
                String w2 = words.get(2);
                if (w0.length() >= 2 && w1.length() >= 1 && w2.length() >= 1) {
                    candidates.add(w0.substring(0, 2) + w1.charAt(0) + w2.charAt(0));
                }
                if (w0.length() >= 1 && w1.length() >= 1 && w2.length() >= 2) {
                    candidates.add("" + w0.charAt(0) + w1.charAt(0) + w2.substring(0, 2));
                }
                if (words.size() >= 4) {
                    candidates.add("" + w0.charAt(0) + w1.charAt(0) + w2.charAt(0) + words.get(3).charAt(0));
                }
            }
        }

        // 3. Readable 4-char combinations keeping leading characters intact (for same-prefix collisions)
        if (lettersOnly.length() > 4) {
            String lead3 = lettersOnly.substring(0, 3);
            for (int i = 4; i < lettersOnly.length(); i++) {
                candidates.add(lead3 + lettersOnly.charAt(i));
            }
            String lead2 = lettersOnly.substring(0, 2);
            for (int i = 2; i < lettersOnly.length(); i++) {
                for (int j = i + 1; j < lettersOnly.length(); j++) {
                    candidates.add(lead2 + lettersOnly.charAt(i) + lettersOnly.charAt(j));
                }
            }
        }

        return candidates;
    }

    private static List<String> extractAlphaWords(String raw) {
        if (raw == null) {
            return List.of();
        }
        String ascii = Normalizer.normalize(raw, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toUpperCase(Locale.ROOT);
        String[] parts = ascii.split("[^A-Z]+");
        List<String> words = new ArrayList<>();
        for (String part : parts) {
            if (!part.isEmpty()) {
                words.add(part);
            }
        }
        return words;
    }

    private static String sanitizeAlphaNum(String raw) {
        if (raw == null) {
            return "";
        }
        String ascii = Normalizer.normalize(raw, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toUpperCase(Locale.ROOT);
        return ascii.replaceAll("[^A-Z0-9]", "");
    }
}
