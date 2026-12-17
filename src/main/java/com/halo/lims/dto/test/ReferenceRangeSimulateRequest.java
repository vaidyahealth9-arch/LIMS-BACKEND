package com.halo.lims.dto.test;

import java.math.BigDecimal;
import java.util.List;

/**
 * Request payload for the live "Test Your Range" simulator in Master Settings.
 */
public class ReferenceRangeSimulateRequest {
    private Integer analyteId;
    private Integer organizationId;
    private String sampleValue;
    private String gender;
    private Integer ageYears;
    private String clinicalPhase;

    // Optional unsaved draft range to test before saving
    private String rangeType;
    private BigDecimal lowValue;
    private BigDecimal highValue;
    private BigDecimal criticalLow;
    private BigDecimal criticalHigh;
    private List<RangeTierDto> tiers;
    private Integer titerThreshold;
    private String expectedText;
    private String textRange;

    public ReferenceRangeSimulateRequest() {}

    public Integer getAnalyteId() { return analyteId; }
    public void setAnalyteId(Integer analyteId) { this.analyteId = analyteId; }

    public Integer getOrganizationId() { return organizationId; }
    public void setOrganizationId(Integer organizationId) { this.organizationId = organizationId; }

    public String getSampleValue() { return sampleValue; }
    public void setSampleValue(String sampleValue) { this.sampleValue = sampleValue; }

    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }

    public Integer getAgeYears() { return ageYears; }
    public void setAgeYears(Integer ageYears) { this.ageYears = ageYears; }

    public String getClinicalPhase() { return clinicalPhase; }
    public void setClinicalPhase(String clinicalPhase) { this.clinicalPhase = clinicalPhase; }

    public String getRangeType() { return rangeType; }
    public void setRangeType(String rangeType) { this.rangeType = rangeType; }

    public BigDecimal getLowValue() { return lowValue; }
    public void setLowValue(BigDecimal lowValue) { this.lowValue = lowValue; }

    public BigDecimal getHighValue() { return highValue; }
    public void setHighValue(BigDecimal highValue) { this.highValue = highValue; }

    public BigDecimal getCriticalLow() { return criticalLow; }
    public void setCriticalLow(BigDecimal criticalLow) { this.criticalLow = criticalLow; }

    public BigDecimal getCriticalHigh() { return criticalHigh; }
    public void setCriticalHigh(BigDecimal criticalHigh) { this.criticalHigh = criticalHigh; }

    public List<RangeTierDto> getTiers() { return tiers; }
    public void setTiers(List<RangeTierDto> tiers) { this.tiers = tiers; }

    public Integer getTiterThreshold() { return titerThreshold; }
    public void setTiterThreshold(Integer titerThreshold) { this.titerThreshold = titerThreshold; }

    public String getExpectedText() { return expectedText; }
    public void setExpectedText(String expectedText) { this.expectedText = expectedText; }

    public String getTextRange() { return textRange; }
    public void setTextRange(String textRange) { this.textRange = textRange; }
}
