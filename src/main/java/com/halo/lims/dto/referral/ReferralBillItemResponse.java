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
public class ReferralBillItemResponse {
    private Integer billId;
    private String invoiceNumber;
    private OffsetDateTime invoiceDate;
    private String patientName;
    private String encounterCode;
    private BigDecimal totalAmount;
    private BigDecimal discountAmount;
    private BigDecimal netAmount;
    private BigDecimal paidAmount;
    private BigDecimal dueAmount;
    private String status;
    private BigDecimal commissionAmount;
}
