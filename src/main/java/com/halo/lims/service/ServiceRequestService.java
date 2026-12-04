package com.halo.lims.service;

import com.halo.lims.audit.AuditDiffUtil;
import com.halo.lims.constant.ServiceRequestStatus;
import com.halo.lims.dto.audit.AuditEventRequest;
import com.halo.lims.dto.PagedResponse;
import com.halo.lims.dto.serviceRequest.ServiceRequestCreateRequest;
import com.halo.lims.dto.serviceRequest.TestAnalytesResponse;
import com.halo.lims.dto.serviceRequest.TestSpecimenRequest;
import com.halo.lims.dto.specimen.SpecimenCreateRequest;
import com.halo.lims.dto.serviceRequest.ServiceRequestResponse;
import com.halo.lims.dto.serviceRequest.ServiceRequestUpdateRequest;
import com.halo.lims.model.*;
import com.halo.lims.dto.serviceRequest.AnalyteDetailResponse;
import com.halo.lims.model.compositeKeys.OrganizationTestAnalyteId;
import com.halo.lims.repository.*;
import com.halo.lims.security.SecurityService;
import com.halo.lims.util.CodeGeneratorUtil;
import com.halo.lims.util.DateRangeUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
public class ServiceRequestService {

    private final ServiceRequestRepository serviceRequestRepository;
    private final ServiceRequestItemRepository serviceRequestItemRepository; // For individual tests within a request
    private final PatientRepository patientRepository;
    private final PractitionerRepository practitionerRepository;
    private final EncounterRepository encounterRepository;
    private final TestRepository testRepository;
    private final OrganizationTestRepository organizationTestRepository; // For lab-specific test catalog
    private final OrganizationTestService organizationTestService;
    private final SecurityService securityService;
    private final TestAnalyteRepository testAnalyteRepository;
    private final ReferenceRangeRepository referenceRangeRepository;
    private final SpecimenService specimenService;
    private final OrganizationAnalyteInterpretationRuleService organizationAnalyteInterpretationRuleService;
    private final OrganizationTestAnalyteRepository organizationTestAnalyteRepository;
    private final OrganizationTestAnalyteMappingRepository organizationTestAnalyteMappingRepository;
    private final TestPackageRepository testPackageRepository;
    private final ActivityAuditService activityAuditService;

    public ServiceRequestService(ServiceRequestRepository serviceRequestRepository,
                                 ServiceRequestItemRepository serviceRequestItemRepository,
                                 PatientRepository patientRepository,
                                 PractitionerRepository practitionerRepository,
                                 EncounterRepository encounterRepository,
                                 TestRepository testRepository,
                                 OrganizationTestRepository organizationTestRepository,
                                 OrganizationTestService organizationTestService, SecurityService securityService, TestAnalyteRepository testAnalyteRepository, ReferenceRangeRepository referenceRangeRepository, SpecimenService specimenService,
                                 OrganizationAnalyteInterpretationRuleService organizationAnalyteInterpretationRuleService, OrganizationTestAnalyteRepository organizationTestAnalyteRepository, OrganizationTestAnalyteMappingRepository organizationTestAnalyteMappingRepository, TestPackageRepository testPackageRepository,
                                 ActivityAuditService activityAuditService) {
        this.serviceRequestRepository = serviceRequestRepository;
        this.serviceRequestItemRepository = serviceRequestItemRepository;
        this.patientRepository = patientRepository;
        this.practitionerRepository = practitionerRepository;
        this.encounterRepository = encounterRepository;
        this.testRepository = testRepository;
        this.organizationTestRepository = organizationTestRepository;
        this.organizationTestService = organizationTestService;
        this.securityService = securityService;
        this.testAnalyteRepository = testAnalyteRepository;
        this.referenceRangeRepository = referenceRangeRepository;
        this.specimenService = specimenService;
        this.organizationAnalyteInterpretationRuleService = organizationAnalyteInterpretationRuleService;
        this.organizationTestAnalyteRepository = organizationTestAnalyteRepository;
        this.organizationTestAnalyteMappingRepository = organizationTestAnalyteMappingRepository;
        this.testPackageRepository = testPackageRepository;
        this.activityAuditService = activityAuditService;
    }

