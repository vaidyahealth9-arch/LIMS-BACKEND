package com.halo.lims.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * Append-only, multi-tenant activity & NABL audit trail record.
 * Captures who performed an action, what happened, on which entity, and field-level diffs.
 */
@Entity
@Table(name = "activity_log")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ActivityLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private Integer organizationId;

    @Column(name = "actor_user_id", updatable = false)
    private Integer actorUserId;

    @Column(name = "actor_username", nullable = false, length = 100, updatable = false)
    private String actorUsername;

    @Column(name = "actor_role", length = 64, updatable = false)
    private String actorRole;

    @Column(name = "module", nullable = false, length = 40, updatable = false)
    private String module;

    @Column(name = "action_code", nullable = false, length = 80, updatable = false)
    private String actionCode;

    @Column(name = "summary", nullable = false, length = 500, updatable = false)
    private String summary;

    @Column(name = "severity", nullable = false, length = 16, updatable = false)
    @Builder.Default
    private String severity = "INFO";

    @Column(name = "entity_type", nullable = false, length = 64, updatable = false)
    private String entityType;

    @Column(name = "entity_id", nullable = false, length = 64, updatable = false)
    private String entityId;

    @Column(name = "entity_display", length = 150, updatable = false)
    private String entityDisplay;

    @Column(name = "parent_entity_type", length = 64, updatable = false)
    private String parentEntityType;

    @Column(name = "parent_entity_id", length = 64, updatable = false)
    private String parentEntityId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "changes_json", updatable = false)
    private Map<String, Object> changesJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata_json", updatable = false)
    private Map<String, Object> metadataJson;

    @Column(name = "ip_address", length = 45, updatable = false)
    private String ipAddress;

    @Column(name = "user_agent", length = 255, updatable = false)
    private String userAgent;

    @Column(name = "request_id", length = 64, updatable = false)
    private String requestId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
}
