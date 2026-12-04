package com.halo.lims.service;

import com.halo.lims.audit.AuditDiffUtil;
import com.halo.lims.dto.audit.AuditEventRequest;
import com.halo.lims.dto.specimen.SpecimenCreateRequest;
import com.halo.lims.dto.specimen.SpecimenResponse;
import com.halo.lims.dto.specimen.SpecimenUpdateRequest;
import com.halo.lims.model.*;
import com.halo.lims.repository.*;
import com.halo.lims.security.SecurityService;
import com.halo.lims.util.CodeGeneratorUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class SpecimenService {

    private final SpecimenRepository specimenRepository;
    private final ServiceRequestRepository serviceRequestRepository;
    private final PatientRepository patientRepository;
    private final SpecimenTypeRepository specimenTypeRepository;
    private final UnitRepository unitRepository;
    private final SecurityService securityService;
    private final BarcodeService barcodeService;
    private final ActivityAuditService activityAuditService;

    public SpecimenService(SpecimenRepository specimenRepository,
                           ServiceRequestRepository serviceRequestRepository,
                           PatientRepository patientRepository,
                           SpecimenTypeRepository specimenTypeRepository,
                           UnitRepository unitRepository,
                           SecurityService securityService, BarcodeService barcodeService,
                           ActivityAuditService activityAuditService) {
        this.specimenRepository = specimenRepository;
        this.serviceRequestRepository = serviceRequestRepository;
        this.patientRepository = patientRepository;
        this.specimenTypeRepository = specimenTypeRepository;
        this.unitRepository = unitRepository;
        this.securityService = securityService;
        this.barcodeService = barcodeService;
        this.activityAuditService = activityAuditService;
    }

    @Transactional
    public SpecimenResponse createSpecimenResponse(SpecimenCreateRequest request) {
        Specimen specimen = createSpecimen(request);
        return mapToSpecimenResponse(specimen);
    }

    @Transactional
    public Specimen createSpecimen(SpecimenCreateRequest request) {
        ServiceRequest serviceRequest = serviceRequestRepository.findById(request.getServiceRequestId())
                .orElseThrow(() -> new RuntimeException("Service Request not found with ID: " + request.getServiceRequestId()));
        SpecimenType specimenType = null;

        if (request.getSpecimenTypeId() != null) {
            specimenType = specimenTypeRepository.findById(request.getSpecimenTypeId())
                    .orElseThrow(() -> new RuntimeException("Specimen Type not found with ID: " + request.getSpecimenTypeId()));
        }
        Unit quantityUnit = null;
        if (request.getQuantityUnitId() != null) {
            quantityUnit = unitRepository.findById(request.getQuantityUnitId())
                    .orElseThrow(() -> new RuntimeException("Quantity Unit not found with ID: " + request.getQuantityUnitId()));
        }

        // --- Multi-tenancy check ---
        Integer organizationId = serviceRequest.getPatient().getOrganization().getId();
        if (!securityService.isUserInOrganization(organizationId)) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to create specimens for service requests in organization ID: " + organizationId);
        }
        // --- End multi-tenancy check ---

        String localSpecimenId = generateLocalSpecimenId();
        String barcodeImage = "";
        try {
            barcodeImage = barcodeService.generateBarcodeImageBase64(localSpecimenId);
        } catch (Exception e) {
            throw new RuntimeException("Error generating barcode", e);
        }

        Specimen specimen = Specimen.builder()
                .serviceRequest(serviceRequest)
                .patient(serviceRequest.getPatient()) // Patient comes from ServiceRequest for consistency
                .specimenType(specimenType)
                .collectionDate(request.getCollectionDate())
                .receivedDate(request.getReceivedDate())
                .status(request.getStatus())
                .containerId(request.getContainerId())
                .quantityValue(request.getQuantityValue())
                .quantityUnit(quantityUnit)
                .localSpecimenSystem("http://com.lims/specimen-id")
                .localSpecimenValue(localSpecimenId)
                .barcode(barcodeImage)
                .barcodeRegeneratedCount(0)
                .build();

        Specimen savedSpecimen = specimenRepository.save(specimen);
        activityAuditService.log(AuditEventRequest.builder()
                .organizationId(organizationId)
                .module("SPECIMEN")
                .actionCode("SPECIMEN_CREATED")
                .summary("Registered specimen " + savedSpecimen.getLocalSpecimenValue() + " for order " + serviceRequest.getLocalOrderValue())
                .severity("INFO")
                .entityType("Specimen")
                .entityId(String.valueOf(savedSpecimen.getId()))
                .entityDisplay(savedSpecimen.getLocalSpecimenValue())
                .parentEntityType("ServiceRequest")
                .parentEntityId(String.valueOf(serviceRequest.getId()))
                .build());
        return savedSpecimen;
    }

    @Transactional
    public SpecimenResponse updateSpecimen(Integer id, SpecimenUpdateRequest request) {
        Specimen specimen = specimenRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Specimen not found with ID: " + id));

        // --- Multi-tenancy check ---
        Integer organizationId = specimen.getPatient().getOrganization().getId();
        if (!securityService.isUserInOrganization(organizationId)) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to update specimens for organization ID: " + organizationId);
        }
        // --- End multi-tenancy check ---

        String oldStatus = specimen.getStatus();
        String oldContainer = specimen.getContainerId();

        if (request.getSpecimenTypeId() != null) {
            SpecimenType specimenType = specimenTypeRepository.findById(request.getSpecimenTypeId())
                    .orElseThrow(() -> new RuntimeException("Specimen Type not found with ID: " + request.getSpecimenTypeId()));
            specimen.setSpecimenType(specimenType);
        }
        if (request.getCollectionDate() != null) specimen.setCollectionDate(request.getCollectionDate());
        if (request.getReceivedDate() != null) specimen.setReceivedDate(request.getReceivedDate());
        if (request.getStatus() != null) specimen.setStatus(request.getStatus());
        if (request.getContainerId() != null) specimen.setContainerId(request.getContainerId());
        if (request.getQuantityValue() != null) specimen.setQuantityValue(request.getQuantityValue());
        if (request.getQuantityUnitId() != null) {
            Unit quantityUnit = unitRepository.findById(request.getQuantityUnitId())
                    .orElseThrow(() -> new RuntimeException("Quantity Unit not found with ID: " + request.getQuantityUnitId()));
            specimen.setQuantityUnit(quantityUnit);
        }

        Specimen updatedSpecimen = specimenRepository.save(specimen);
        String newStatus = updatedSpecimen.getStatus();
        String actionCode = resolveSpecimenActionCode(oldStatus, newStatus);
        String severity = "SPECIMEN_REJECTED".equals(actionCode) ? "SENSITIVE" : "INFO";

        activityAuditService.log(AuditEventRequest.builder()
                .organizationId(organizationId)
                .module("SPECIMEN")
                .actionCode(actionCode)
                .summary("Specimen " + updatedSpecimen.getLocalSpecimenValue() + " status: " + newStatus)
                .severity(severity)
                .entityType("Specimen")
                .entityId(String.valueOf(updatedSpecimen.getId()))
                .entityDisplay(updatedSpecimen.getLocalSpecimenValue())
                .parentEntityType("ServiceRequest")
                .parentEntityId(updatedSpecimen.getServiceRequest() != null ? String.valueOf(updatedSpecimen.getServiceRequest().getId()) : null)
                .changes(AuditDiffUtil.builder()
                        .field("status", oldStatus, newStatus)
                        .field("containerId", oldContainer, updatedSpecimen.getContainerId())
                        .build())
                .build());
        return mapToSpecimenResponse(updatedSpecimen);
    }

    private String resolveSpecimenActionCode(String oldStatus, String newStatus) {
        if (newStatus != null && !newStatus.equalsIgnoreCase(oldStatus)) {
            String lower = newStatus.toLowerCase();
            if (lower.contains("reject") || lower.contains("unsatisfactory")) return "SPECIMEN_REJECTED";
            if (lower.contains("collect")) return "SPECIMEN_COLLECTED";
            if (lower.contains("receiv") || lower.contains("available")) return "SPECIMEN_RECEIVED";
        }
        return "SPECIMEN_UPDATED";
    }

    @Transactional(readOnly = true)
    public SpecimenResponse getSpecimenById(Integer id) {
        Specimen specimen = specimenRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Specimen not found with ID: " + id));

        // --- Multi-tenancy check ---
        Integer organizationId = specimen.getPatient().getOrganization().getId();
        if (!securityService.isUserInOrganization(organizationId)) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to view specimens for organization ID: " + organizationId);
        }
        // --- End multi-tenancy check ---

        return mapToSpecimenResponse(specimen);
    }

    @Transactional(readOnly = true)
    public List<SpecimenResponse> getSpecimensByServiceRequest(Integer serviceRequestId) {
        ServiceRequest serviceRequest = serviceRequestRepository.findById(serviceRequestId)
                .orElseThrow(() -> new RuntimeException("Service Request not found with ID: " + serviceRequestId));

        // --- Multi-tenancy check ---
        Integer organizationId = serviceRequest.getPatient().getOrganization().getId();
        if (!securityService.isUserInOrganization(organizationId)) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to view specimens for service requests in organization ID: " + organizationId);
        }
        // --- End multi-tenancy check ---

        return specimenRepository.findByServiceRequest(serviceRequest).stream()
                .map(this::mapToSpecimenResponse)
                .collect(Collectors.toList());
    }

    private String generateLocalSpecimenId() {
        return CodeGeneratorUtil.shortCode("SP-");
    }

    private SpecimenResponse mapToSpecimenResponse(Specimen specimen) {
        SpecimenResponse response = new SpecimenResponse();
        response.setId(specimen.getId());
        response.setLocalSpecimenValue(specimen.getLocalSpecimenValue());
        response.setServiceRequestId(specimen.getServiceRequest().getId());
        response.setServiceRequestLocalValue(specimen.getServiceRequest().getLocalOrderValue());
        response.setPatientId(specimen.getPatient().getId());
        response.setPatientMrn(specimen.getPatient().getLocalMrnValue());
        if (specimen.getSpecimenType() != null) {
            response.setSpecimenTypeId(specimen.getSpecimenType().getId());
            response.setSpecimenTypeName(specimen.getSpecimenType().getName());
        }
        response.setCollectionDate(specimen.getCollectionDate());
        response.setReceivedDate(specimen.getReceivedDate());
        response.setStatus(specimen.getStatus());
        response.setContainerId(specimen.getContainerId());
        response.setBarcode(specimen.getBarcode());
        response.setQuantityValue(specimen.getQuantityValue());
        if (specimen.getQuantityUnit() != null) {
            response.setQuantityUnitId(specimen.getQuantityUnit().getId());
            response.setQuantityUnitName(specimen.getQuantityUnit().getName());
        }
        response.setOrganizationId(specimen.getPatient().getOrganization().getId());
        response.setCreatedAt(specimen.getCreatedAt());
        response.setUpdatedAt(specimen.getUpdatedAt());
        return response;
    }
}