    @Transactional
    public ServiceRequestResponse createServiceRequest(ServiceRequestCreateRequest request) {

        Practitioner requester = practitionerRepository.findById(request.getRequesterId())
                .orElseThrow(() -> new RuntimeException("Requester Practitioner not found with ID: " + request.getRequesterId()));
        Encounter encounter = null;
        Patient patient = null;
        if (request.getEncounterId() != null) {
            encounter = encounterRepository.findById(request.getEncounterId())
                    .orElseThrow(() -> new RuntimeException("Encounter not found with ID: " + request.getEncounterId()));
        }
        if(Objects.nonNull(encounter)){
            patient = encounter.getPatient();
        }
        else if(Objects.nonNull(request.getPatientId())){
            patient = patientRepository.findById(request.getPatientId())
                    .orElseThrow(() -> new RuntimeException("Patient not found with ID: " + request.getPatientId()));
        }

        if(Objects.isNull(patient)){
            throw new RuntimeException("Patient not found with given encounter / patient ID ");
        }


        // --- Multi-tenancy check ---
        Integer organizationId = patient.getOrganization().getId();
        if (!securityService.isUserInOrganization(organizationId)) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to create service requests for patients in organization ID: " + organizationId);
        }
        // Also check if requester belongs to the same organization, or is an external referring practitioner
        // For simplicity, assuming requester can be external, but patient's org defines context.
        // Or if requester is an internal user, check isUserInOrganization(requester.getOrganization().getId())
        // --- End multi-tenancy check ---

        ServiceRequest serviceRequest = ServiceRequest.builder()
                .patient(patient)
                .requester(requester)
                .encounter(encounter)
                .orderDate(OffsetDateTime.now())
                .status(request.getStatus().toLowerCase())
                .priority(request.getPriority())
                .localOrderSystem("http://com.lims/service-request-id")
                .localOrderValue(generateLocalServiceRequestId())
                .build();

        ServiceRequest savedServiceRequest = serviceRequestRepository.save(serviceRequest);

        // Add ServiceRequestItems (individual tests)
        List<ServiceRequestItem> items = new ArrayList<>();
        Map<Integer, List<String>> testSpecimenBarcodes = new HashMap<>();
        if (request.getTests() != null) {
            for (TestSpecimenRequest testSpecimenRequest : request.getTests()) {
                Test test = testRepository.findById(testSpecimenRequest.getTestId())
                        .orElseThrow(() -> new RuntimeException("Test not found with ID: " + testSpecimenRequest.getTestId()));

                // --- Lab-specific Test Catalog Check (CRITICAL) ---
                OrganizationTest orgTest = organizationTestService.getOrCreateOrganizationTest(organizationId, testSpecimenRequest.getTestId());
                if (!orgTest.getIsEnabled()) {
                    throw new IllegalArgumentException("Test '" + test.getTestName() + "' (ID: " + testSpecimenRequest.getTestId() + ") is disabled for organization ID: " + organizationId);
                }
                // --- End Lab-specific Test Catalog Check ---

                TestPackage testPackage = null;
                if (testSpecimenRequest.getPackageId() != null) {
                    testPackage = testPackageRepository.findById(testSpecimenRequest.getPackageId()).orElse(null);
                }
                ServiceRequestItem item = ServiceRequestItem.builder()
                        .serviceRequest(savedServiceRequest)
                        .test(test)
                        .testPackage(testPackage)
                        .status("requested")
                        .build();
                items.add(item);

                List<String> barcodes = new ArrayList<>();
                // Create specimens for this test
                for (int i = 0; i < testSpecimenRequest.getNumberOfSpecimens(); i++) {
                    SpecimenCreateRequest specimenCreateRequest = new SpecimenCreateRequest();
                    specimenCreateRequest.setServiceRequestId(savedServiceRequest.getId());
                    specimenCreateRequest.setSpecimenTypeId(testSpecimenRequest.getSpecimenTypeId());
                    specimenCreateRequest.setCollectionDate(OffsetDateTime.now()); // Defaulting collection date
                    specimenCreateRequest.setStatus("unavailable"); // Defaulting status
                    Specimen createdSpecimen = specimenService.createSpecimen(specimenCreateRequest);
                    barcodes.add(createdSpecimen.getBarcode());
                }
                testSpecimenBarcodes.put(test.getId(), barcodes);
            }
        }
        serviceRequestItemRepository.saveAll(items);

