package com.halo.lims.dto.test;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public class ReferenceRangeCreateRequest {
    @NotNull(message = "Analyte ID is required")
    @Min(value = 1, message = "Analyte ID must be positive")
    private Integer analyteId;

    private Integer organizationId;
    private String rangeType;
    private String conditionLabel;
    private List<RangeTierDto> tiers;
    private Integer titerThreshold;
    private String expectedText;

    @Pattern(regexp = "male|female|other|unknown|null", message = "Gender must be male, female, other, unknown, or null")
    private String gender; // null for all genders

    @Min(value = 0, message = "Minimum age must be non-negative")
    private Integer minAgeYears;

    @Min(value = 0, message = "Maximum age must be non-negative")
    private Integer maxAgeYears;

    @Min(value = 0, message = "Minimum age days must be non-negative")
    private Integer minAgeDays;

    @Min(value = 0, message = "Maximum age days must be non-negative")
    private Integer maxAgeDays;

    @DecimalMin(value = "0.0", inclusive = true, message = "Low value must be non-negative")
    private BigDecimal lowValue;

    @DecimalMin(value = "0.0", inclusive = true, message = "High value must be non-negative")
    private BigDecimal highValue;

    private BigDecimal criticalLow;
    private BigDecimal criticalHigh;

    @Size(max = 255)
    private String textRange;

    @Size(max = 50)
    private String interpretationCode; // e.g., "N", "H", "L"

    public ReferenceRangeCreateRequest() {}

    // Getters and Setters
    public Integer getAnalyteId() { return analyteId; }
    public void setAnalyteId(Integer analyteId) { this.analyteId = analyteId; }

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

    public Integer getOrganizationId() { return organizationId; }
    public void setOrganizationId(Integer organizationId) { this.organizationId = organizationId; }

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
