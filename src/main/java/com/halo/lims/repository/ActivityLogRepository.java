package com.halo.lims.repository;

import com.halo.lims.model.ActivityLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Append-only repository for {@link ActivityLog}.
 * All queries must remain scoped by organizationId for multi-tenant isolation.
 */
@Repository
public interface ActivityLogRepository extends JpaRepository<ActivityLog, Long>, JpaSpecificationExecutor<ActivityLog> {

    @Query("""
            SELECT a FROM ActivityLog a
            WHERE a.organizationId = :orgId
              AND (
                    (a.entityType = :entityType AND a.entityId = :entityId)
                 OR (a.parentEntityType = :entityType AND a.parentEntityId = :entityId)
              )
            ORDER BY a.createdAt DESC, a.id DESC
            """)
    Page<ActivityLog> findEntityTimeline(
            @Param("orgId") Integer organizationId,
            @Param("entityType") String entityType,
            @Param("entityId") String entityId,
            Pageable pageable
    );
}
