package com.halo.lims.repository;

import com.halo.lims.model.TestPackage;
import com.halo.lims.model.Organization;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TestPackageRepository extends JpaRepository<TestPackage, Long> {
    List<TestPackage> findByOrganization(Organization organization);
    List<TestPackage> findByOrganizationAndIsActiveTrue(Organization organization);
    Optional<TestPackage> findByPackageCodeAndOrganization(String packageCode, Organization organization);
    boolean existsByOrganizationAndPackageCode(Organization organization, String packageCode);
}
