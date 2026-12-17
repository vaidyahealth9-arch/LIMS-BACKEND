package com.halo.lims.service;

import com.halo.lims.dto.report.AnalyteResult;
import com.halo.lims.dto.report.InterpretationSummary;
import com.halo.lims.dto.report.InterpretationSummary.AnalyteNote;
import com.halo.lims.dto.report.InterpretationSummary.InterpretationItem;
import com.halo.lims.model.Observation;
import com.halo.lims.model.OrganizationAnalyteInterpretationRule;
import com.halo.lims.model.OrganizationTestAnalyteMapping;
import com.halo.lims.model.OrganizationTestInterpretationRule;
import com.halo.lims.model.ServiceRequestItem;
import com.halo.lims.model.ServiceRequestTestRemark;
import com.halo.lims.model.Test;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Helper for resolving custom-analyte test groups and building structured,
 * severity-coded clinical interpretation summaries.
 */
final class ReportInterpretationHelper {

    private static final ExpressionParser SPEL_PARSER = new SpelExpressionParser();

    private ReportInterpretationHelper() {}

    static Test resolveTestForObservation(Observation obs,
                                          List<ServiceRequestItem> items,
                                          List<OrganizationTestAnalyteMapping> orgMappings) {
        if (obs == null || obs.getAnalyte() == null) {
            return null;
        }
        if (obs.getAnalyte().getParentTest() != null) {
            return obs.getAnalyte().getParentTest();
        }
        if (items == null || items.isEmpty() || orgMappings == null || orgMappings.isEmpty()) {
            return null;
        }
        Integer analyteId = obs.getAnalyte().getId();
        Map<Integer, Test> orderedTests = new HashMap<>();
        for (ServiceRequestItem item : items) {
            if (item.getTest() != null && item.getTest().getId() != null) {
                orderedTests.put(item.getTest().getId(), item.getTest());
            }
        }
        for (OrganizationTestAnalyteMapping mapping : orgMappings) {
            if (mapping.getTestAnalyte() != null
                    && Objects.equals(mapping.getTestAnalyte().getId(), analyteId)
                    && mapping.getTest() != null
                    && orderedTests.containsKey(mapping.getTest().getId())) {
                return orderedTests.get(mapping.getTest().getId());
            }
        }
        return null;
    }

    static List<Observation> sortObservationsByMappingOrder(Test test,
                                                           List<Observation> obsList,
                                                           List<OrganizationTestAnalyteMapping> orgMappings) {
        if (test == null || orgMappings == null || orgMappings.isEmpty() || obsList.size() <= 1) {
            return obsList;
        }
        Map<Integer, Integer> orderMap = new HashMap<>();
        for (OrganizationTestAnalyteMapping m : orgMappings) {
            if (m.getTest() != null && Objects.equals(m.getTest().getId(), test.getId())
                    && m.getTestAnalyte() != null) {
                orderMap.put(m.getTestAnalyte().getId(), m.getDisplayOrder() != null ? m.getDisplayOrder() : 0);
            }
        }
        if (orderMap.isEmpty()) {
            return obsList;
        }
        return obsList.stream()
                .sorted(Comparator.comparingInt(obs -> obs.getAnalyte() != null
                        ? orderMap.getOrDefault(obs.getAnalyte().getId(), Integer.MAX_VALUE)
                        : Integer.MAX_VALUE))
                .toList();
    }

    static boolean matchesAnalyteRule(OrganizationAnalyteInterpretationRule rule, Observation obs) {
        String expr = rule.getConditionExpression();
        if (expr == null || expr.isBlank()) {
            return false;
        }
        String flagMatch = evaluateSimpleFlagTrigger(expr, List.of(obs));
        if (flagMatch != null) {
            return Boolean.parseBoolean(flagMatch);
        }
        try {
            StandardEvaluationContext context = new StandardEvaluationContext();
            context.setVariable("val", obs.getValueNumeric());
            context.setVariable("text", obs.getValueString());
            context.setVariable("status", obs.getInterpretationCode());
            context.setVariable("isAbnormal", isAbnormalCode(obs.getInterpretationCode()));
            Expression exp = SPEL_PARSER.parseExpression(expr);
            return Boolean.TRUE.equals(exp.getValue(context, Boolean.class));
        } catch (Exception e) {
            return false;
        }
    }

    static InterpretationSummary buildStructuredInterpretation(
            List<Observation> obsList,
            List<AnalyteResult> analyteResults,
            List<OrganizationTestInterpretationRule> testRules,
            ServiceRequestTestRemark manualRemark) {

        List<InterpretationItem> items = evaluateTestRules(obsList, testRules);
        List<AnalyteNote> analyteNotes = new ArrayList<>();

        for (AnalyteResult ar : analyteResults) {
            if (ar.getInterpretation() != null && !ar.getInterpretation().isBlank()) {
                analyteNotes.add(new AnalyteNote(
                        ar.getAnalyteName(), ar.getValue(), ar.getUnit(), ar.getStatus(), ar.getInterpretation()));
            } else if (ar.isAbnormal() && items.isEmpty()) {
                String rangeHint = ar.getReferenceRange() != null && !ar.getReferenceRange().isBlank()
                        && !"N/A".equalsIgnoreCase(ar.getReferenceRange())
                        ? "Outside configured reference range (" + ar.getReferenceRange() + ")."
                        : "Outside configured reference range.";
                analyteNotes.add(new AnalyteNote(
                        ar.getAnalyteName(), ar.getValue(), ar.getUnit(), ar.getStatus(), rangeHint));
            }
        }

        String remarkText = manualRemark != null ? manualRemark.getRemarkText() : null;
        String remarkAuthor = manualRemark != null ? manualRemark.getAuthorName() : null;

        String severity = computePanelSeverity(obsList, items);
        String severityLabel = switch (severity) {
            case "CRITICAL" -> "Critical Alert";
            case "BORDERLINE" -> "Attention Advised";
            default -> "Normal";
        };

        return new InterpretationSummary(severity, severityLabel, remarkText, remarkAuthor, items, analyteNotes);
    }

