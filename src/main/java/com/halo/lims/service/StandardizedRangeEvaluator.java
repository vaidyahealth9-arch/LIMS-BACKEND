package com.halo.lims.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.halo.lims.dto.test.RangeTierDto;
import com.halo.lims.model.ReferenceRange;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic evaluator for all 7 standardized {@link ReferenceRange} types:
 * NUMERIC_RANGE, THRESHOLD, MULTI_TIER, PHASE_BASED, TITER, QUALITATIVE, SEMI_QUANTITATIVE.
 */
public final class StandardizedRangeEvaluator {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern TITER_PATTERN = Pattern.compile("1\\s*:\\s*(\\d+)");
    private static final List<String> DEFAULT_SEMI_QUANT_GRADES =
            List.of("Negative", "Trace", "1+", "2+", "3+", "4+");

    public record EvaluationResult(
            String flag,
            String categoryLabel,
            boolean abnormal,
            BigDecimal scaleLow,
            BigDecimal scaleHigh,
            RangeTierDto matchedTier
    ) {}

    private StandardizedRangeEvaluator() {}

    public static List<RangeTierDto> parseTiers(String tiersJson) {
        if (tiersJson == null || tiersJson.isBlank()) {
            return List.of();
        }
        try {
            return MAPPER.readValue(tiersJson, new TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    public static String serializeTiers(List<RangeTierDto> tiers) {
        if (tiers == null || tiers.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(tiers);
        } catch (Exception e) {
            return null;
        }
    }

    public static EvaluationResult evaluate(
            String rangeType,
            BigDecimal lowValue,
            BigDecimal highValue,
            BigDecimal criticalLow,
            BigDecimal criticalHigh,
            List<RangeTierDto> tiers,
            Integer titerThreshold,
            String expectedText,
            String sampleValue) {

        String type = (rangeType == null || rangeType.isBlank())
                ? "NUMERIC_RANGE"
                : rangeType.trim().toUpperCase(Locale.ENGLISH);

        return switch (type) {
            case "MULTI_TIER" -> evaluateMultiTier(tiers, lowValue, highValue, sampleValue);
            case "TITER" -> evaluateTiter(titerThreshold, sampleValue);
            case "QUALITATIVE" -> evaluateQualitative(expectedText, sampleValue);
            case "SEMI_QUANTITATIVE" -> evaluateSemiQuantitative(tiers, expectedText, sampleValue);
            case "THRESHOLD", "PHASE_BASED", "NUMERIC_RANGE" ->
                    evaluateNumeric(lowValue, highValue, criticalLow, criticalHigh, sampleValue);
            default -> evaluateNumeric(lowValue, highValue, criticalLow, criticalHigh, sampleValue);
        };
    }

    public static EvaluationResult evaluate(ReferenceRange rr, String sampleValue) {
        return evaluate(
                rr.getRangeType(),
                rr.getLowValue(),
                rr.getHighValue(),
                rr.getCriticalLow(),
                rr.getCriticalHigh(),
                parseTiers(rr.getTiersJson()),
                rr.getTiterThreshold(),
                rr.getExpectedText(),
                sampleValue
        );
    }

    private static EvaluationResult evaluateNumeric(
            BigDecimal low, BigDecimal high, BigDecimal critLow, BigDecimal critHigh, String sampleValue) {
        BigDecimal val = parseDecimal(sampleValue);
        if (val == null) {
            return new EvaluationResult("N", "Normal", false, low, high, null);
        }
        if (critLow != null && val.compareTo(critLow) < 0) {
            return new EvaluationResult("LL", "Critically Low", true, low, high, null);
        }
        if (critHigh != null && val.compareTo(critHigh) > 0) {
            return new EvaluationResult("HH", "Critically High", true, low, high, null);
        }
        if (low != null && val.compareTo(low) < 0) {
            return new EvaluationResult("L", "Low", true, low, high, null);
        }
        if (high != null && val.compareTo(high) > 0) {
            return new EvaluationResult("H", "High", true, low, high, null);
        }
        return new EvaluationResult("N", "Normal", false, low, high, null);
    }

    private static EvaluationResult evaluateMultiTier(
            List<RangeTierDto> tiers, BigDecimal fallbackLow, BigDecimal fallbackHigh, String sampleValue) {
        BigDecimal val = parseDecimal(sampleValue);
        BigDecimal normalLow = fallbackLow;
        BigDecimal normalHigh = fallbackHigh;

        if (tiers != null) {
            for (RangeTierDto t : tiers) {
                if ("N".equalsIgnoreCase(t.getFlag()) && normalLow == null && normalHigh == null) {
                    normalLow = t.getMin() != null ? t.getMin() : BigDecimal.ZERO;
                    normalHigh = t.getMax();
                }
            }
            if (val != null) {
                for (RangeTierDto t : tiers) {
                    if (matchesTier(t, val)) {
                        String flag = t.getFlag() != null && !t.getFlag().isBlank() ? t.getFlag().toUpperCase(Locale.ENGLISH) : "N";
                        boolean abnormal = !"N".equals(flag);
                        String label = t.getLabel() != null && !t.getLabel().isBlank() ? t.getLabel() : (abnormal ? "Abnormal" : "Normal");
                        return new EvaluationResult(flag, label, abnormal, normalLow, normalHigh, t);
                    }
                }
            }
        }
        return evaluateNumeric(normalLow, normalHigh, null, null, sampleValue);
    }

    private static boolean matchesTier(RangeTierDto tier, BigDecimal val) {
        String op = tier.getOperator() != null ? tier.getOperator().toUpperCase(Locale.ENGLISH) : "BETWEEN";
        BigDecimal min = tier.getMin();
        BigDecimal max = tier.getMax();
        return switch (op) {
            case "LT" -> max != null && val.compareTo(max) < 0;
            case "LTE" -> max != null && val.compareTo(max) <= 0;
            case "GT" -> min != null && val.compareTo(min) > 0;
            case "GTE" -> min != null && val.compareTo(min) >= 0;
            case "EQ" -> min != null && val.compareTo(min) == 0;
            default -> (min == null || val.compareTo(min) >= 0) && (max == null || val.compareTo(max) <= 0);
        };
    }

    private static EvaluationResult evaluateTiter(Integer threshold, String sampleValue) {
        if (sampleValue == null || sampleValue.isBlank() || threshold == null) {
            return new EvaluationResult("N", "Non-Significant", false, null, null, null);
        }
        Matcher m = TITER_PATTERN.matcher(sampleValue.trim());
        if (m.find()) {
            int denom = Integer.parseInt(m.group(1));
            boolean abnormal = denom >= threshold;
            return new EvaluationResult(abnormal ? "H" : "N", abnormal ? "Significant" : "Non-Significant", abnormal, null, null, null);
        }
        return new EvaluationResult("N", "Non-Significant", false, null, null, null);
    }

    private static EvaluationResult evaluateQualitative(String expectedText, String sampleValue) {
        if (sampleValue == null || sampleValue.isBlank() || expectedText == null || expectedText.isBlank()) {
            return new EvaluationResult("N", "Normal", false, null, null, null);
        }
        boolean matches = sampleValue.trim().equalsIgnoreCase(expectedText.trim());
        return new EvaluationResult(matches ? "N" : "A", matches ? expectedText.trim() : sampleValue.trim(), !matches, null, null, null);
    }

    private static EvaluationResult evaluateSemiQuantitative(
            List<RangeTierDto> tiers, String maxNormalGrade, String sampleValue) {
        if (sampleValue == null || sampleValue.isBlank()) {
            return new EvaluationResult("N", "Normal", false, null, null, null);
        }
        List<String> grades = (tiers != null && !tiers.isEmpty())
                ? tiers.stream().map(RangeTierDto::getLabel).filter(l -> l != null && !l.isBlank()).toList()
                : DEFAULT_SEMI_QUANT_GRADES;

        String cleanSample = sampleValue.trim();
        String cutoff = (maxNormalGrade != null && !maxNormalGrade.isBlank()) ? maxNormalGrade.trim() : "Negative";

        int sampleIdx = indexOfIgnoreCase(grades, cleanSample);
        int cutoffIdx = indexOfIgnoreCase(grades, cutoff);

        if (sampleIdx >= 0 && cutoffIdx >= 0) {
            boolean abnormal = sampleIdx > cutoffIdx;
            return new EvaluationResult(abnormal ? "H" : "N", cleanSample, abnormal, null, null, null);
        }
        return evaluateQualitative(cutoff, cleanSample);
    }

    private static int indexOfIgnoreCase(List<String> list, String target) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).equalsIgnoreCase(target)) {
                return i;
            }
        }
        return -1;
    }

    private static BigDecimal parseDecimal(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return new BigDecimal(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
