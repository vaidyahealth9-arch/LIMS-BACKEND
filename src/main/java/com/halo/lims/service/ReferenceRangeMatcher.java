package com.halo.lims.service;

import com.halo.lims.model.Patient;
import com.halo.lims.model.ReferenceRange;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Resolves the most clinically specific ReferenceRange for a patient's age (days/years) and gender.
 */
@Component
public class ReferenceRangeMatcher {

    public ReferenceRange resolveBestMatch(List<ReferenceRange> ranges, Patient patient) {
        return resolveBestMatch(ranges, patient, null, null);
    }

    public ReferenceRange resolveBestMatch(List<ReferenceRange> ranges, Patient patient,
                                           Integer organizationId, String clinicalPhase) {
        if (ranges == null || ranges.isEmpty()) {
            return null;
        }
        List<ReferenceRange> scoped = filterByOrganizationScope(ranges, organizationId);
        if (clinicalPhase != null && !clinicalPhase.isBlank()) {
            List<ReferenceRange> phaseMatched = scoped.stream()
                    .filter(r -> r.getConditionLabel() != null
                            && r.getConditionLabel().trim().equalsIgnoreCase(clinicalPhase.trim()))
                    .toList();
            if (!phaseMatched.isEmpty()) {
                scoped = phaseMatched;
            }
        }
        if (scoped.size() == 1 || patient == null) {
            return scoped.get(0);
        }

        String patientGender = normalizeGender(patient.getGender());
        Long patientAgeDays = computeAgeDays(patient.getDateOfBirth());

        return scoped.stream()
                .filter(range -> matchesGender(range.getGender(), patientGender))
                .filter(range -> matchesAgeDays(range, patientAgeDays))
                .max(Comparator.comparingInt((ReferenceRange r) -> specificityScore(r, patientGender, patientAgeDays))
                        .thenComparingLong(r -> -ageSpanDays(r)))
                .orElse(scoped.get(0));
    }

    private List<ReferenceRange> filterByOrganizationScope(List<ReferenceRange> ranges, Integer organizationId) {
        if (organizationId != null) {
            List<ReferenceRange> orgRanges = ranges.stream()
                    .filter(r -> organizationId.equals(r.getOrganizationId()))
                    .toList();
            if (!orgRanges.isEmpty()) {
                return orgRanges;
            }
        }
        List<ReferenceRange> globalRanges = ranges.stream()
                .filter(r -> r.getOrganizationId() == null)
                .toList();
        return globalRanges.isEmpty() ? ranges : globalRanges;
    }

    private boolean matchesGender(String rangeGender, String patientGender) {
        String normalizedRange = normalizeGender(rangeGender);
        if (normalizedRange == null || normalizedRange.equals("all") || normalizedRange.equals("any")) {
            return true;
        }
        if (patientGender == null) {
            return true;
        }
        return normalizedRange.equals(patientGender);
    }

    private boolean matchesAgeDays(ReferenceRange range, Long patientAgeDays) {
        Integer minDays = effectiveMinDays(range);
        Integer maxDays = effectiveMaxDays(range);
        if (patientAgeDays == null) {
            return minDays == null && maxDays == null;
        }
        if (minDays != null && patientAgeDays < minDays) {
            return false;
        }
        if (maxDays != null && patientAgeDays > maxDays) {
            return false;
        }
        return true;
    }

    private Integer effectiveMinDays(ReferenceRange range) {
        if (range.getMinAgeDays() != null) return range.getMinAgeDays();
        if (range.getMinAgeYears() != null) return range.getMinAgeYears() * 365;
        return null;
    }

    private Integer effectiveMaxDays(ReferenceRange range) {
        if (range.getMaxAgeDays() != null) return range.getMaxAgeDays();
        if (range.getMaxAgeYears() != null) return range.getMaxAgeYears() * 365 + 364;
        return null;
    }

    private int specificityScore(ReferenceRange range, String patientGender, Long patientAgeDays) {
        int score = 0;
        String normalizedRange = normalizeGender(range.getGender());
        if (normalizedRange != null && !normalizedRange.equals("all") && !normalizedRange.equals("any")
                && normalizedRange.equals(patientGender)) {
            score += 10;
        }
        Integer minDays = effectiveMinDays(range);
        Integer maxDays = effectiveMaxDays(range);
        if (patientAgeDays != null && (minDays != null || maxDays != null)) {
            score += 5;
            if (minDays != null && maxDays != null) score += 3;
            if (range.getMinAgeDays() != null || range.getMaxAgeDays() != null) score += 2;
        }
        return score;
    }

    private long ageSpanDays(ReferenceRange range) {
        long min = effectiveMinDays(range) != null ? effectiveMinDays(range) : 0L;
        long max = effectiveMaxDays(range) != null ? effectiveMaxDays(range) : 150L * 365L;
        return Math.max(0L, max - min);
    }

    private String normalizeGender(String gender) {
        if (gender == null || gender.isBlank()) {
            return null;
        }
        String lower = gender.trim().toLowerCase(Locale.ROOT);
        if (lower.equals("m")) return "male";
        if (lower.equals("f")) return "female";
        return lower;
    }

    private Long computeAgeDays(LocalDate dob) {
        if (dob == null) {
            return null;
        }
        LocalDate today = LocalDate.now();
        if (dob.isAfter(today)) {
            return 0L;
        }
        return ChronoUnit.DAYS.between(dob, today);
    }
}
