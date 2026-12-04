package com.halo.lims.dto.integration;

import java.math.BigDecimal;

public class BillIntegrationDto {
    public Integer billId;
    public String invoiceNumber;
    public String status;
    public BigDecimal totalAmount;
    public BigDecimal discountAmount;
    public BigDecimal netAmount;
    public BigDecimal amountPaid;
    public BigDecimal amountDue;
    public String paymentMethod;
    public String invoiceDate;
    public String patientName;
}
