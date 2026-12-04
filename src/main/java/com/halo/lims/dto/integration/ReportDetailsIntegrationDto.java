package com.halo.lims.dto.integration;

import java.util.List;

public class ReportDetailsIntegrationDto {
    public Integer serviceRequestId;
    public String status;
    public String localOrderValue;
    public String createdAt;
    public String patientName;
    public String labName;
    public String reportGcsUrl;
    public List<AnalyteIntegrationDto> analytes;
}
