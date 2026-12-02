package com.halo.lims.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClinicalInterpretationEvaluatorTest {

    private final ClinicalInterpretationEvaluator evaluator = new ClinicalInterpretationEvaluator(null, null);

    @Test
    void evaluatesNumericBetweenFlagAndQualitativeExpressions() {
        assertTrue(evaluator.matches("> 6.5", 7.2, null, "H"));
        assertFalse(evaluator.matches("> 6.5", 6.1, null, "N"));
        assertTrue(evaluator.matches("BETWEEN 4.0 AND 5.6", 5.2, null, "N"));
        assertTrue(evaluator.matches("H", 7.2, null, "H"));
        assertTrue(evaluator.matches("CONTAINS reactive", null, "Weakly Reactive", "H"));
        assertFalse(evaluator.matches("== POSITIVE", null, "NEGATIVE", "N"));
    }
}
