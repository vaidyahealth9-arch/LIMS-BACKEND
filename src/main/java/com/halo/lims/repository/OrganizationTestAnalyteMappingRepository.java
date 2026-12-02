package com.halo.lims.repository;

import com.halo.lims.model.OrganizationTestAnalyteMapping;
import com.halo.lims.model.compositeKeys.OrganizationTestAnalyteMappingId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Repository for managing organization-specific test-to-analyte assignments.
 */
@Repository
public interface OrganizationTestAnalyteMappingRepository
        extends JpaRepository<OrganizationTestAnalyteMapping, OrganizationTestAnalyteMappingId> {

    List<OrganizationTestAnalyteMapping> findByOrganizationIdAndTestIdOrderByDisplayOrderAsc(
            Integer organizationId, Integer testId);

    List<OrganizationTestAnalyteMapping> findByOrganizationIdOrderByDisplayOrderAsc(Integer organizationId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM OrganizationTestAnalyteMapping m WHERE m.organization.id = :organizationId AND m.test.id = :testId")
    void deleteByOrganizationIdAndTestId(@Param("organizationId") Integer organizationId, @Param("testId") Integer testId);
}
