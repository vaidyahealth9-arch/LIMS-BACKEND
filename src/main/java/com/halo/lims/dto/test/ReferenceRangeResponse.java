package com.halo.lims.dto.test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public class ReferenceRangeResponse {
    private Integer id;
    private Integer analyteId;
    private Integer organizationId;
    private String rangeSource; // "Global" or "Organization"
    private String rangeType;
    private String conditionLabel;
    private List<RangeTierDto> tiers;
    private Integer titerThreshold;
    private String expectedText;
    private String analyteCode;
    private String analyteName;
    private String gender;
    private Integer minAgeYears;
    private Integer maxAgeYears;
    private Integer minAgeDays;
    private Integer maxAgeDays;
    private BigDecimal lowValue;
    private BigDecimal highValue;
    private BigDecimal criticalLow;
    private BigDecimal criticalHigh;
    private String textRange;
    private String interpretationCode;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    public ReferenceRangeResponse() {}

    // Getters and Setters
    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public Integer getAnalyteId() { return analyteId; }
    public void setAnalyteId(Integer analyteId) { this.analyteId = analyteId; }

    public String getAnalyteCode() { return analyteCode; }
    public void setAnalyteCode(String analyteCode) { this.analyteCode = analyteCode; }

    public String getAnalyteName() { return analyteName; }
    public void setAnalyteName(String analyteName) { this.analyteName = analyteName; }

    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }

    public Integer getMinAgeYears() { return minAgeYears; }
    public void setMinAgeYears(Integer minAgeYears) { this.minAgeYears = minAgeYears; }

    public Integer getMaxAgeYears() { return maxAgeYears; }
    public void setMaxAgeYears(Integer maxAgeYears) { this.maxAgeYears = maxAgeYears; }

    public BigDecimal getLowValue() { return lowValue; }
    public void setLowValue(BigDecimal lowValue) { this.lowValue = lowValue; }

    public BigDecimal getHighValue() { return highValue; }
    public void setHighValue(BigDecimal highValue) { this.highValue = highValue; }

    public Integer getMinAgeDays() { return minAgeDays; }
    public void setMinAgeDays(Integer minAgeDays) { this.minAgeDays = minAgeDays; }

    public Integer getMaxAgeDays() { return maxAgeDays; }
    public void setMaxAgeDays(Integer maxAgeDays) { this.maxAgeDays = maxAgeDays; }

    public BigDecimal getCriticalLow() { return criticalLow; }
    public void setCriticalLow(BigDecimal criticalLow) { this.criticalLow = criticalLow; }

    public BigDecimal getCriticalHigh() { return criticalHigh; }
    public void setCriticalHigh(BigDecimal criticalHigh) { this.criticalHigh = criticalHigh; }

    public String getTextRange() { return textRange; }
    public void setTextRange(String textRange) { this.textRange = textRange; }

    public String getInterpretationCode() { return interpretationCode; }
    public void setInterpretationCode(String interpretationCode) { this.interpretationCode = interpretationCode; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }

    public Integer getOrganizationId() { return organizationId; }
    public void setOrganizationId(Integer organizationId) { this.organizationId = organizationId; }

    public String getRangeSource() { return rangeSource; }
    public void setRangeSource(String rangeSource) { this.rangeSource = rangeSource; }

    public String getRangeType() { return rangeType; }
    public void setRangeType(String rangeType) { this.rangeType = rangeType; }

    public String getConditionLabel() { return conditionLabel; }
    public void setConditionLabel(String conditionLabel) { this.conditionLabel = conditionLabel; }

    public List<RangeTierDto> getTiers() { return tiers; }
    public void setTiers(List<RangeTierDto> tiers) { this.tiers = tiers; }

    public Integer getTiterThreshold() { return titerThreshold; }
    public void setTiterThreshold(Integer titerThreshold) { this.titerThreshold = titerThreshold; }

    public String getExpectedText() { return expectedText; }
    public void setExpectedText(String expectedText) { this.expectedText = expectedText; }
}
