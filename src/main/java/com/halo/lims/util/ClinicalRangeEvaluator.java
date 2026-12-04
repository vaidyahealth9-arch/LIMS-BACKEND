package com.halo.lims.util;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared clinical text-range demographic matching and interpretation code mapping.
 */
public final class ClinicalRangeEvaluator {

    private static final Pattern AGE_RANGE_PATTERN = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*([a-zA-Z]*)\\s*(?:-|–|—|to)\\s*(\\d+(?:\\.\\d+)?)\\s*\\b(d|w|m|y|yr|year|month|day|week)s?\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern AGE_LESS_PATTERN = Pattern.compile(
            "(?:<|≤|<=|under|less\\s+than)\\s*(\\d+(?:\\.\\d+)?)\\s*\\b(d|w|m|y|yr|year|month|day|week)s?\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern AGE_GREATER_PATTERN = Pattern.compile(
            "(?:>|≥|>=|over|above|greater\\s+than)\\s*(\\d+(?:\\.\\d+)?)\\s*\\b(d|w|m|y|yr|year|month|day|week)s?\\b",
            Pattern.CASE_INSENSITIVE
    );

    private ClinicalRangeEvaluator() {
    }

    public static boolean matchesGenderText(String text, String patientGender) {
        if (patientGender == null || text == null) {
            return true;
        }
        String clean = text.toLowerCase();
        boolean mentionsMale = clean.matches(".*\\b(m|male|males|men|man)\\b.*");
        boolean mentionsFemale = clean.matches(".*\\b(f|female|females|women|woman)\\b.*");

        if ("male".equalsIgnoreCase(patientGender)) {
            if (mentionsFemale && !mentionsMale) return false;
            if (mentionsMale && !mentionsFemale) return true;
        } else if ("female".equalsIgnoreCase(patientGender)) {
            if (mentionsMale && !mentionsFemale) return false;
            if (mentionsFemale && !mentionsMale) return true;
        }
        return true;
    }

    public static boolean matchesAgeText(String text, LocalDate dob) {
        if (dob == null || text == null) {
            return true;
        }
        long ageDays = ChronoUnit.DAYS.between(dob, LocalDate.now());
        String clean = text.toLowerCase().trim();

        Matcher mRange = AGE_RANGE_PATTERN.matcher(clean);
        if (mRange.find()) {
            double val1 = Double.parseDouble(mRange.group(1));
            String unit1 = mRange.group(2).trim();
            double val2 = Double.parseDouble(mRange.group(3));
            String unit2 = mRange.group(4).trim();
            if (unit1.isEmpty()) unit1 = unit2;
            return ageDays >= convertToDays(val1, unit1) && ageDays <= convertToDays(val2, unit2);
        }

        Matcher mLess = AGE_LESS_PATTERN.matcher(clean);
        if (mLess.find()) {
            return ageDays < convertToDays(Double.parseDouble(mLess.group(1)), mLess.group(2));
        }

        Matcher mGreater = AGE_GREATER_PATTERN.matcher(clean);
        if (mGreater.find()) {
            return ageDays > convertToDays(Double.parseDouble(mGreater.group(1)), mGreater.group(2));
        }

        return true;
    }

    public static boolean matchesAgeYears(String text, int ageYears) {
        if (ageYears < 0 || text == null) {
            return true;
        }
        String clean = text.toLowerCase();

        Matcher mUnder = Pattern.compile("(?:<|≤|<=|under|less\\s+than)\\s*([0-9]+)\\s*(?:yr|year|age)").matcher(clean);
        if (mUnder.find()) {
            return ageYears < Integer.parseInt(mUnder.group(1));
        }

        Matcher mOver = Pattern.compile("(?:>|≥|>=|over|above|greater\\s+than)\\s*([0-9]+)\\s*(?:yr|year|age)").matcher(clean);
        if (mOver.find()) {
            return ageYears > Integer.parseInt(mOver.group(1));
        }

        return true;
    }

    public static double convertToDays(double value, String unit) {
        if (unit == null || unit.isEmpty()) {
            return value * 365.25;
        }
        String u = unit.toLowerCase().trim();
        if (u.startsWith("d")) return value;
        if (u.startsWith("w")) return value * 7.0;
        if (u.startsWith("m")) return value * 30.4375;
        return value * 365.25;
    }

    public static String mapLabelToInterpretationCode(String label) {
        if (label == null) return "N";
        String clean = label.trim().toLowerCase();

        if (clean.contains("normal") || clean.contains("negative") || clean.contains("absent") ||
            clean.contains("non-reactive") || clean.contains("non reactive") || clean.contains("nil") ||
            clean.contains("sufficiency") || clean.contains("sufficient") || clean.contains("desirable") ||
            clean.contains("optimal") || clean.contains("non-diabetic") || clean.contains("non-smokers") ||
            clean.contains("control") || clean.contains("clear")) {
            return "N";
        }

        if (clean.contains("deficiency") || clean.contains("insufficiency") || clean.contains("low") ||
            clean.contains("decreased") || clean.contains("below")) {
            return "L";
        }

        if (clean.contains("positive") || clean.contains("reactive") || clean.contains("present") ||
            clean.contains("abnormal") || clean.contains("toxicity") || clean.contains("high") ||
            clean.contains("significant") || clean.contains("diabetic") || clean.contains("diabetes") ||
            clean.contains("smokers") || clean.contains("elevated") || clean.contains("above") ||
            clean.contains("indeterminate") || clean.contains("equivocal") || clean.contains("borderline") ||
            clean.contains("impaired") || clean.contains("pre-diabetic") || clean.contains("very high")) {
            return "H";
        }

        return "N";
    }
}
