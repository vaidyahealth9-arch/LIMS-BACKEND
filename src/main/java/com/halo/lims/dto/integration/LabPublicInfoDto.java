package com.halo.lims.dto.integration;

public record LabPublicInfoDto(
        Integer organizationId,
        String organizationName,
        String orgType,
        String city,
        String state,
        String contactPhone
) {}