        activityAuditService.log(AuditEventRequest.builder()
                .organizationId(organizationId)
                .module("CLINICAL")
                .actionCode("ORDER_CREATED")
                .summary("Created order " + savedServiceRequest.getLocalOrderValue() + " with " + items.size() + " test(s)")
                .severity("INFO")
                .entityType("ServiceRequest")
                .entityId(String.valueOf(savedServiceRequest.getId()))
                .entityDisplay(savedServiceRequest.getLocalOrderValue())
                .parentEntityType("Patient")
                .parentEntityId(String.valueOf(patient.getId()))
                .metadata(Map.of(
                        "testCount", items.size(),
                        "priority", savedServiceRequest.getPriority() != null ? savedServiceRequest.getPriority() : "routine"
                ))
                .build());

        return mapToServiceRequestResponse(savedServiceRequest, testSpecimenBarcodes);
    }

    @Transactional
    public ServiceRequestResponse updateServiceRequest(Integer id, ServiceRequestUpdateRequest request) {
        ServiceRequest serviceRequest = serviceRequestRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Service Request not found with ID: " + id));

        // --- Multi-tenancy check ---
        Integer organizationId = serviceRequest.getPatient().getOrganization().getId();
        if (!securityService.isUserInOrganization(organizationId)) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to update service requests for patients in organization ID: " + organizationId);
        }
        // --- End multi-tenancy check ---

        String oldStatus = serviceRequest.getStatus();
        String oldPriority = serviceRequest.getPriority();

        // Prevent modification if cancelled
        if ("cancelled".equals(serviceRequest.getStatus())) {
            throw new IllegalStateException("Cannot update a cancelled service request.");
        }

        // If completed but adding tests, move back to active
        if ("completed".equals(serviceRequest.getStatus()) && request.getTests() != null && !request.getTests().isEmpty()) {
            serviceRequest.setStatus("active");
            log.info("ServiceRequest {} moved back to 'active' status because new tests are being added.", serviceRequest.getId());
        } else if ("completed".equals(serviceRequest.getStatus())) {
            throw new IllegalStateException("Cannot update a completed service request unless adding new tests.");
        }

        if (request.getRequesterId() != null) {
            Practitioner requester = practitionerRepository.findById(request.getRequesterId())
                    .orElseThrow(() -> new RuntimeException("Requester Practitioner not found with ID: " + request.getRequesterId()));
            serviceRequest.setRequester(requester);
        }
        if (request.getEncounterId() != null) {
            Encounter encounter = encounterRepository.findById(request.getEncounterId())
                    .orElseThrow(() -> new RuntimeException("Encounter not found with ID: " + request.getEncounterId()));
            if (!encounter.getPatient().getId().equals(serviceRequest.getPatient().getId())) {
                throw new IllegalArgumentException("Encounter does not belong to the specified patient.");
            }
            serviceRequest.setEncounter(encounter);
        }
        if (request.getStatus() != null) serviceRequest.setStatus(request.getStatus());
        if (request.getPriority() != null) serviceRequest.setPriority(request.getPriority());

        Map<Integer, List<String>> testSpecimenBarcodes = new HashMap<>();

        if (request.getTests() != null && !request.getTests().isEmpty()) {
            List<Integer> existingTestIds = serviceRequestItemRepository.findByServiceRequest(serviceRequest)
                    .stream()
                    .map(item -> item.getTest().getId())
                    .toList();

            List<TestSpecimenRequest> newTests = request.getTests().stream()
                    .filter(testSpecimenRequest -> !existingTestIds.contains(testSpecimenRequest.getTestId()))
                    .toList();

            if (!newTests.isEmpty()) {
                List<ServiceRequestItem> newItems = new ArrayList<>();
                for (TestSpecimenRequest testSpecimenRequest : newTests) {
                    Test test = testRepository.findById(testSpecimenRequest.getTestId())
                            .orElseThrow(() -> new RuntimeException("Test not found with ID: " + testSpecimenRequest.getTestId()));

                    OrganizationTest orgTest = organizationTestService.getOrCreateOrganizationTest(organizationId, testSpecimenRequest.getTestId());
                    if (!orgTest.getIsEnabled()) {
                        throw new IllegalArgumentException("Test '" + test.getTestName() + "' (ID: " + testSpecimenRequest.getTestId() + ") is disabled for organization ID: " + organizationId);
                    }

                    TestPackage testPackage = null;
                    if (testSpecimenRequest.getPackageId() != null) {
                        testPackage = testPackageRepository.findById(testSpecimenRequest.getPackageId()).orElse(null);
                    }
                    ServiceRequestItem item = ServiceRequestItem.builder()
                            .serviceRequest(serviceRequest)
                            .test(test)
                            .testPackage(testPackage)
                            .status("requested")
                            .build();
                    newItems.add(item);

                    List<String> barcodes = new ArrayList<>();
                    // Create specimens for this test
                    for (int i = 0; i < testSpecimenRequest.getNumberOfSpecimens(); i++) {
                        SpecimenCreateRequest specimenCreateRequest = new SpecimenCreateRequest();
                        specimenCreateRequest.setServiceRequestId(serviceRequest.getId());
                        specimenCreateRequest.setSpecimenTypeId(testSpecimenRequest.getSpecimenTypeId());
                        specimenCreateRequest.setCollectionDate(OffsetDateTime.now()); // Defaulting collection date
                        specimenCreateRequest.setStatus("unavailable"); // Defaulting status
                        Specimen createdSpecimen = specimenService.createSpecimen(specimenCreateRequest);
                        barcodes.add(createdSpecimen.getBarcode());
                    }
                    testSpecimenBarcodes.put(test.getId(), barcodes);
                }
                serviceRequestItemRepository.saveAll(newItems);

                // If the encounter was already APPROVED or COMPLETED, move it back to IN_PROGRESS
                // so the technician knows there is new work to do.
                Encounter encounter = serviceRequest.getEncounter();
                if (encounter != null) {
                    String encounterStatus = encounter.getStatus();
                    if ("approved".equalsIgnoreCase(encounterStatus) || "completed".equalsIgnoreCase(encounterStatus)) {
                        encounter.setStatus("in-progress");
                        encounterRepository.save(encounter);
                        log.info("Encounter {} moved back to 'in-progress' because new tests were added to ServiceRequest {}.", encounter.getId(), serviceRequest.getId());
                    }
                }
            }
        }

        ServiceRequest updatedServiceRequest = serviceRequestRepository.save(serviceRequest);

        boolean cancelled = "cancelled".equalsIgnoreCase(updatedServiceRequest.getStatus())
                && !"cancelled".equalsIgnoreCase(oldStatus);
        Map<String, Object> diff = AuditDiffUtil.builder()
                .field("status", oldStatus, updatedServiceRequest.getStatus())
                .field("priority", oldPriority, updatedServiceRequest.getPriority())
                .build();
        activityAuditService.log(AuditEventRequest.builder()
                .organizationId(organizationId)
                .module("CLINICAL")
                .actionCode(cancelled ? "ORDER_CANCELLED" : "ORDER_UPDATED")
                .summary((cancelled ? "Cancelled order " : "Updated order ") + updatedServiceRequest.getLocalOrderValue())
                .severity(cancelled ? "SENSITIVE" : "INFO")
                .entityType("ServiceRequest")
                .entityId(String.valueOf(updatedServiceRequest.getId()))
                .entityDisplay(updatedServiceRequest.getLocalOrderValue())
                .parentEntityType("Patient")
                .parentEntityId(String.valueOf(updatedServiceRequest.getPatient().getId()))
                .changes(diff)
                .metadata(!testSpecimenBarcodes.isEmpty() ? Map.of("addedTestsCount", testSpecimenBarcodes.size()) : null)
                .build());
        return mapToServiceRequestResponse(updatedServiceRequest, testSpecimenBarcodes);
    }

    @Transactional(readOnly = true)
    public ServiceRequestResponse getServiceRequestById(Integer id) {
        ServiceRequest serviceRequest = serviceRequestRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Service Request not found with ID: " + id));

        // --- Multi-tenancy check ---
        Integer organizationId = serviceRequest.getPatient().getOrganization().getId();
        if (!securityService.isUserInOrganization(organizationId)) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to view service requests for patients in organization ID: " + organizationId);
        }
        // --- End multi-tenancy check ---

        return mapToServiceRequestResponse(serviceRequest, java.util.Collections.emptyMap());
    }

    @Transactional(readOnly = true)
    public List<ServiceRequestResponse> getServiceRequestsByPatient(Integer patientId) {
        Patient patient = patientRepository.findById(patientId)
                .orElseThrow(() -> new RuntimeException("Patient not found with ID: " + patientId));

        // --- Multi-tenancy check ---
        Integer organizationId = patient.getOrganization().getId();
        if (!securityService.isUserInOrganization(organizationId)) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to view service requests for patients in organization ID: " + organizationId);
        }
        // --- End multi-tenancy check ---

        return serviceRequestRepository.findByPatient(patient).stream()
                .map(serviceRequest -> mapToServiceRequestResponse(serviceRequest, java.util.Collections.emptyMap()))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public PagedResponse<ServiceRequestResponse> getPendingServiceRequests(
            Integer orgId, LocalDate startDate, LocalDate endDate, int page, int size) {
        return getPendingServiceRequests(orgId, startDate, endDate, false, page, size);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ServiceRequestResponse> getPendingServiceRequests(
            Integer orgId, LocalDate startDate, LocalDate endDate, boolean includeClosed, int page, int size) {
        return getPendingServiceRequests(orgId, startDate, endDate, includeClosed, page, size, "orderDate", "DESC");
    }

    @Transactional(readOnly = true)
    public PagedResponse<ServiceRequestResponse> getPendingServiceRequests(
            Integer orgId, LocalDate startDate, LocalDate endDate, boolean includeClosed, int page, int size, String sortBy, String sortDir) {

        // --- Multi-tenancy check ---
        if (orgId != null && !securityService.isUserInOrganization(orgId)) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to view service requests for organization ID: " + orgId);
        }
        // If orgId is null, the specification will fetch for all orgs the user has access to.
        // This requires a more complex check, for now we assume orgId is mandatory if user is not an admin.
        // A better approach would be to get a list of user's orgs from SecurityService and add an IN clause.
        // --- End multi-tenancy check ---

        String mappedSortField = "orderDate";
        if ("name".equalsIgnoreCase(sortBy)) {
            mappedSortField = "patient.firstName";
        } else if ("status".equalsIgnoreCase(sortBy)) {
            mappedSortField = "status";
        }
        Sort.Direction direction = "ASC".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(page, size, Sort.by(direction, mappedSortField));

        Specification<ServiceRequest> spec = (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();

            if (!includeClosed) {
                predicates.add(cb.equal(root.get("status"), ServiceRequestStatus.ACTIVE.getCode()));
            }

            // Filter by organization
            if (orgId != null) {
                predicates.add(cb.equal(root.get("patient").get("organization").get("id"), orgId));
            }

            // Filter by date range
            if (startDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("orderDate"), DateRangeUtils.toStartOfDayUtc(startDate)));
            }
            if (endDate != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("orderDate"), DateRangeUtils.toEndOfDayUtc(endDate)));
            }

            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };

        Page<ServiceRequest> serviceRequestPage = serviceRequestRepository.findAll(spec, pageable);

        List<ServiceRequestResponse> serviceRequestResponses = serviceRequestPage.getContent().stream()
                .map(serviceRequest -> mapToServiceRequestResponse(serviceRequest, java.util.Collections.emptyMap()))
                .collect(Collectors.toList());

        return new PagedResponse<>(
                serviceRequestResponses,
                serviceRequestPage.getNumber(),
                serviceRequestPage.getSize(),
                (int) serviceRequestPage.getTotalElements(),
                serviceRequestPage.getTotalPages()
        );
    }

    private String generateLocalServiceRequestId() {
        return CodeGeneratorUtil.shortCode("SR-");
    }

    private ServiceRequestResponse mapToServiceRequestResponse(ServiceRequest serviceRequest, Map<Integer, List<String>> testSpecimenBarcodes) {
        ServiceRequestResponse response = new ServiceRequestResponse();
        response.setId(serviceRequest.getId());
        response.setLocalOrderValue(serviceRequest.getLocalOrderValue());
        response.setPatientId(serviceRequest.getPatient().getId());
        response.setPatientMrn(serviceRequest.getPatient().getLocalMrnValue());
        response.setPatientName(serviceRequest.getPatient().getFirstName() + " " + serviceRequest.getPatient().getLastName());
        response.setRequesterId(serviceRequest.getRequester().getId());
        response.setRequesterName(serviceRequest.getRequester().getFirstName() + " " + serviceRequest.getRequester().getLastName());
        if (serviceRequest.getEncounter() != null) {
            response.setEncounterId(serviceRequest.getEncounter().getId());
            response.setEncounterLocalValue(serviceRequest.getEncounter().getLocalEncounterValue());
        }
        response.setOrderDate(serviceRequest.getOrderDate());
        response.setStatus(serviceRequest.getStatus());
        response.setPriority(serviceRequest.getPriority());
        response.setOrganizationId(serviceRequest.getPatient().getOrganization().getId());
        response.setOrganizationName(serviceRequest.getPatient().getOrganization().getOrganizationName());

        List<ServiceRequestResponse.TestDetailsResponse> requestedTests = serviceRequestItemRepository.findByServiceRequest(serviceRequest).stream()
                .map(item -> {
                    ServiceRequestResponse.TestDetailsResponse testDetails = new ServiceRequestResponse.TestDetailsResponse();
                    testDetails.setTestId(item.getTest().getId());
                    testDetails.setTestLocalCode(item.getTest().getLocalCode());
                    testDetails.setTestName(item.getTest().getTestName());
                    testDetails.setStatus(item.getStatus());
                    testDetails.setSpecimenBarcodes(testSpecimenBarcodes.get(item.getTest().getId()));

                    // Fetch the price at the time of order from OrganizationTest if available
                    BigDecimal price = organizationTestRepository.findByOrganization_IdAndTest_Id(serviceRequest.getPatient().getOrganization().getId(), item.getTest().getId())
                            .map(OrganizationTest::getPrice)
                            .orElse(null); // Or default price if not found
                    testDetails.setPrice(price);
                    return testDetails;
                })
                .collect(Collectors.toList());
        response.setRequestedTests(requestedTests);

        response.setCreatedAt(serviceRequest.getCreatedAt());
        response.setUpdatedAt(serviceRequest.getUpdatedAt());
        return response;
    }

    @Transactional(readOnly = true)
    public List<TestAnalytesResponse> getServiceRequestAnalytes(Integer serviceRequestId) {
        ServiceRequest serviceRequest = serviceRequestRepository.findById(serviceRequestId)
                .orElseThrow(() -> new RuntimeException("Service Request not found with ID: " + serviceRequestId));

        // --- Multi-tenancy check ---
        Integer organizationId = serviceRequest.getPatient().getOrganization().getId();
        if (!securityService.isUserInOrganization(organizationId)) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to view service requests for patients in organization ID: " + organizationId);
        }
        // --- End multi-tenancy check ---

        List<ServiceRequestItem> items = serviceRequestItemRepository.findByServiceRequest(serviceRequest);

        return items.stream()
                .map(item -> {
                    Test test = item.getTest();
                    List<OrganizationTestAnalyteMapping> explicitMappings = organizationTestAnalyteMappingRepository
                            .findByOrganizationIdAndTestIdOrderByDisplayOrderAsc(organizationId, test.getId());
                    List<TestAnalyte> analytes = explicitMappings.isEmpty()
                            ? testAnalyteRepository.findByParentTestId(test.getId())
                            : explicitMappings.stream()
                                    .map(OrganizationTestAnalyteMapping::getTestAnalyte)
                                    .collect(Collectors.toList());

                    List<AnalyteDetailResponse> analyteDetailsList = analytes.stream()
                            .map(analyte -> {
                                OrganizationTestAnalyteId orgAnalyteId = new OrganizationTestAnalyteId(organizationId, analyte.getId());
                                Optional<OrganizationTestAnalyte> orgTestAnalyteOpt = organizationTestAnalyteRepository.findById(orgAnalyteId);

                                AnalyteDetailResponse analyteDetails = new AnalyteDetailResponse();
                                analyteDetails.setAnalyteId(analyte.getId());
                                analyteDetails.setAnalyteName(analyte.getAnalyteName());
                                if (analyte.getUnit() != null) {
                                    analyteDetails.setUnit(analyte.getUnit().getName());
                                }

                                referenceRangeRepository.findByAnalyteId(analyte.getId()).stream()
                                        .findFirst()
                                        .ifPresent(referenceRange -> analyteDetails.setReferenceRange(referenceRange.getTextRange()));

                                if (orgTestAnalyteOpt.isPresent()) {
                                    OrganizationTestAnalyte orgTestAnalyte = orgTestAnalyteOpt.get();
                                    analyteDetails.setResultType(orgTestAnalyte.getResultType());
                                    analyteDetails.setDecimalPlaces(orgTestAnalyte.getDecimalPlaces());
                                    if (analyteDetails.getReferenceRange() == null || analyteDetails.getReferenceRange().isBlank()) {
                                        analyteDetails.setReferenceRange(orgTestAnalyte.getBiologicalRefInterval());
                                    }
                                    analyteDetails.setBiologicalRefInterval(orgTestAnalyte.getBiologicalRefInterval());
                                } else {
                                    analyteDetails.setResultType(analyte.getResultType());
                                    analyteDetails.setDecimalPlaces(analyte.getDecimalPlaces());
                                    if (analyteDetails.getReferenceRange() == null || analyteDetails.getReferenceRange().isBlank()) {
                                        analyteDetails.setReferenceRange(analyte.getBiologicalRefInterval());
                                    }
                                    analyteDetails.setBiologicalRefInterval(analyte.getBiologicalRefInterval());
                                }

                                analyteDetails.setInterpretationRule(organizationAnalyteInterpretationRuleService.getInterpretationRule(organizationId, analyte.getId()));
                                return analyteDetails;
                            })
                            .collect(Collectors.toList());

                    return TestAnalytesResponse.builder()
                            .testId(test.getId())
                            .testName(test.getTestName())
                            .analytes(analyteDetailsList)
                            .build();
                })
                .collect(Collectors.toList());
    }
}