    private static List<InterpretationItem> evaluateTestRules(
            List<Observation> observations,
            List<OrganizationTestInterpretationRule> rules) {
        if (rules == null || rules.isEmpty()) {
            return List.of();
        }
        StandardEvaluationContext context = new StandardEvaluationContext();
        for (Observation obs : observations) {
            if (obs.getAnalyte() != null && obs.getAnalyte().getAnalyteName() != null) {
                String varName = obs.getAnalyte().getAnalyteName().replaceAll("[^a-zA-Z0-9]", "_").toLowerCase();
                if (!varName.isBlank()) {
                    context.setVariable(varName, obs.getValueNumeric());
                    context.setVariable(varName + "_status", obs.getInterpretationCode());
                }
            }
        }

        List<InterpretationItem> matched = new ArrayList<>();
        for (OrganizationTestInterpretationRule rule : rules) {
            String expr = rule.getConditionExpression();
            if (expr == null || expr.isBlank()) continue;

            boolean isMatch;
            String simpleFlag = evaluateSimpleFlagTrigger(expr, observations);
            if (simpleFlag != null) {
                isMatch = Boolean.parseBoolean(simpleFlag);
            } else {
                try {
                    Expression exp = SPEL_PARSER.parseExpression(expr);
                    isMatch = Boolean.TRUE.equals(exp.getValue(context, Boolean.class));
                } catch (Exception e) {
                    isMatch = false;
                }
            }
            if (!isMatch) continue;

            String title = nonBlankOrNull(rule.getClassification());
            String summary = nonBlankOrNull(rule.getAutoComment());
            if (title == null && summary == null) continue;

            List<String> reasons = parseReasons(rule.getClinicalContext());
            String nextSteps = nonBlankOrNull(rule.getReflexActionText());
            String itemSeverity = mapPriorityToSeverity(rule.getPriority());
            matched.add(new InterpretationItem(title, summary, reasons, nextSteps, itemSeverity));
        }
        return matched;
    }

    private static String evaluateSimpleFlagTrigger(String expr, List<Observation> observations) {
        String normalized = expr.trim().toUpperCase(Locale.ENGLISH);
        return switch (normalized) {
            case "ANY_ABNORMAL", "ABNORMAL", "ON_ABNORMAL" ->
                    String.valueOf(observations.stream().anyMatch(o -> isAbnormalCode(o.getInterpretationCode())));
            case "HIGH", "ON_HIGH" ->
                    String.valueOf(observations.stream().anyMatch(o -> isCodeIn(o.getInterpretationCode(), "H", "HH")));
            case "LOW", "ON_LOW" ->
                    String.valueOf(observations.stream().anyMatch(o -> isCodeIn(o.getInterpretationCode(), "L", "LL")));
            case "CRITICAL", "ON_CRITICAL" ->
                    String.valueOf(observations.stream().anyMatch(o -> isCodeIn(o.getInterpretationCode(), "HH", "LL")));
            case "NORMAL", "ALL_NORMAL", "ON_NORMAL" ->
                    String.valueOf(!observations.isEmpty() && observations.stream().noneMatch(o -> isAbnormalCode(o.getInterpretationCode())));
            default -> null;
        };
    }

    private static String computePanelSeverity(List<Observation> obsList, List<InterpretationItem> items) {
        boolean hasCriticalObs = obsList.stream()
                .anyMatch(o -> isCodeIn(o.getInterpretationCode(), "HH", "LL"));
        boolean hasCriticalRule = items.stream()
                .anyMatch(i -> "CRITICAL".equalsIgnoreCase(i.getSeverity()));
        if (hasCriticalObs || hasCriticalRule) {
            return "CRITICAL";
        }
        boolean hasAbnormalObs = obsList.stream()
                .anyMatch(o -> isAbnormalCode(o.getInterpretationCode()));
        boolean hasBorderlineRule = items.stream()
                .anyMatch(i -> "BORDERLINE".equalsIgnoreCase(i.getSeverity()));
        if (hasAbnormalObs || hasBorderlineRule) {
            return "BORDERLINE";
        }
        return "NORMAL";
    }

    private static String mapPriorityToSeverity(String priority) {
        if (priority == null) return "BORDERLINE";
        String p = priority.trim().toUpperCase(Locale.ENGLISH);
        if (p.contains("CRITICAL") || p.contains("STAT")) return "CRITICAL";
        if (p.contains("INFO") || p.contains("NORMAL")) return "NORMAL";
        return "BORDERLINE";
    }

    private static List<String> parseReasons(String clinicalContext) {
        if (clinicalContext == null || clinicalContext.isBlank()) {
            return List.of();
        }
        return Arrays.stream(clinicalContext.split("[|\\r\\n]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static boolean isAbnormalCode(String code) {
        if (code == null || code.isBlank()) return false;
        String c = code.trim().toUpperCase(Locale.ENGLISH);
        return !"N".equals(c) && !"NORMAL".equals(c);
    }

    private static boolean isCodeIn(String code, String... targets) {
        if (code == null) return false;
        String c = code.trim().toUpperCase(Locale.ENGLISH);
        for (String t : targets) {
            if (t.equals(c)) return true;
        }
        return false;
    }

    private static String nonBlankOrNull(String value) {
        return value != null && !value.isBlank() ? value.trim() : null;
    }
}
