package com.halo.lims.util;

import java.util.Locale;
import java.util.function.Predicate;

/**
 * Generates system-managed, human-readable unique codes from entity names
 * using the pattern: PREFIX-SLUG-001 (e.g., TST-COMP-001, ANL-HEMO-001, PKG-EXEC-001).
 */
public final class CodeGenerator {

    private CodeGenerator() {
    }

    public static String generateUniqueCode(String prefix, String name, Predicate<String> existsChecker) {
        String cleanPrefix = (prefix == null || prefix.isBlank())
                ? "ID"
                : prefix.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);

        String slug = extractSlug(name);
        int seq = 1;
        while (true) {
            String candidate = String.format("%s-%s-%03d", cleanPrefix, slug, seq);
            if (!existsChecker.test(candidate)) {
                return candidate;
            }
            seq++;
        }
    }

    private static String extractSlug(String name) {
        if (name == null) {
            return "ITEM";
        }
        String alnum = name.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        if (alnum.isEmpty()) {
            return "ITEM";
        }
        return alnum.length() > 4 ? alnum.substring(0, 4) : alnum;
    }
}
