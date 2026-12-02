package com.halo.lims.dto.platform;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class ManualSubscriptionRequest {
    @NotNull(message = "Plan ID is required")
    private Integer planId;

    @NotBlank(message = "Status is required (ACTIVE or TRIAL)")
    private String status; // ACTIVE, TRIAL

    @NotNull(message = "Start date is required")
    private LocalDate startDate;

    @NotNull(message = "End / validity date is required")
    private LocalDate endDate;

    @NotBlank(message = "Payment method is required")
    private String paymentMethod; // UPI, BANK_TRANSFER, CASH, CHEQUE, COMPLIMENTARY

    private BigDecimal amountPaid;
    private String referenceNumber;
    private String notes;
    private Boolean extendExisting = false;
}
