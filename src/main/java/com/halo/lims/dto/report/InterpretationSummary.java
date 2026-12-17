package com.halo.lims.dto.report;

import java.util.List;

/**
 * Structured clinical interpretation block rendered below a test group's result table.
 */
public class InterpretationSummary {

    private String severity;       // NORMAL, BORDERLINE, CRITICAL
    private String severityLabel;  // Normal, Attention Advised, Critical Alert
    private String pathologistRemark;
    private String remarkAuthor;
    private List<InterpretationItem> items;
    private List<AnalyteNote> analyteNotes;

    public InterpretationSummary() {}

    public InterpretationSummary(String severity, String severityLabel, String pathologistRemark,
                                 String remarkAuthor, List<InterpretationItem> items,
                                 List<AnalyteNote> analyteNotes) {
        this.severity = severity;
        this.severityLabel = severityLabel;
        this.pathologistRemark = pathologistRemark;
        this.remarkAuthor = remarkAuthor;
        this.items = items;
        this.analyteNotes = analyteNotes;
    }

    public boolean hasContent() {
        return (pathologistRemark != null && !pathologistRemark.isBlank())
                || (items != null && !items.isEmpty())
                || (analyteNotes != null && !analyteNotes.isEmpty());
    }

    public String getSeverity() { return severity; }
    public void setSeverity(String severity) { this.severity = severity; }

    public String getSeverityLabel() { return severityLabel; }
    public void setSeverityLabel(String severityLabel) { this.severityLabel = severityLabel; }

    public String getPathologistRemark() { return pathologistRemark; }
    public void setPathologistRemark(String pathologistRemark) { this.pathologistRemark = pathologistRemark; }

    public String getRemarkAuthor() { return remarkAuthor; }
    public void setRemarkAuthor(String remarkAuthor) { this.remarkAuthor = remarkAuthor; }

    public List<InterpretationItem> getItems() { return items; }
    public void setItems(List<InterpretationItem> items) { this.items = items; }

    public List<AnalyteNote> getAnalyteNotes() { return analyteNotes; }
    public void setAnalyteNotes(List<AnalyteNote> analyteNotes) { this.analyteNotes = analyteNotes; }

    public static class InterpretationItem {
        private String title;
        private String summary;
        private List<String> reasons;
        private String nextSteps;
        private String severity;

        public InterpretationItem() {}

        public InterpretationItem(String title, String summary, List<String> reasons,
                                  String nextSteps, String severity) {
            this.title = title;
            this.summary = summary;
            this.reasons = reasons;
            this.nextSteps = nextSteps;
            this.severity = severity;
        }

        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }

        public String getSummary() { return summary; }
        public void setSummary(String summary) { this.summary = summary; }

        public List<String> getReasons() { return reasons; }
        public void setReasons(List<String> reasons) { this.reasons = reasons; }

        public String getNextSteps() { return nextSteps; }
        public void setNextSteps(String nextSteps) { this.nextSteps = nextSteps; }

        public String getSeverity() { return severity; }
        public void setSeverity(String severity) { this.severity = severity; }
    }

    public static class AnalyteNote {
        private String analyteName;
        private String value;
        private String unit;
        private String status;
        private String note;

        public AnalyteNote() {}

        public AnalyteNote(String analyteName, String value, String unit, String status, String note) {
            this.analyteName = analyteName;
            this.value = value;
            this.unit = unit;
            this.status = status;
            this.note = note;
        }

        public String getAnalyteName() { return analyteName; }
        public void setAnalyteName(String analyteName) { this.analyteName = analyteName; }

        public String getValue() { return value; }
        public void setValue(String value) { this.value = value; }

        public String getUnit() { return unit; }
        public void setUnit(String unit) { this.unit = unit; }

        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }

        public String getNote() { return note; }
        public void setNote(String note) { this.note = note; }
    }
}
