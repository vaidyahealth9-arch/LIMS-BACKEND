package com.halo.lims.dto.integration;

import java.time.LocalDate;
import java.time.OffsetDateTime;

public record WalkInQueueEntryDto(
        Integer id,
        Integer organizationId,
        String organizationName,
        String tokenNumber,
        LocalDate queueDate,
        String firstName,
        String lastName,
        String gender,
        LocalDate dateOfBirth,
        Integer ageYears,
        String contactPhone,
        String relationship,
        String phrPatientId,
        String status,
        Integer admittedPatientId,
        OffsetDateTime createdAt
) {}
