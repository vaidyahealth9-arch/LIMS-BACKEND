package com.halo.lims.dto.audit;

import com.halo.lims.model.ActivityLog;
import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.Map;

@Getter
@Builder
public class ActivityLogDTO {
    private Long id;
    private Integer organizationId;
    private Integer actorUserId;
    private String actorUsername;
    private String actorRole;
    private String module;
    private String actionCode;
    private String summary;
    private String severity;
    private String entityType;
    private String entityId;
    private String entityDisplay;
    private String parentEntityType;
    private String parentEntityId;
    private Map<String, Object> changes;
    private Map<String, Object> metadata;
    private String ipAddress;
    private String requestId;
    private OffsetDateTime createdAt;

    public static ActivityLogDTO fromEntity(ActivityLog entity) {
        return ActivityLogDTO.builder()
                .id(entity.getId())
                .organizationId(entity.getOrganizationId())
                .actorUserId(entity.getActorUserId())
                .actorUsername(entity.getActorUsername())
                .actorRole(entity.getActorRole())
                .module(entity.getModule())
                .actionCode(entity.getActionCode())
                .summary(entity.getSummary())
                .severity(entity.getSeverity())
                .entityType(entity.getEntityType())
                .entityId(entity.getEntityId())
                .entityDisplay(entity.getEntityDisplay())
                .parentEntityType(entity.getParentEntityType())
                .parentEntityId(entity.getParentEntityId())
                .changes(entity.getChangesJson())
                .metadata(entity.getMetadataJson())
                .ipAddress(entity.getIpAddress())
                .requestId(entity.getRequestId())
                .createdAt(entity.getCreatedAt())
                .build();
    }
}
