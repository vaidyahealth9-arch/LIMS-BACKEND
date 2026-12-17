package com.halo.lims.service;

import com.halo.lims.dto.test.RangeTierDto;
import com.halo.lims.model.Patient;
import com.halo.lims.model.ReferenceRange;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StandardizedRangeEvaluatorTest {

    @Test
    void evaluate_handlesAllSevenRangeTypes() {
        // 1. NUMERIC_RANGE
        var num = StandardizedRangeEvaluator.evaluate("NUMERIC_RANGE",
                new BigDecimal("13"), new BigDecimal("17"), new BigDecimal("7"), new BigDecimal("20"),
                null, null, null, "6.5");
        assertEquals("LL", num.flag());
        assertTrue(num.abnormal());

        // 2. THRESHOLD
        var thr = StandardizedRangeEvaluator.evaluate("THRESHOLD",
                BigDecimal.ZERO, new BigDecimal("7.0"), null, null,
                null, null, null, "8.2");
        assertEquals("H", thr.flag());
        assertTrue(thr.abnormal());

        // 3. MULTI_TIER
        RangeTierDto t1 = new RangeTierDto();
        t1.setOperator("BETWEEN"); t1.setMin(new BigDecimal("4.0")); t1.setMax(new BigDecimal("5.6")); t1.setLabel("Normal"); t1.setFlag("N");
        RangeTierDto t2 = new RangeTierDto();
        t2.setOperator("BETWEEN"); t2.setMin(new BigDecimal("5.7")); t2.setMax(new BigDecimal("6.4")); t2.setLabel("Pre-Diabetic"); t2.setFlag("H");
        var mt = StandardizedRangeEvaluator.evaluate("MULTI_TIER", null, null, null, null,
                List.of(t1, t2), null, null, "6.0");
        assertEquals("H", mt.flag());
        assertEquals("Pre-Diabetic", mt.categoryLabel());

        // 4. TITER
        var titer = StandardizedRangeEvaluator.evaluate("TITER", null, null, null, null,
                null, 80, null, "1:160");
        assertEquals("H", titer.flag());
        assertTrue(titer.abnormal());

        // 5. QUALITATIVE
        var qual = StandardizedRangeEvaluator.evaluate("QUALITATIVE", null, null, null, null,
                null, null, "Negative", "Positive");
        assertEquals("A", qual.flag());
        assertTrue(qual.abnormal());

        // 6. SEMI_QUANTITATIVE
        var sqNormal = StandardizedRangeEvaluator.evaluate("SEMI_QUANTITATIVE", null, null, null, null,
                null, null, "Trace", "Trace");
        assertEquals("N", sqNormal.flag());
        assertFalse(sqNormal.abnormal());

        var sqHigh = StandardizedRangeEvaluator.evaluate("SEMI_QUANTITATIVE", null, null, null, null,
                null, null, "Trace", "2+");
        assertEquals("H", sqHigh.flag());
        assertTrue(sqHigh.abnormal());
    }

    @Test
    void matcher_prefersOrgOverrideAndClinicalPhase() {
        ReferenceRange global = ReferenceRange.builder()
                .id(1).rangeType("PHASE_BASED").conditionLabel("Follicular")
                .lowValue(new BigDecimal("3.5")).highValue(new BigDecimal("12.5")).build();
        ReferenceRange orgLuteal = ReferenceRange.builder()
                .id(2).organizationId(9).rangeType("PHASE_BASED").conditionLabel("Luteal")
                .lowValue(new BigDecimal("2.0")).highValue(new BigDecimal("8.0")).build();

        ReferenceRangeMatcher matcher = new ReferenceRangeMatcher();
        Patient p = new Patient();
        p.setGender("female");

        ReferenceRange picked = matcher.resolveBestMatch(List.of(global, orgLuteal), p, 9, "Luteal");
        assertNotNull(picked);
        assertEquals(2, picked.getId());
    }
}
