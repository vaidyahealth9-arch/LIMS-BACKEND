package com.halo.lims.repository;

import com.halo.lims.model.DiagnosticReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface DiagnosticReportRepository extends JpaRepository<DiagnosticReport, Integer> {
	Optional<DiagnosticReport> findByServiceRequest_Id(Integer serviceRequestId);
	Optional<DiagnosticReport> findByLocalReportValue(String localReportValue);

	@Modifying
	@Query("UPDATE DiagnosticReport dr SET dr.reportGcsUrl = NULL WHERE dr.reportGcsUrl IS NOT NULL AND dr.serviceRequest.id IN (SELECT sr.id FROM ServiceRequest sr WHERE sr.patient.organization.id = :organizationId)")
	int clearCachedPdfUrlsByOrganizationId(@Param("organizationId") Integer organizationId);
}
