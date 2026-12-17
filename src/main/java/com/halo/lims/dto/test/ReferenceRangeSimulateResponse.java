package com.halo.lims.dto.test;

/**
 * Response from the live "Test Your Range" simulator.
 */
public class ReferenceRangeSimulateResponse {
    private String flag;              // N, L, H, LL, HH, A
    private String categoryLabel;     // e.g. Normal, Pre-Diabetic, Deficiency, 2+
    private boolean abnormal;
    private String matchedRangeText;
    private int scalePercent;
    private String autoComment;
    private String clinicalContext;
    private String reflexActionText;

    public ReferenceRangeSimulateResponse() {}

    public ReferenceRangeSimulateResponse(String flag, String categoryLabel, boolean abnormal,
                                          String matchedRangeText, int scalePercent,
                                          String autoComment, String clinicalContext, String reflexActionText) {
        this.flag = flag;
        this.categoryLabel = categoryLabel;
        this.abnormal = abnormal;
        this.matchedRangeText = matchedRangeText;
        this.scalePercent = scalePercent;
        this.autoComment = autoComment;
        this.clinicalContext = clinicalContext;
        this.reflexActionText = reflexActionText;
    }

    public String getFlag() { return flag; }
    public void setFlag(String flag) { this.flag = flag; }

    public String getCategoryLabel() { return categoryLabel; }
    public void setCategoryLabel(String categoryLabel) { this.categoryLabel = categoryLabel; }

    public boolean isAbnormal() { return abnormal; }
    public void setAbnormal(boolean abnormal) { this.abnormal = abnormal; }

    public String getMatchedRangeText() { return matchedRangeText; }
    public void setMatchedRangeText(String matchedRangeText) { this.matchedRangeText = matchedRangeText; }

    public int getScalePercent() { return scalePercent; }
    public void setScalePercent(int scalePercent) { this.scalePercent = scalePercent; }

    public String getAutoComment() { return autoComment; }
    public void setAutoComment(String autoComment) { this.autoComment = autoComment; }

    public String getClinicalContext() { return clinicalContext; }
    public void setClinicalContext(String clinicalContext) { this.clinicalContext = clinicalContext; }

    public String getReflexActionText() { return reflexActionText; }
    public void setReflexActionText(String reflexActionText) { this.reflexActionText = reflexActionText; }
}
