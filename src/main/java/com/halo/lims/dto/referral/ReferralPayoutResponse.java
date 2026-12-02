package com.halo.lims.dto.referral;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReferralPayoutResponse {
    private Long id;
    private Long referringDoctorId;
    private BigDecimal amountPaid;
    private String paymentMethod;
    private String referenceNo;
    private LocalDate periodFrom;
    private LocalDate periodTo;
    private String notes;
    private OffsetDateTime paidAt;
}
