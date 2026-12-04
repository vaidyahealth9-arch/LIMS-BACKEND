package com.halo.lims.audit;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Builds structured { field: { before, after } } change maps with automatic PII masking.
 */
public final class AuditDiffUtil {

    private AuditDiffUtil() {}

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Computes field-level diffs between two flat attribute maps.
     */
    public static Map<String, Object> diffMaps(Map<String, ?> before, Map<String, ?> after) {
        Builder builder = new Builder();
        if (before != null) {
            for (Map.Entry<String, ?> entry : before.entrySet()) {
                Object nextVal = after != null ? after.get(entry.getKey()) : null;
                builder.field(entry.getKey(), entry.getValue(), nextVal);
            }
        }
        if (after != null) {
            for (Map.Entry<String, ?> entry : after.entrySet()) {
                if (before == null || !before.containsKey(entry.getKey())) {
                    builder.field(entry.getKey(), null, entry.getValue());
                }
            }
        }
        return builder.build();
    }

    public static final class Builder {
        private final Map<String, Object> changes = new LinkedHashMap<>();

        public Builder field(String name, Object before, Object after) {
            if (name == null || Objects.equals(before, after)) {
                return this;
            }
            Map<String, Object> pair = new LinkedHashMap<>();
            pair.put("before", PiiMaskingPolicy.sanitizeValue(name, before));
            pair.put("after", PiiMaskingPolicy.sanitizeValue(name, after));
            changes.put(name, pair);
            return this;
        }

        public Map<String, Object> build() {
            return changes.isEmpty() ? null : changes;
        }
    }
}
