package com.halo.lims.repository;

import com.halo.lims.model.ServiceRequestTestRemark;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ServiceRequestTestRemarkRepository extends JpaRepository<ServiceRequestTestRemark, Integer> {
    List<ServiceRequestTestRemark> findByServiceRequestIdAndOrganizationId(Integer serviceRequestId, Integer organizationId);
    Optional<ServiceRequestTestRemark> findByServiceRequestIdAndTestIdAndOrganizationId(Integer serviceRequestId, Integer testId, Integer organizationId);
    void deleteByServiceRequestIdAndTestIdAndOrganizationId(Integer serviceRequestId, Integer testId, Integer organizationId);
}
