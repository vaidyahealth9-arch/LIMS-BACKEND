package com.halo.lims.dto.referral;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class ReferralPayoutRequest {
    @NotNull(message = "Payout amount is required")
    @DecimalMin(value = "0.01", message = "Payout amount must be greater than zero")
    private BigDecimal amountPaid;

    private String paymentMethod;
    private String referenceNo;
    private LocalDate periodFrom;
    private LocalDate periodTo;
    private String notes;
}
