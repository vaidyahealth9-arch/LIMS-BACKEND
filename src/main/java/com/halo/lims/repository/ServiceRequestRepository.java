package com.halo.lims.repository;

import com.halo.lims.model.Encounter;
import com.halo.lims.model.Patient;
import com.halo.lims.model.ServiceRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ServiceRequestRepository extends JpaRepository<ServiceRequest, Integer>, JpaSpecificationExecutor<ServiceRequest> {
    Optional<ServiceRequest> findByLocalOrderValue(String localOrderValue);
    List<ServiceRequest> findByPatient(Patient patient);
    List<ServiceRequest> findByPatient_Id(Integer patientId);
    List<ServiceRequest> findByRequester_Id(Integer requesterId);
    List<ServiceRequest> findByEncounter_Id(Integer encounterId);
    List<ServiceRequest> findByEncounter(Encounter encounter);
    List<ServiceRequest> findByEncounterIn(List<Encounter> encounters);

    long countByPatient_OrganizationIdAndStatus(Integer organizationId, String status);

    List<ServiceRequest> findByPatient_OrganizationIdAndStatus(Integer organizationId, String status);

    @Query("SELECT COUNT(sr.id) FROM ServiceRequest sr " +
           "WHERE sr.patient.organization.id = :organizationId " +
           "AND sr.status = :status " +
           "AND LOWER(COALESCE(sr.priority, 'routine')) IN ('urgent', 'asap', 'stat')")
    long countUrgentByOrganizationAndStatus(@Param("organizationId") Integer organizationId, @Param("status") String status);

    @Query("SELECT COUNT(sr.id) FROM ServiceRequest sr " +
           "WHERE sr.patient.organization.id = :organizationId " +
           "AND sr.status = :status " +
           "AND sr.updatedAt BETWEEN :start AND :end")
    long countByOrganizationAndStatusAndUpdatedAtBetween(@Param("organizationId") Integer organizationId,
                                                         @Param("status") String status,
                                                         @Param("start") OffsetDateTime start,
                                                         @Param("end") OffsetDateTime end);

    @Query("SELECT sr FROM ServiceRequest sr " +
           "JOIN FETCH sr.patient p " +
           "WHERE p.organization.id = :organizationId " +
           "AND sr.status = :status " +
           "ORDER BY CASE WHEN LOWER(COALESCE(sr.priority, 'routine')) IN ('stat', 'asap', 'urgent') THEN 0 ELSE 1 END, sr.orderDate DESC")
    List<ServiceRequest> findRecentWorklistByOrganizationAndStatus(@Param("organizationId") Integer organizationId,
                                                                   @Param("status") String status,
                                                                   Pageable pageable);

    @Query(value = "SELECT COALESCE(AVG(EXTRACT(EPOCH FROM (obs.max_eff - sr.order_date)) / 3600.0), 0.0) " +
                   "FROM service_requests sr " +
                   "JOIN patients p ON p.id = sr.patient_id " +
                   "JOIN (SELECT service_request_id, MAX(effective_date_time) AS max_eff " +
                   "      FROM observations " +
                   "      GROUP BY service_request_id) obs ON obs.service_request_id = sr.id " +
                   "WHERE p.organization_id = :organizationId " +
                   "AND sr.status = :status " +
                   "AND sr.order_date >= :startDate",
           nativeQuery = true)
    Double findAverageTatHoursByOrganization(@Param("organizationId") Integer organizationId,
                                             @Param("status") String status,
                                             @Param("startDate") OffsetDateTime startDate);
}
