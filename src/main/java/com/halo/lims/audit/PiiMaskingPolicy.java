package com.halo.lims.audit;

import java.util.Locale;
import java.util.Set;

/**
 * Masks sensitive PII and secret fields before persisting them into audit JSONB diffs.
 */
public final class PiiMaskingPolicy {

    private static final Set<String> REDACTED_KEYS = Set.of(
            "password", "secret", "token", "apikey", "api_key", "accesstoken", "refreshtoken"
    );

    private static final Set<String> MASKED_PII_KEYS = Set.of(
            "phone", "mobile", "phonenumber", "phone_number", "mobilenumber", "mobile_number",
            "email", "aadhaar", "aadhaarnumber", "aadhaar_number", "abha", "abhaaddress",
            "abha_address", "abhanumber", "abha_number", "address", "street", "line"
    );

    private PiiMaskingPolicy() {}

    public static Object sanitizeValue(String fieldName, Object value) {
        if (value == null || fieldName == null) {
            return value;
        }
        String normalized = fieldName.toLowerCase(Locale.ROOT).trim();
        if (REDACTED_KEYS.stream().anyMatch(normalized::contains)) {
            return "[REDACTED]";
        }
        if (MASKED_PII_KEYS.stream().anyMatch(normalized::contains)) {
            return maskString(String.valueOf(value), normalized);
        }
        return value;
    }

    private static String maskString(String raw, String normalizedKey) {
        if (raw.isBlank()) {
            return raw;
        }
        if (normalizedKey.contains("email") && raw.contains("@")) {
            int atIdx = raw.indexOf('@');
            String prefix = atIdx > 1 ? raw.substring(0, 1) + "***" : "***";
            return prefix + raw.substring(atIdx);
        }
        if (normalizedKey.contains("address") || normalizedKey.contains("street")) {
            return "[MASKED_ADDRESS]";
        }
        int len = raw.length();
        if (len <= 4) {
            return "****";
        }
        return "*".repeat(len - 4) + raw.substring(len - 4);
    }
}
