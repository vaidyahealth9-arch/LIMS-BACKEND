package com.halo.lims.service;

import com.halo.lims.model.Observation;
import com.halo.lims.model.OrganizationAnalyteInterpretationRule;
import com.halo.lims.model.TestAnalyte;
import com.halo.lims.model.TestInterpretationRule;
import com.halo.lims.repository.OrganizationAnalyteInterpretationRuleRepository;
import com.halo.lims.repository.TestInterpretationRuleRepository;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Evaluates organization-specific (with global fallback) analyte interpretation rules
 * against an Observation's numeric/string value and interpretation flag.
 */
@Component
public class ClinicalInterpretationEvaluator {

    private static final Pattern NUMERIC_EXPR = Pattern.compile(
            "^(?:value|result)?\\s*(>=|<=|>|<|==|=|!=)\\s*(-?\\d+(?:\\.\\d+)?)$",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern BETWEEN_EXPR = Pattern.compile(
            "^(?:value|result)?\\s*(?:between\\s+)?(-?\\d+(?:\\.\\d+)?)\\s*(?:and|to|-)\\s*(-?\\d+(?:\\.\\d+)?)$",
            Pattern.CASE_INSENSITIVE
    );

    private final OrganizationAnalyteInterpretationRuleRepository orgRuleRepository;
    private final TestInterpretationRuleRepository globalRuleRepository;

    public ClinicalInterpretationEvaluator(
            OrganizationAnalyteInterpretationRuleRepository orgRuleRepository,
            TestInterpretationRuleRepository globalRuleRepository) {
        this.orgRuleRepository = orgRuleRepository;
        this.globalRuleRepository = globalRuleRepository;
    }

    public Optional<String> evaluateAutoComment(Observation obs, Double numericValue, String textValue) {
        if (obs == null || obs.getAnalyte() == null) {
            return Optional.empty();
        }
        TestAnalyte analyte = obs.getAnalyte();
        Integer orgId = null;
        if (obs.getPatient() != null && obs.getPatient().getOrganization() != null) {
            orgId = obs.getPatient().getOrganization().getId();
        } else if (obs.getServiceRequest() != null && obs.getServiceRequest().getPatient() != null
                && obs.getServiceRequest().getPatient().getOrganization() != null) {
            orgId = obs.getServiceRequest().getPatient().getOrganization().getId();
        }

        if (orgId != null && orgRuleRepository != null) {
            List<OrganizationAnalyteInterpretationRule> orgRules =
                    orgRuleRepository.findByAnalyteIdAndOrganizationId(analyte.getId(), orgId);
            if (orgRules != null && !orgRules.isEmpty()) {
                return orgRules.stream()
                        .sorted(Comparator.comparingInt((OrganizationAnalyteInterpretationRule r) -> priorityRank(r.getPriority())).reversed())
                        .filter(r -> matches(r.getConditionExpression(), numericValue, textValue, obs.getInterpretationCode()))
                        .findFirst()
                        .map(r -> formatComment(r.getClassification(), r.getAutoComment(), r.getReflexActionText()));
            }
        }

        if (globalRuleRepository != null) {
            List<TestInterpretationRule> globalRules = globalRuleRepository.findByAnalyte(analyte);
            if (globalRules != null && !globalRules.isEmpty()) {
                return globalRules.stream()
                        .sorted(Comparator.comparingInt((TestInterpretationRule r) -> priorityRank(r.getPriority())).reversed())
                        .filter(r -> matches(r.getConditionExpression(), numericValue, textValue, obs.getInterpretationCode()))
                        .findFirst()
                        .map(r -> formatComment(r.getClassification(), r.getAutoComment(), r.getReflexActionText()));
            }
        }

        return Optional.empty();
    }

    boolean matches(String expression, Double numericValue, String textValue, String interpretationCode) {
        if (expression == null || expression.isBlank()) {
            return false;
        }
        String expr = expression.trim();

        // 1. Flag match (e.g., "H", "L", "N", "HH", "LL", "flag == H")
        String normalizedFlag = expr.replaceFirst("(?i)^flag\\s*(?:==|=)\\s*", "").trim().toUpperCase(Locale.ROOT);
        if (interpretationCode != null && (normalizedFlag.equals("H") || normalizedFlag.equals("L")
                || normalizedFlag.equals("N") || normalizedFlag.equals("HH") || normalizedFlag.equals("LL"))) {
            return normalizedFlag.equals(interpretationCode.trim().toUpperCase(Locale.ROOT));
        }

        // 2. Numeric comparison
        if (numericValue != null) {
            Matcher numMatcher = NUMERIC_EXPR.matcher(expr);
            if (numMatcher.matches()) {
                String op = numMatcher.group(1);
                double target = Double.parseDouble(numMatcher.group(2));
                return switch (op) {
                    case ">" -> numericValue > target;
                    case ">=" -> numericValue >= target;
                    case "<" -> numericValue < target;
                    case "<=" -> numericValue <= target;
                    case "=", "==" -> Double.compare(numericValue, target) == 0;
                    case "!=" -> Double.compare(numericValue, target) != 0;
                    default -> false;
                };
            }

            Matcher betweenMatcher = BETWEEN_EXPR.matcher(expr);
            if (betweenMatcher.matches()) {
                double low = Double.parseDouble(betweenMatcher.group(1));
                double high = Double.parseDouble(betweenMatcher.group(2));
                return numericValue >= Math.min(low, high) && numericValue <= Math.max(low, high);
            }
        }

        // 3. Qualitative text match
        if (textValue != null && !textValue.isBlank()) {
            String cleanText = textValue.trim().toLowerCase(Locale.ROOT);
            String upperExpr = expr.toUpperCase(Locale.ROOT);
            if (upperExpr.startsWith("CONTAINS ")) {
                return cleanText.contains(expr.substring(9).trim().toLowerCase(Locale.ROOT));
            }
            String cleanTarget = expr.replaceFirst("(?i)^(?:==|=)\\s*", "").trim().toLowerCase(Locale.ROOT);
            return cleanText.equals(cleanTarget);
        }

        return false;
    }

    private String formatComment(String classification, String autoComment, String reflexActionText) {
        StringBuilder sb = new StringBuilder();
        if (classification != null && !classification.isBlank()) {
            sb.append("[").append(classification.trim()).append("] ");
        }
        if (autoComment != null && !autoComment.isBlank()) {
            sb.append(autoComment.trim());
        }
        if (reflexActionText != null && !reflexActionText.isBlank()) {
            if (!sb.isEmpty()) sb.append(" ");
            sb.append("Reflex: ").append(reflexActionText.trim());
        }
        String result = sb.toString().trim();
        return result.isEmpty() ? null : result;
    }

    private int priorityRank(String priority) {
        if (priority == null) return 0;
        return switch (priority.trim().toUpperCase(Locale.ROOT)) {
            case "CRITICAL" -> 5;
            case "STAT" -> 4;
            case "PRIORITY" -> 3;
            case "ROUTINE" -> 2;
            case "INFO" -> 1;
            default -> 0;
        };
    }
}
