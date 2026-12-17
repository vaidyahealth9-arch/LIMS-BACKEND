package com.halo.lims.dto.observation;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Data
public class ObservationBatchItemRequest {

    private Integer observationId;

    private Integer specimenId;

    @NotNull(message = "Analyte ID is required")
    @Min(value = 1, message = "Analyte ID must be positive")
    private Integer analyteId;

    @PositiveOrZero(message = "Numeric value must be non-negative")
    private BigDecimal valueNumeric;

    @Size(max = 2000)
    private String valueString;

    @Size(max = 2000)
    private String comments;

    @Size(max = 100)
    private String clinicalPhase;

    @Size(max = 255)
    private String valueCode;

    @Size(max = 255)
    private String valueCodeSystem;

    @Size(max = 255)
    private String interpretationCode;

    private OffsetDateTime effectiveDateTime;
}
