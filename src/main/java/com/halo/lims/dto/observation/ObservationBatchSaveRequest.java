package com.halo.lims.dto.observation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

@Data
public class ObservationBatchSaveRequest {

    @NotNull(message = "Service Request ID is required")
    private Integer serviceRequestId;

    @NotEmpty(message = "At least one observation item is required")
    @Valid
    private List<ObservationBatchItemRequest> items;
}
