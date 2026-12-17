package com.halo.lims.dto.pack;

import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PackageResponse {
    private Long id;
    private Integer organizationId;
    private String packageName;
    private String packageCode;
    private String description;
    private BigDecimal price;
    private Boolean fastingRequired;
    private Integer tatHours;
    private Boolean isActive;
    private String highlightColor;
    private List<PackageTestSummary> tests;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PackageTestSummary {
        private Integer testId;
        private String testName;
        private String localCode;
        private String department;
    }
}
