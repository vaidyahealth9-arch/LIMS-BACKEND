package com.halo.lims.dto.audit;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.Map;

@Data
public class ClientAuditEventRequest {
    @NotBlank
    private String module;
    @NotBlank
    private String actionCode;
    @NotBlank
    private String summary;
    @NotBlank
    private String entityType;
    @NotBlank
    private String entityId;

    private String entityDisplay;
    private String parentEntityType;
    private String parentEntityId;
    private String severity;
    private Map<String, Object> metadata;
}
