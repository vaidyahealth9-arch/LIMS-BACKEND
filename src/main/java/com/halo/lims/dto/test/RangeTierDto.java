package com.halo.lims.dto.test;

import java.math.BigDecimal;

/**
 * Structured tier/grade entry stored inside {@code reference_ranges.tiers_json}
 * for {@code MULTI_TIER} and {@code SEMI_QUANTITATIVE} range types.
 */
public class RangeTierDto {
    private String operator; // BETWEEN, LT, LTE, GT, GTE, EQ
    private BigDecimal min;
    private BigDecimal max;
    private String label;    // e.g. Pre-Diabetic, Deficiency, 1+
    private String flag;     // N, L, H, LL, HH, A
    private String priority; // Info, Routine, Priority, STAT, Critical
    private String autoComment;
    private String clinicalContext;
    private String reflexActionText;

    public RangeTierDto() {}

    public String getOperator() { return operator; }
    public void setOperator(String operator) { this.operator = operator; }

    public BigDecimal getMin() { return min; }
    public void setMin(BigDecimal min) { this.min = min; }

    public BigDecimal getMax() { return max; }
    public void setMax(BigDecimal max) { this.max = max; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public String getFlag() { return flag; }
    public void setFlag(String flag) { this.flag = flag; }

    public String getPriority() { return priority; }
    public void setPriority(String priority) { this.priority = priority; }

    public String getAutoComment() { return autoComment; }
    public void setAutoComment(String autoComment) { this.autoComment = autoComment; }

    public String getClinicalContext() { return clinicalContext; }
    public void setClinicalContext(String clinicalContext) { this.clinicalContext = clinicalContext; }

    public String getReflexActionText() { return reflexActionText; }
    public void setReflexActionText(String reflexActionText) { this.reflexActionText = reflexActionText; }
}
