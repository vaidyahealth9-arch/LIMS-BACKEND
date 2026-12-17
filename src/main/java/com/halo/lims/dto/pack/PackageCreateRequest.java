package com.halo.lims.dto.pack;

import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import lombok.Builder;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PackageCreateRequest {
    private String packageName;
    private String packageCode;
    private String description;
    private BigDecimal price;
    private Boolean fastingRequired;
    private Integer tatHours;
    private Boolean isActive;
    private String highlightColor;
    private List<Integer> testIds;
}
