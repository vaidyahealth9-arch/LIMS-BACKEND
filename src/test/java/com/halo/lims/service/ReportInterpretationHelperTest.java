package com.halo.lims.service;

import com.halo.lims.dto.report.AnalyteResult;
import com.halo.lims.dto.report.InterpretationSummary;
import com.halo.lims.model.Observation;
import com.halo.lims.model.OrganizationTestAnalyteMapping;
import com.halo.lims.model.OrganizationTestInterpretationRule;
import com.halo.lims.model.ServiceRequestItem;
import com.halo.lims.model.ServiceRequestTestRemark;
import com.halo.lims.model.TestAnalyte;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReportInterpretationHelperTest {

    @Test
    void resolveTestForObservation_resolvesCustomAnalyteWithoutParentTestViaMapping() {
        com.halo.lims.model.Test customTest = new com.halo.lims.model.Test();
        customTest.setId(901);
        customTest.setTestName("Vitamin & Bone Panel");

        TestAnalyte customAnalyte = new TestAnalyte();
        customAnalyte.setId(5001);
        customAnalyte.setAnalyteName("Vitamin D (25-OH)");
        customAnalyte.setParentTest(null);

        Observation obs = new Observation();
        obs.setAnalyte(customAnalyte);

        ServiceRequestItem srItem = new ServiceRequestItem();
        srItem.setTest(customTest);

        OrganizationTestAnalyteMapping mapping = new OrganizationTestAnalyteMapping();
        mapping.setTest(customTest);
        mapping.setTestAnalyte(customAnalyte);
        mapping.setDisplayOrder(1);

        com.halo.lims.model.Test resolved = ReportInterpretationHelper.resolveTestForObservation(
                obs, List.of(srItem), List.of(mapping));

        assertNotNull(resolved);
        assertEquals(901, resolved.getId());
    }

    @Test
    void buildStructuredInterpretation_evaluatesNoCodeFlagRuleAndRemarkWithSeverity() {
        TestAnalyte vitD = new TestAnalyte();
        vitD.setId(5001);
        vitD.setAnalyteName("Vitamin D (25-OH)");

        Observation obs = new Observation();
        obs.setAnalyte(vitD);
        obs.setValueNumeric(new BigDecimal("14.2"));
        obs.setInterpretationCode("L");

        AnalyteResult ar = AnalyteResult.builder()
                .analyteName("Vitamin D (25-OH)")
                .value("14.2")
                .unit("ng/mL")
                .referenceRange("30 - 100")
                .status("L")
                .abnormal(true)
                .interpretation("Below desirable threshold (< 20 ng/mL).")
                .build();

        OrganizationTestInterpretationRule rule = OrganizationTestInterpretationRule.builder()
                .conditionExpression("ON_LOW")
                .classification("Vitamin D Deficiency")
                .autoComment("Vitamin D level is below optimal range.")
                .clinicalContext("Inadequate sunlight exposure\nDietary deficiency")
                .reflexActionText("Consider oral Vitamin D3 supplementation.")
                .priority("Critical")
                .build();

        ServiceRequestTestRemark remark = new ServiceRequestTestRemark();
        remark.setRemarkText("Correlate clinically.");
        remark.setAuthorName("Dr. Rao");

        InterpretationSummary summary = ReportInterpretationHelper.buildStructuredInterpretation(
                List.of(obs), List.of(ar), List.of(rule), remark);

        assertEquals("CRITICAL", summary.getSeverity());
        assertEquals("Critical Alert", summary.getSeverityLabel());
        assertEquals("Correlate clinically.", summary.getPathologistRemark());
        assertEquals("Dr. Rao", summary.getRemarkAuthor());
        assertEquals(1, summary.getItems().size());
        assertEquals(2, summary.getItems().get(0).getReasons().size());
        assertEquals(1, summary.getAnalyteNotes().size());
    }

    @Test
    void buildStructuredInterpretation_fallsBackToFactualRangeNoteWhenNoRulesExist() {
        TestAnalyte calcium = new TestAnalyte();
        calcium.setId(5002);
        calcium.setAnalyteName("Serum Calcium");

        Observation obs = new Observation();
        obs.setAnalyte(calcium);
        obs.setValueNumeric(new BigDecimal("7.9"));
        obs.setInterpretationCode("L");

        AnalyteResult ar = AnalyteResult.builder()
                .analyteName("Serum Calcium")
                .value("7.9")
                .unit("mg/dL")
                .referenceRange("8.5 - 10.5")
                .status("L")
                .abnormal(true)
                .build();

        InterpretationSummary summary = ReportInterpretationHelper.buildStructuredInterpretation(
                List.of(obs), List.of(ar), List.of(), null);

        assertEquals("BORDERLINE", summary.getSeverity());
        assertTrue(summary.getItems().isEmpty());
        assertEquals(1, summary.getAnalyteNotes().size());
        assertTrue(summary.getAnalyteNotes().get(0).getNote().contains("8.5 - 10.5"));
    }
}
