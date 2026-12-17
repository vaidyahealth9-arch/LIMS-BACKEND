package com.halo.lims.dto.test;

import java.time.OffsetDateTime;

public class OrganizationAnalyteInterpretationRuleResponse {
    private Integer id;
    private Integer organizationId;
    private Integer analyteId;
    private String conditionExpression;
    private String classification;
    private String autoComment;
    private String reflexActionText;
    private String clinicalContext;
    private String priority;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    public OrganizationAnalyteInterpretationRuleResponse() {}

    // Getters and Setters
    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public Integer getOrganizationId() { return organizationId; }
    public void setOrganizationId(Integer organizationId) { this.organizationId = organizationId; }

    public Integer getAnalyteId() { return analyteId; }
    public void setAnalyteId(Integer analyteId) { this.analyteId = analyteId; }

    public String getConditionExpression() { return conditionExpression; }
    public void setConditionExpression(String conditionExpression) { this.conditionExpression = conditionExpression; }

    public String getClassification() { return classification; }
    public void setClassification(String classification) { this.classification = classification; }

    public String getAutoComment() { return autoComment; }
    public void setAutoComment(String autoComment) { this.autoComment = autoComment; }

    public String getReflexActionText() { return reflexActionText; }
    public void setReflexActionText(String reflexActionText) { this.reflexActionText = reflexActionText; }

    public String getClinicalContext() { return clinicalContext; }
    public void setClinicalContext(String clinicalContext) { this.clinicalContext = clinicalContext; }

    public String getPriority() { return priority; }
    public void setPriority(String priority) { this.priority = priority; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
