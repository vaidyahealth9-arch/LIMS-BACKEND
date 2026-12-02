package com.halo.lims.dto.platform;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class OnboardOrganizationRequest {
    // Organization fields
    @NotBlank(message = "Organization name is required")
    @Size(max = 255)
    private String organizationName;

    @NotBlank(message = "Organization type is required")
    @Pattern(regexp = "laboratory|hospital|referring_clinic|government_agency", message = "Invalid organization type")
    private String orgType = "laboratory";

    @NotBlank(message = "Local identifier / lab code is required")
    @Size(max = 255)
    private String localIdentifierValue;

    @Size(max = 50)
    private String contactPhone;

    @Email(message = "Invalid contact email")
    @Size(max = 100)
    private String contactEmail;

    @Size(max = 255)
    private String addressLine1;

    @Size(max = 255)
    private String addressLine2;

    @Size(max = 100)
    private String city;

    @Size(max = 100)
    private String state;

    @Size(max = 20)
    private String postalCode;

    @Size(max = 100)
    private String country = "IND";

    @Size(max = 255)
    private String abdmFacilityId;

    @Pattern(
        regexp = "^$|^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$",
        message = "GSTIN must be a valid 15-character Indian GSTIN"
    )
    private String gstin;

    // Initial Lab Admin User fields
    @NotBlank(message = "Admin username is required")
    @Size(min = 3, max = 100)
    private String adminUsername;

    @NotBlank(message = "Admin password is required")
    @Size(min = 6, max = 100)
    private String adminPassword;

    @NotBlank(message = "Admin first name is required")
    @Size(max = 100)
    private String adminFirstName;

    @Size(max = 100)
    private String adminLastName;

    @Size(max = 50)
    private String adminPhone;

    @Email(message = "Invalid admin email")
    @Size(max = 100)
    private String adminEmail;

    // Optional initial subscription
    private Boolean assignSubscription = false;
    private Integer planId;
    private String subscriptionStatus; // ACTIVE or TRIAL
    private LocalDate startDate;
    private LocalDate endDate;
    private String paymentMethod; // UPI, BANK_TRANSFER, CASH, CHEQUE, COMPLIMENTARY
    private BigDecimal amountPaid;
    private String referenceNumber;
    private String notes;
}
