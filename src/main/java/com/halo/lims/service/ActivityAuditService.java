package com.halo.lims.service;

import com.halo.lims.audit.RequestMetadataContext;
import com.halo.lims.dto.audit.ActivityLogDTO;
import com.halo.lims.dto.audit.AuditEventRequest;
import com.halo.lims.dto.audit.AuditSearchFilter;
import com.halo.lims.model.ActivityLog;
import com.halo.lims.model.Bill;
import com.halo.lims.model.Encounter;
import com.halo.lims.model.ServiceRequest;
import com.halo.lims.model.User;
import com.halo.lims.repository.ActivityLogRepository;
import com.halo.lims.repository.BillRepository;
import com.halo.lims.repository.EncounterRepository;
import com.halo.lims.repository.ServiceRequestRepository;
import com.halo.lims.security.SecurityService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Synchronous, multi-tenant activity & NABL audit trail service.
 * Enforces organization isolation on all writes and reads.
 */
@Service
@RequiredArgsConstructor
public class ActivityAuditService {

    private final ActivityLogRepository activityLogRepository;
    private final SecurityService securityService;
    private final EncounterRepository encounterRepository;
    private final ServiceRequestRepository serviceRequestRepository;
    private final BillRepository billRepository;

    @Transactional(propagation = Propagation.REQUIRED)
    public ActivityLog log(AuditEventRequest req) {
        User currentUser = resolveCurrentUser();
        Integer orgId = req.getOrganizationId() != null
                ? req.getOrganizationId()
                : (currentUser != null && currentUser.getOrganization() != null ? currentUser.getOrganization().getId() : null);

        if (orgId == null) {
            throw new IllegalStateException("Cannot record ActivityLog without organizationId");
        }

        Integer actorId = req.getActorUserId() != null
                ? req.getActorUserId()
                : (currentUser != null ? currentUser.getId() : null);

        String actorUsername = req.getActorUsername() != null
                ? req.getActorUsername()
                : (currentUser != null ? currentUser.getUsername() : "SYSTEM");

        String actorRole = req.getActorRole() != null
                ? req.getActorRole()
                : resolvePrimaryRole(currentUser);

        RequestMetadataContext.Metadata meta = RequestMetadataContext.get();

        ActivityLog entry = ActivityLog.builder()
                .organizationId(orgId)
                .actorUserId(actorId)
                .actorUsername(truncate(actorUsername, 100))
                .actorRole(truncate(actorRole, 64))
                .module(truncate(req.getModule(), 40))
                .actionCode(truncate(req.getActionCode(), 80))
                .summary(truncate(req.getSummary(), 500))
                .severity(req.getSeverity() != null ? truncate(req.getSeverity(), 16) : "INFO")
                .entityType(truncate(req.getEntityType(), 64))
                .entityId(truncate(req.getEntityId(), 64))
                .entityDisplay(truncate(req.getEntityDisplay(), 150))
                .parentEntityType(truncate(req.getParentEntityType(), 64))
                .parentEntityId(truncate(req.getParentEntityId(), 64))
                .changesJson(req.getChanges())
                .metadataJson(req.getMetadata())
                .ipAddress(meta != null ? meta.ipAddress() : null)
                .userAgent(meta != null ? meta.userAgent() : null)
                .requestId(meta != null ? meta.requestId() : null)
                .build();

        return activityLogRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public Page<ActivityLogDTO> getEntityTimeline(String entityType, String entityId, Pageable pageable) {
        Integer orgId = requireCurrentOrganizationId();
        if ("Encounter".equalsIgnoreCase(entityType)) {
            return getEncounterE2ETimeline(orgId, entityId, pageable);
        }
        return activityLogRepository.findEntityTimeline(orgId, entityType, entityId, pageable)
                .map(ActivityLogDTO::fromEntity);
    }

    private Page<ActivityLogDTO> getEncounterE2ETimeline(Integer orgId, String encounterIdStr, Pageable pageable) {
        Integer encId;
        try {
            encId = Integer.valueOf(encounterIdStr);
        } catch (NumberFormatException ex) {
            return Page.empty(pageable);
        }
        Encounter encounter = encounterRepository.findById(encId).orElse(null);
        if (encounter == null) {
            return Page.empty(pageable);
        }
        Integer encOrgId = encounter.getPatient() != null && encounter.getPatient().getOrganization() != null
                ? encounter.getPatient().getOrganization().getId()
                : (encounter.getServiceProvider() != null ? encounter.getServiceProvider().getId() : null);
        if (!orgId.equals(encOrgId)) {
            throw new AccessDeniedException("Access denied to encounter activity");
        }

        List<String> srIds = serviceRequestRepository.findByEncounter(encounter).stream()
                .map(ServiceRequest::getId)
                .filter(java.util.Objects::nonNull)
                .map(String::valueOf)
                .toList();
        List<String> billIds = billRepository.findByEncounter(encounter).stream()
                .map(Bill::getId)
                .filter(java.util.Objects::nonNull)
                .map(String::valueOf)
                .toList();

        Specification<ActivityLog> spec = (root, query, cb) -> {
            List<Predicate> matchers = new ArrayList<>();
            matchers.add(cb.and(cb.equal(root.get("entityType"), "Encounter"), cb.equal(root.get("entityId"), encounterIdStr)));
            matchers.add(cb.and(cb.equal(root.get("parentEntityType"), "Encounter"), cb.equal(root.get("parentEntityId"), encounterIdStr)));
            if (!srIds.isEmpty()) {
                matchers.add(cb.and(cb.equal(root.get("entityType"), "ServiceRequest"), root.get("entityId").in(srIds)));
                matchers.add(cb.and(cb.equal(root.get("parentEntityType"), "ServiceRequest"), root.get("parentEntityId").in(srIds)));
            }
            if (!billIds.isEmpty()) {
                matchers.add(cb.and(cb.equal(root.get("entityType"), "Bill"), root.get("entityId").in(billIds)));
                matchers.add(cb.and(cb.equal(root.get("parentEntityType"), "Bill"), root.get("parentEntityId").in(billIds)));
            }
            return cb.and(
                    cb.equal(root.get("organizationId"), orgId),
                    cb.or(matchers.toArray(new Predicate[0]))
            );
        };

        Pageable sorted = PageRequest.of(
                pageable.getPageNumber(),
                pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "createdAt", "id")
        );
        return activityLogRepository.findAll(spec, sorted).map(ActivityLogDTO::fromEntity);
    }

