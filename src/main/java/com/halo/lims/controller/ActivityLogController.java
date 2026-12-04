package com.halo.lims.controller;

import com.halo.lims.dto.audit.ActivityLogDTO;
import com.halo.lims.dto.audit.AuditEventRequest;
import com.halo.lims.dto.audit.AuditSearchFilter;
import com.halo.lims.dto.audit.ClientAuditEventRequest;
import com.halo.lims.service.ActivityAuditService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;

/**
 * REST endpoints for querying the organization-scoped Activity & NABL Audit Trail
 * and recording client-initiated print/export events.
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
@RequiredArgsConstructor
public class ActivityLogController {

    private final ActivityAuditService activityAuditService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<Page<ActivityLogDTO>> searchAuditLogs(
            @RequestParam(required = false) Integer actorUserId,
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String actionCode,
            @RequestParam(required = false) String severity,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        AuditSearchFilter filter = new AuditSearchFilter();
        filter.setActorUserId(actorUserId);
        filter.setModule(module);
        filter.setActionCode(actionCode);
        filter.setSeverity(severity);
        filter.setEntityType(entityType);
        filter.setEntityId(entityId);
        filter.setSearch(search);
        filter.setFromDate(fromDate);
        filter.setToDate(toDate);

        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "createdAt", "id")
        );
        return ResponseEntity.ok(activityAuditService.searchAuditLogs(filter, pageable));
    }

    @GetMapping("/entity/{entityType}/{entityId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Page<ActivityLogDTO>> getEntityTimeline(
            @PathVariable String entityType,
            @PathVariable String entityId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return ResponseEntity.ok(activityAuditService.getEntityTimeline(entityType, entityId, pageable));
    }

    @PostMapping("/client-event")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ActivityLogDTO> recordClientEvent(@Valid @RequestBody ClientAuditEventRequest request) {
        var saved = activityAuditService.log(AuditEventRequest.builder()
                .module(request.getModule())
                .actionCode(request.getActionCode())
                .summary(request.getSummary())
                .severity(request.getSeverity() != null ? request.getSeverity() : "SENSITIVE")
                .entityType(request.getEntityType())
                .entityId(request.getEntityId())
                .entityDisplay(request.getEntityDisplay())
                .parentEntityType(request.getParentEntityType())
                .parentEntityId(request.getParentEntityId())
                .metadata(request.getMetadata())
                .build());
        return ResponseEntity.ok(ActivityLogDTO.fromEntity(saved));
    }
}
