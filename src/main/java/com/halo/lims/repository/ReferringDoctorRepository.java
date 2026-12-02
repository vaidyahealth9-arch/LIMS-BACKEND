package com.halo.lims.repository;

import com.halo.lims.model.ReferringDoctor;
import com.halo.lims.model.Organization;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ReferringDoctorRepository extends JpaRepository<ReferringDoctor, Long> {
    List<ReferringDoctor> findByOrganization(Organization organization);
    List<ReferringDoctor> findByOrganizationAndIsActiveTrue(Organization organization);
    Optional<ReferringDoctor> findFirstByOrganizationAndDoctorNameIgnoreCase(Organization organization, String doctorName);
}
