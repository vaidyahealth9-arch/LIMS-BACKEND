package com.halo.lims.dto.platform;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateSatelliteBranchRequest {
    @NotBlank(message = "Branch name is required")
    @Size(max = 255)
    private String organizationName;

    @NotBlank(message = "Branch type is required")
    @Pattern(regexp = "laboratory|hospital|referring_clinic|government_agency", message = "Invalid organization type")
    private String orgType = "laboratory";

    @NotBlank(message = "Unique branch code is required")
    @Size(max = 255)
    private String localIdentifierValue;

    private Boolean isCollectionCentre = true;

    @Size(max = 50)
    private String contactPhone;

    @Email(message = "Invalid contact email")
    @Size(max = 100)
    private String contactEmail;

    @Size(max = 100)
    private String city;

    @Size(max = 100)
    private String state;
}
