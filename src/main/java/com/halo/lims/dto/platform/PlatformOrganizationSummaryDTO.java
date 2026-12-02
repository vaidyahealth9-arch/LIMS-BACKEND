package com.halo.lims.dto.platform;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlatformOrganizationSummaryDTO {
    private Integer id;
    private String organizationName;
    private String orgType;
    private String localIdentifierValue;
    private String contactPhone;
    private String contactEmail;
    private String addressLine1;
    private String addressLine2;
    private String city;
    private String state;
    private String postalCode;
    private String country;
    private String gstin;
    private String abdmFacilityId;
    private Boolean isActive;
    private OffsetDateTime createdAt;

    // Satellite branch summary
    private Integer parentOrganizationId;
    private Boolean isCollectionCentre;
    private long branchCount;

    // Primary ADMIN account summary
    private Integer adminUserId;
    private String adminUsername;
    private Boolean adminUserActive;

    // Latest / current subscription summary
    private Integer subscriptionId;
    private Integer planId;
    private String planName;
    private String subscriptionStatus;
    private OffsetDateTime currentCycleStart;
    private OffsetDateTime currentCycleEnd;
    private OffsetDateTime trialEndDate;
    private BigDecimal discountedAmount;
    private String paymentMethod;
}
