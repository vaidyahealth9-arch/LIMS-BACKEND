package com.halo.lims.dto.integration;

import java.util.List;

public class ReportIntegrationDto {
    public Integer serviceRequestId;
    public Integer encounterId;
    public String status;
    public String localOrderValue;
    public String createdAt;
    public List<String> tests;
    public String patientName;
    public String relationship;
    public Boolean isDependent;
    public String reportGcsUrl;
    public String labName;
}
