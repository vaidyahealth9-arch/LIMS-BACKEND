package com.halo.lims.dto.platform;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OnboardOrganizationResponse {
    private PlatformOrganizationSummaryDTO organization;
    private String message;
}
