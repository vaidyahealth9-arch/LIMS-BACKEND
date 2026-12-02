package com.halo.lims.dto.referral;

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
public class ReferringDoctorSummaryResponse {
    private Long id;
    private Integer organizationId;
    private String doctorName;
    private String clinicName;
    private String contactPhone;
    private String contactEmail;
    private String mciRegNo;
    private BigDecimal commissionPercent;
    private Boolean isActive;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    private long referralCount;
    private BigDecimal amountBilled;
    private BigDecimal commissionEarned;
    private BigDecimal totalSettled;
    private BigDecimal pendingCommission;
}
