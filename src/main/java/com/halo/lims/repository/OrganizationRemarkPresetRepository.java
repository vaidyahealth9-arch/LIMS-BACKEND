package com.halo.lims.repository;

import com.halo.lims.model.OrganizationRemarkPreset;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OrganizationRemarkPresetRepository extends JpaRepository<OrganizationRemarkPreset, Integer> {
    List<OrganizationRemarkPreset> findByOrganizationIdAndIsActiveTrueOrderByIdAsc(Integer organizationId);
    List<OrganizationRemarkPreset> findByOrganizationIdOrderByIdAsc(Integer organizationId);
    Optional<OrganizationRemarkPreset> findByIdAndOrganizationId(Integer id, Integer organizationId);
}
