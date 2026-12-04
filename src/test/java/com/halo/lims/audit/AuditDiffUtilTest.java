package com.halo.lims.audit;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AuditDiffUtilTest {

    @Test
    @SuppressWarnings("unchecked")
    void diffMapsMasksPiiAndSecretsAndSkipsUnchangedFields() {
        Map<String, Object> before = Map.of(
                "status", "PRELIMINARY",
                "phone", "9876543210",
                "email", "ramesh@example.com",
                "password", "oldSecret",
                "unchanged", "same"
        );
        Map<String, Object> after = Map.of(
                "status", "FINAL",
                "phone", "9123456789",
                "email", "ramesh.k@example.com",
                "password", "newSecret",
                "unchanged", "same"
        );

        Map<String, Object> diff = AuditDiffUtil.diffMaps(before, after);
        assertNotNull(diff);
        assertFalse(diff.containsKey("unchanged"));

        Map<String, Object> statusDiff = (Map<String, Object>) diff.get("status");
        assertEquals("PRELIMINARY", statusDiff.get("before"));
        assertEquals("FINAL", statusDiff.get("after"));

        Map<String, Object> phoneDiff = (Map<String, Object>) diff.get("phone");
        assertEquals("******3210", phoneDiff.get("before"));
        assertEquals("******6789", phoneDiff.get("after"));

        Map<String, Object> emailDiff = (Map<String, Object>) diff.get("email");
        assertEquals("r***@example.com", emailDiff.get("before"));
        assertEquals("r***@example.com", emailDiff.get("after"));

        Map<String, Object> passwordDiff = (Map<String, Object>) diff.get("password");
        assertEquals("[REDACTED]", passwordDiff.get("before"));
        assertEquals("[REDACTED]", passwordDiff.get("after"));
    }
}