    @Transactional(readOnly = true)
    public Page<ActivityLogDTO> searchAuditLogs(AuditSearchFilter filter, Pageable pageable) {
        Integer orgId = requireCurrentOrganizationId();
        Specification<ActivityLog> spec = buildSearchSpec(orgId, filter);
        return activityLogRepository.findAll(spec, pageable).map(ActivityLogDTO::fromEntity);
    }

    private Specification<ActivityLog> buildSearchSpec(Integer orgId, AuditSearchFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));

            if (filter != null) {
                if (filter.getActorUserId() != null) {
                    predicates.add(cb.equal(root.get("actorUserId"), filter.getActorUserId()));
                }
                if (hasText(filter.getModule())) {
                    predicates.add(cb.equal(root.get("module"), filter.getModule().trim()));
                }
                if (hasText(filter.getActionCode())) {
                    predicates.add(cb.equal(root.get("actionCode"), filter.getActionCode().trim()));
                }
                if (hasText(filter.getSeverity())) {
                    predicates.add(cb.equal(root.get("severity"), filter.getSeverity().trim()));
                }
                if (hasText(filter.getEntityType())) {
                    predicates.add(cb.equal(root.get("entityType"), filter.getEntityType().trim()));
                }
                if (hasText(filter.getEntityId())) {
                    predicates.add(cb.equal(root.get("entityId"), filter.getEntityId().trim()));
                }
                if (filter.getFromDate() != null) {
                    predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), filter.getFromDate()));
                }
                if (filter.getToDate() != null) {
                    predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), filter.getToDate()));
                }
                if (hasText(filter.getSearch())) {
                    String pattern = "%" + filter.getSearch().trim().toLowerCase() + "%";
                    predicates.add(cb.or(
                            cb.like(cb.lower(root.get("summary")), pattern),
                            cb.like(cb.lower(root.get("actorUsername")), pattern),
                            cb.like(cb.lower(root.get("entityDisplay")), pattern),
                            cb.like(cb.lower(root.get("entityId")), pattern)
                    ));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private Integer requireCurrentOrganizationId() {
        Integer orgId = securityService.getCurrentOrganizationId();
        if (orgId == null) {
            throw new AccessDeniedException("Access denied: no organization context");
        }
        return orgId;
    }

    private User resolveCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof User user) {
            return user;
        }
        return null;
    }

    private String resolvePrimaryRole(User user) {
        if (user == null || user.getRoles() == null || user.getRoles().isEmpty()) {
            return null;
        }
        return user.getRoles().iterator().next();
    }

    private boolean hasText(String val) {
        return val != null && !val.isBlank();
    }

    private String truncate(String val, int maxLen) {
        if (val == null) return null;
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }
}
