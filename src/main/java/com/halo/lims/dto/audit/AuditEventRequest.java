package com.halo.lims.dto.audit;

import lombok.Builder;
import lombok.Getter;

import java.util.Map;

/**
 * Internal command object for recording an activity/audit event via ActivityAuditService.
 */
@Getter
@Builder
public class AuditEventRequest {
    private Integer organizationId;
    private Integer actorUserId;
    private String actorUsername;
    private String actorRole;

    private String module;
    private String actionCode;
    private String summary;
    @Builder.Default
    private String severity = "INFO";

    private String entityType;
    private String entityId;
    private String entityDisplay;
    private String parentEntityType;
    private String parentEntityId;

    private Map<String, Object> changes;
    private Map<String, Object> metadata;
}
