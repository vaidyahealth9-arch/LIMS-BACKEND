package com.halo.lims.dto.encounter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class EncounterReferringDoctorUpdateRequest {

    @NotBlank(message = "Referring doctor name is required")
    @Size(max = 255, message = "Referring doctor name must not exceed 255 characters")
    private String referenceDoctor;

    private Long referringDoctorId;

    public EncounterReferringDoctorUpdateRequest() {}

    public String getReferenceDoctor() { return referenceDoctor; }
    public void setReferenceDoctor(String referenceDoctor) { this.referenceDoctor = referenceDoctor; }

    public Long getReferringDoctorId() { return referringDoctorId; }
    public void setReferringDoctorId(Long referringDoctorId) { this.referringDoctorId = referringDoctorId; }
}
