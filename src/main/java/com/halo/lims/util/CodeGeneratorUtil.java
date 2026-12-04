package com.halo.lims.util;

import java.util.UUID;

/**
 * Shared short-code generator for domain identifiers (e.g. MAN-, SR-, SP-, PRAC-).
 */
public final class CodeGeneratorUtil {

    private CodeGeneratorUtil() {
    }

    public static String shortCode(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }
}
