package com.halo.lims.dto.audit;

import lombok.Data;

import java.time.OffsetDateTime;

@Data
public class AuditSearchFilter {
    private Integer actorUserId;
    private String module;
    private String actionCode;
    private String severity;
    private String entityType;
    private String entityId;
    private String search;
    private OffsetDateTime fromDate;
    private OffsetDateTime toDate;
}
