package com.halo.lims.service;

import com.halo.lims.audit.AuditDiffUtil;
import com.halo.lims.dto.audit.AuditEventRequest;
import com.halo.lims.dto.billing.*;
import com.halo.lims.dto.PagedResponse;
import com.halo.lims.dto.serviceRequest.ServiceRequestResponse;
import com.halo.lims.model.*;
import com.halo.lims.repository.*;
import com.halo.lims.security.AesGcmEncryptionUtil;
import com.halo.lims.security.SecurityService;
import com.halo.lims.service.IdentifierGenerationService;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import org.apache.commons.lang3.StringUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.Set;
import java.util.HashSet;

@Service
public class BillingService {

    private final BillRepository billRepository;
    private final EncounterRepository encounterRepository;
    private final ServiceRequestRepository serviceRequestRepository;
    private final ServiceRequestItemRepository serviceRequestItemRepository;
    private final OrganizationTestRepository organizationTestRepository;
    private final OrganizationRepository organizationRepository;
    private final SecurityService securityService;
    private final AesGcmEncryptionUtil aesGcmEncryptionUtil; // For PII decryption
    private final IdentifierGenerationService identifierGenerationService;
    private final BillLineItemRepository billLineItemRepository;
    private final BillPaymentRepository billPaymentRepository;
    private final ActivityAuditService activityAuditService;

    public BillingService(BillRepository billRepository,
                          EncounterRepository encounterRepository,
                          ServiceRequestRepository serviceRequestRepository,
                          ServiceRequestItemRepository serviceRequestItemRepository,
                          OrganizationTestRepository organizationTestRepository, OrganizationRepository organizationRepository,
                          SecurityService securityService,
                          AesGcmEncryptionUtil aesGcmEncryptionUtil,
                          IdentifierGenerationService identifierGenerationService,
                          BillLineItemRepository billLineItemRepository,
                          BillPaymentRepository billPaymentRepository,
                          ActivityAuditService activityAuditService) {
        this.billRepository = billRepository;
        this.encounterRepository = encounterRepository;
        this.serviceRequestRepository = serviceRequestRepository;
        this.serviceRequestItemRepository = serviceRequestItemRepository;
        this.organizationTestRepository = organizationTestRepository;
        this.organizationRepository = organizationRepository;
        this.securityService = securityService;
        this.aesGcmEncryptionUtil = aesGcmEncryptionUtil;
        this.identifierGenerationService = identifierGenerationService;
        this.billLineItemRepository = billLineItemRepository;
        this.billPaymentRepository = billPaymentRepository;
        this.activityAuditService = activityAuditService;
    }

    /**
     * Creates a new bill for an encounter, covering specified service requests.
     * @param request The DTO containing bill details.
     * @return The created BillResponse.
     */
    @Transactional
    public BillResponse createBill(BillCreateRequest request) {
        Encounter encounter = encounterRepository.findById(request.getEncounterId())
                .orElseThrow(() -> new RuntimeException("Encounter not found with ID: " + request.getEncounterId()));

        Patient patient = encounter.getPatient();
        Organization organization = patient.getOrganization();

        // --- Multi-tenancy check ---
        if (!securityService.isUserInOrganization(organization.getId())) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to create bills for organization ID: " + organization.getId());
        }
        // --- End multi-tenancy check ---

        List<ServiceRequest> serviceRequests = serviceRequestRepository.findAllById(request.getServiceRequestIds());
        if (serviceRequests.size() != request.getServiceRequestIds().size()) {
            throw new RuntimeException("One or more Service Requests not found.");
        }

        List<Bill> existingBills = billRepository.findByEncounterOrderByCreatedAtAsc(encounter);
        Bill bill = existingBills.isEmpty() ? null : existingBills.get(0);
        boolean updatingExistingBill = bill != null;

        BigDecimal totalAmount = BigDecimal.ZERO;

        // Batch fetch all items and test prices to avoid N+1 queries
        List<ServiceRequestItem> allItems = serviceRequestItemRepository.findByServiceRequestIn(serviceRequests);
        List<Integer> testIds = allItems.stream()
                .map(item -> item.getTest().getId())
                .distinct()
                .toList();

        Map<Integer, OrganizationTest> orgTestMap = organizationTestRepository.findByOrganization_IdAndTest_IdIn(organization.getId(), testIds)
                .stream()
                .collect(Collectors.toMap(ot -> ot.getTest().getId(), ot -> ot));

        List<BillLineItem> snapshotLineItems = new ArrayList<>();
        Set<Long> completePackageIds = findCompletePackageIds(allItems);
        Set<Long> processedPackageIds = new HashSet<>();
        for (ServiceRequest sr : serviceRequests) {
            if (!sr.getPatient().getId().equals(patient.getId())) {
                throw new IllegalArgumentException("Service Request " + sr.getId() + " does not belong to patient " + patient.getId());
            }
            if (!sr.getEncounter().getId().equals(encounter.getId())) {
                throw new IllegalArgumentException("Service Request " + sr.getId() + " does not belong to encounter " + encounter.getId());
            }

            List<ServiceRequestItem> srItems = allItems.stream()
                    .filter(item -> item.getServiceRequest().getId().equals(sr.getId()))
                    .toList();

            for (ServiceRequestItem item : srItems) {
                if (item.getTestPackage() != null && completePackageIds.contains(item.getTestPackage().getId())) {
                    Long pkgId = item.getTestPackage().getId();
                    if (!processedPackageIds.contains(pkgId)) {
                        processedPackageIds.add(pkgId);
                        BigDecimal pkgPrice = item.getTestPackage().getPrice() != null ? item.getTestPackage().getPrice() : BigDecimal.ZERO;
                        totalAmount = totalAmount.add(pkgPrice);
                        snapshotLineItems.add(BillLineItem.builder()
                                .serviceRequestId(sr.getId())
                                .sourceType("PACKAGE")
                                .sourceId(pkgId)
                                .itemNameSnapshot(item.getTestPackage().getPackageName())
                                .unitPriceSnapshot(pkgPrice)
                                .quantity(1)
                                .lineTotalSnapshot(pkgPrice)
                                .build());
                    }
                } else {
                    OrganizationTest orgTest = orgTestMap.get(item.getTest().getId());
                    if (orgTest == null) {
                        throw new RuntimeException("Test '" + item.getTest().getTestName() + "' is not configured for organization " + organization.getOrganizationName());
                    }
                    if (!orgTest.getIsEnabled()) {
                        throw new IllegalArgumentException("Test '" + item.getTest().getTestName() + "' is disabled for organization " + organization.getOrganizationName());
                    }
                    BigDecimal itemPrice = orgTest.getPrice() != null ? orgTest.getPrice() : BigDecimal.ZERO;
                    totalAmount = totalAmount.add(itemPrice);
                    snapshotLineItems.add(BillLineItem.builder()
                            .serviceRequestId(sr.getId())
                            .sourceType("TEST")
                            .sourceId(item.getTest().getId().longValue())
                            .itemNameSnapshot(item.getTest().getTestName())
                            .unitPriceSnapshot(itemPrice)
                            .quantity(1)
                            .lineTotalSnapshot(itemPrice)
                            .build());
                }
            }
        }

        // Apply discount (supports percentage or flat currency amount)
        String discountType = request.getDiscountType() != null
                ? request.getDiscountType().trim().toUpperCase()
                : "PERCENT";
        BigDecimal discountPercentage;
        BigDecimal discountAmount;
        if ("AMOUNT".equals(discountType) && request.getDiscountAmount() != null) {
            discountAmount = request.getDiscountAmount().setScale(2, RoundingMode.HALF_UP);
            if (discountAmount.compareTo(BigDecimal.ZERO) < 0 || discountAmount.compareTo(totalAmount) > 0) {
                throw new IllegalArgumentException("Discount amount must be between 0 and the total amount.");
            }
            discountPercentage = totalAmount.compareTo(BigDecimal.ZERO) > 0
                    ? discountAmount.multiply(new BigDecimal("100")).divide(totalAmount, 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
        } else {
            discountPercentage = request.getDiscountPercentage() != null ? request.getDiscountPercentage() : BigDecimal.ZERO;
            if (discountPercentage.compareTo(BigDecimal.ZERO) < 0 || discountPercentage.compareTo(new BigDecimal("100")) > 0) {
                throw new IllegalArgumentException("Discount percentage must be between 0 and 100.");
            }
            discountAmount = totalAmount.multiply(discountPercentage).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        }
        BigDecimal netAmount = totalAmount.subtract(discountAmount).setScale(2, RoundingMode.HALF_UP);

        BigDecimal initialPaidAmount;
        if (bill != null) {
            initialPaidAmount = bill.getPaidAmount() != null ? bill.getPaidAmount() : BigDecimal.ZERO;
        } else {
            initialPaidAmount = request.getInitialPaidAmount() != null ? request.getInitialPaidAmount() : BigDecimal.ZERO;
        }
        if (!updatingExistingBill && initialPaidAmount.compareTo(netAmount) > 0) {
            throw new IllegalArgumentException("Initial paid amount cannot exceed net amount.");
        }
        if (updatingExistingBill && initialPaidAmount.compareTo(netAmount) > 0) {
            throw new IllegalStateException("Existing paid amount exceeds the recalculated net amount. Please review the payment before updating the bill.");
        }
        BigDecimal dueAmount = netAmount.subtract(initialPaidAmount).setScale(2, RoundingMode.HALF_UP);

        String status;
        String paymentMethod = bill != null ? bill.getPaymentMethod() : request.getInitialPaymentMethod();
        if (dueAmount.compareTo(BigDecimal.ZERO) == 0) {
            status = "PAID";
            paymentMethod = paymentMethod != null ? paymentMethod : "NONE"; // If full amount paid but method not specified
        } else if (initialPaidAmount.compareTo(BigDecimal.ZERO) > 0) {
            status = "PARTIALLY_PAID";
            paymentMethod = paymentMethod != null ? paymentMethod : "NONE";
        } else {
            status = "DUE";
            paymentMethod = "NONE";
        }

        if (bill == null) {
            bill = Bill.builder()
                .invoiceNumber(identifierGenerationService.generateBillValue(organization.getId(), 3))
                .invoiceDate(OffsetDateTime.now())
                .encounter(encounter)
                .patient(patient)
                .organization(organization)
                .build();
        }

        bill.setDueDate(request.getDueDate()); // Can be null
        bill.setTotalAmount(totalAmount);
        bill.setDiscountPercentage(discountPercentage);
        bill.setDiscountAmount(discountAmount);
        bill.setNetAmount(netAmount);
        bill.setPaidAmount(initialPaidAmount);
        bill.setDueAmount(dueAmount);
        bill.setStatus(status);
        bill.setPaymentMethod(paymentMethod);
        OffsetDateTime paymentDate = bill.getPaymentDate();
        if (paymentDate == null && initialPaidAmount.compareTo(BigDecimal.ZERO) > 0) {
            paymentDate = OffsetDateTime.now();
        }
        bill.setPaymentDate(paymentDate);
        bill.setNotes(request.getNotes());

        Bill savedBill = billRepository.save(bill);
        if (billLineItemRepository != null) {
            billLineItemRepository.deleteByBillId(savedBill.getId());
            for (BillLineItem li : snapshotLineItems) {
                li.setBill(savedBill);
            }
            billLineItemRepository.saveAll(snapshotLineItems);
        }
        if (!updatingExistingBill && initialPaidAmount.compareTo(BigDecimal.ZERO) > 0) {
            recordBillPaymentTransaction(savedBill, initialPaidAmount, paymentMethod, paymentDate, request.getNotes());
        }
        boolean hasDiscount = savedBill.getDiscountAmount() != null && savedBill.getDiscountAmount().compareTo(BigDecimal.ZERO) > 0;
        activityAuditService.log(AuditEventRequest.builder()
                .organizationId(organization.getId())
                .module("BILLING")
                .actionCode("BILL_CREATED")
                .summary("Created invoice " + savedBill.getInvoiceNumber() + " (Net: " + savedBill.getNetAmount() + ")")
                .severity(hasDiscount ? "SENSITIVE" : "INFO")
                .entityType("Bill")
                .entityId(String.valueOf(savedBill.getId()))
                .entityDisplay(savedBill.getInvoiceNumber())
                .parentEntityType("Patient")
                .parentEntityId(String.valueOf(patient.getId()))
                .metadata(Map.of(
                        "netAmount", savedBill.getNetAmount(),
                        "discountAmount", savedBill.getDiscountAmount() != null ? savedBill.getDiscountAmount() : BigDecimal.ZERO,
                        "paidAmount", savedBill.getPaidAmount(),
                        "status", savedBill.getStatus()
                ))
                .build());
        return mapToBillResponse(savedBill);
    }

    /**
     * Records a payment against an existing bill.
     * @param billId The ID of the bill to update.
     * @param request The DTO containing payment details.
     * @return The updated BillResponse.
     */
    @Transactional
    public BillResponse recordPayment(Integer billId, BillPaymentRequest request) {
        Bill bill = billRepository.findById(billId)
                .orElseThrow(() -> new RuntimeException("Bill not found with ID: " + billId));

        // --- Multi-tenancy check ---
        if (!securityService.isUserInOrganization(bill.getOrganization().getId())) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to record payments for organization ID: " + bill.getOrganization().getId());
        }
        // --- End multi-tenancy check ---

        if (bill.getStatus().equals("PAID")) {
            throw new IllegalStateException("Bill is already fully paid.");
        }
        if (bill.getStatus().equals("CANCELLED")) {
            throw new IllegalStateException("Cannot record payment for a cancelled bill.");
        }

        BigDecimal newPaidAmount = bill.getPaidAmount().add(request.getAmountPaid()).setScale(2, RoundingMode.HALF_UP);
        if (newPaidAmount.compareTo(bill.getNetAmount()) > 0) {
            throw new IllegalArgumentException("Amount paid exceeds the outstanding amount. Outstanding: " + bill.getDueAmount());
        }

        OffsetDateTime effectivePaymentDate = request.getPaymentDate() != null ? request.getPaymentDate() : OffsetDateTime.now();
        String oldStatus = bill.getStatus();
        BigDecimal oldPaidAmount = bill.getPaidAmount();
        BigDecimal oldDueAmount = bill.getDueAmount();
        bill.setPaidAmount(newPaidAmount);
        bill.setDueAmount(bill.getNetAmount().subtract(newPaidAmount).setScale(2, RoundingMode.HALF_UP));
        bill.setPaymentMethod(request.getPaymentMethod()); // Updates to the last payment method
        bill.setPaymentDate(effectivePaymentDate);

        if (bill.getDueAmount().compareTo(BigDecimal.ZERO) == 0) {
            bill.setStatus("PAID");
        } else {
            bill.setStatus("PARTIALLY_PAID");
        }

        Bill updatedBill = billRepository.save(bill);
        recordBillPaymentTransaction(updatedBill, request.getAmountPaid(), request.getPaymentMethod(), effectivePaymentDate, null);
        activityAuditService.log(AuditEventRequest.builder()
                .organizationId(updatedBill.getOrganization().getId())
                .module("BILLING")
                .actionCode("PAYMENT_RECORDED")
                .summary("Recorded payment of " + request.getAmountPaid() + " on invoice " + updatedBill.getInvoiceNumber())
                .severity("INFO")
                .entityType("Bill")
                .entityId(String.valueOf(updatedBill.getId()))
                .entityDisplay(updatedBill.getInvoiceNumber())
                .parentEntityType("Patient")
                .parentEntityId(String.valueOf(updatedBill.getPatient().getId()))
                .changes(AuditDiffUtil.builder()
                        .field("status", oldStatus, updatedBill.getStatus())
                        .field("paidAmount", oldPaidAmount, updatedBill.getPaidAmount())
                        .field("dueAmount", oldDueAmount, updatedBill.getDueAmount())
                        .build())
                .metadata(Map.of(
                        "amountPaid", request.getAmountPaid(),
                        "paymentMethod", request.getPaymentMethod() != null ? request.getPaymentMethod() : "CASH"
                ))
                .build());
        return mapToBillResponse(updatedBill);
    }

    private void recordBillPaymentTransaction(Bill bill, BigDecimal amount, String paymentMethod, OffsetDateTime paymentDate, String notes) {
        if (billPaymentRepository == null || amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        long existingCount = billPaymentRepository.countByBillId(bill.getId());
        BillPayment payment = new BillPayment();
        payment.setBill(bill);
        payment.setOrganization(bill.getOrganization());
        payment.setReceiptNumber(bill.getInvoiceNumber() + "-P" + (existingCount + 1));
        payment.setAmount(amount.setScale(2, RoundingMode.HALF_UP));
        payment.setPaymentMethod(paymentMethod != null && !paymentMethod.isBlank() ? paymentMethod : "CASH");
        payment.setPaymentDate(paymentDate != null ? paymentDate : OffsetDateTime.now());
        payment.setNotes(notes);
        billPaymentRepository.save(payment);
    }

    @Transactional
    public BillResponse syncBillWithEncounter(Integer encounterId) {
        Encounter encounter = encounterRepository.findById(encounterId)
                .orElseThrow(() -> new RuntimeException("Encounter not found with ID: " + encounterId));
        
        if (!securityService.isUserInOrganization(encounter.getPatient().getOrganization().getId())) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized");
        }

        List<Bill> bills = billRepository.findByEncounterOrderByCreatedAtAsc(encounter);
        if (bills.isEmpty()) {
            throw new RuntimeException("No bill found to sync.");
        }
        
        Bill bill = bills.get(0); // sync the first/main bill
        Organization organization = encounter.getPatient().getOrganization();
        
        List<ServiceRequest> serviceRequests = serviceRequestRepository.findByEncounter(encounter);
        BigDecimal newTotalAmount = BigDecimal.ZERO;

        List<ServiceRequestItem> allItems = serviceRequestItemRepository.findByServiceRequestIn(serviceRequests);
        List<Integer> testIds = allItems.stream().map(i -> i.getTest().getId()).distinct().toList();
        Map<Integer, OrganizationTest> orgTestMap = organizationTestRepository.findByOrganization_IdAndTest_IdIn(organization.getId(), testIds)
                .stream().collect(Collectors.toMap(ot -> ot.getTest().getId(), ot -> ot));

        Set<Long> completePackageIds = findCompletePackageIds(allItems);
        Set<Long> processedUpdatePackageIds = new HashSet<>();
        for (ServiceRequest sr : serviceRequests) {
            List<ServiceRequestItem> srItems = allItems.stream()
                    .filter(i -> i.getServiceRequest().getId().equals(sr.getId())).toList();
            for (ServiceRequestItem item : srItems) {
                if (item.getTestPackage() != null && completePackageIds.contains(item.getTestPackage().getId())) {
                    Long pkgId = item.getTestPackage().getId();
                    if (!processedUpdatePackageIds.contains(pkgId)) {
                        processedUpdatePackageIds.add(pkgId);
                        BigDecimal pkgPrice = item.getTestPackage().getPrice() != null ? item.getTestPackage().getPrice() : BigDecimal.ZERO;
                        newTotalAmount = newTotalAmount.add(pkgPrice);
                    }
                } else {
                    OrganizationTest orgTest = orgTestMap.get(item.getTest().getId());
                    if (orgTest == null) throw new RuntimeException("Test '" + item.getTest().getTestName() + "' not configured");
                    BigDecimal itemPrice = orgTest.getPrice() != null ? orgTest.getPrice() : BigDecimal.ZERO;
                    newTotalAmount = newTotalAmount.add(itemPrice);
                }
            }
        }
        
        BigDecimal discountPercentage = bill.getDiscountPercentage() != null ? bill.getDiscountPercentage() : BigDecimal.ZERO;
        if (discountPercentage.compareTo(BigDecimal.ZERO) < 0 || discountPercentage.compareTo(new BigDecimal("100")) > 0) {
            discountPercentage = BigDecimal.ZERO;
        }
        BigDecimal discountAmount = newTotalAmount.multiply(discountPercentage).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        BigDecimal newNetAmount = newTotalAmount.subtract(discountAmount).setScale(2, RoundingMode.HALF_UP);

        BigDecimal paidAmount = bill.getPaidAmount() != null ? bill.getPaidAmount() : BigDecimal.ZERO;
        if (paidAmount.compareTo(newNetAmount) > 0) {
            throw new IllegalStateException("Existing paid amount exceeds the recalculated net amount. Please process a refund before removing paid items.");
        }

        bill.setTotalAmount(newTotalAmount);
        bill.setDiscountAmount(discountAmount);
        bill.setNetAmount(newNetAmount);

        BigDecimal newDueAmount = newNetAmount.subtract(paidAmount).setScale(2, RoundingMode.HALF_UP);
        bill.setDueAmount(newDueAmount);
        
        if (newDueAmount.compareTo(BigDecimal.ZERO) <= 0) {
            bill.setStatus("PAID");
        } else if (bill.getPaidAmount().compareTo(BigDecimal.ZERO) > 0) {
            bill.setStatus("PARTIALLY_PAID");
        } else {
            bill.setStatus("DUE");
        }
        
        Bill savedBill = billRepository.save(bill);
        return mapToBillResponse(savedBill);
    }

    @Transactional(readOnly = true)
    public BillResponse getBillById(Integer id) {
        Bill bill = billRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Bill not found with ID: " + id));

        // --- Multi-tenancy check ---
        if (!securityService.isUserInOrganization(bill.getOrganization().getId())) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to view bills for organization ID: " + bill.getOrganization().getId());
        }
        // --- End multi-tenancy check ---

        return mapToBillResponse(bill);
    }

    @Transactional(readOnly = true)
    public List<BillResponse> getBillsByEncounter(Integer encounterId) {
        Encounter encounter = encounterRepository.findById(encounterId)
                .orElseThrow(() -> new RuntimeException("Encounter not found with ID: " + encounterId));

        // --- Multi-tenancy check ---
        if (!securityService.isUserInOrganization(encounter.getPatient().getOrganization().getId())) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to view bills for organization ID: " + encounter.getPatient().getOrganization().getId());
        }
        // --- End multi-tenancy check ---

        return billRepository.findByEncounterOrderByCreatedAtAsc(encounter).stream()
                .map(this::mapToBillResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<BillResponse> getBillsByOrganization(Integer organizationId, String status) {
        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new RuntimeException("Organization not found with ID: " + organizationId));

        // --- Multi-tenancy check ---
        if (!securityService.isUserInOrganization(organizationId)) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to view bills for organization ID: " + organizationId);
        }
        // --- End multi-tenancy check ---

        List<Bill> bills;
        if (status != null && !status.isEmpty()) {
            bills = billRepository.findByOrganization_IdAndStatus(organizationId, status);
        } else {
            bills = billRepository.findByOrganization(organization);
        }

        return bills.stream()
                .map(this::mapToBillResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public BillableDetailsResponse getBillableDetailsForEncounter(Integer encounterId) {
        Encounter encounter = encounterRepository.findById(encounterId)
                .orElseThrow(() -> new RuntimeException("Encounter not found with ID: " + encounterId));

        Organization organization = encounter.getPatient().getOrganization();

        // --- Multi-tenancy check ---
        if (!securityService.isUserInOrganization(organization.getId())) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized for organization ID: " + organization.getId());
        }
        // --- End multi-tenancy check ---

        List<ServiceRequest> serviceRequests = serviceRequestRepository.findByEncounter(encounter);
        List<ServiceRequestItem> allItems = serviceRequestItemRepository.findByServiceRequestIn(serviceRequests);
        List<Integer> testIds = allItems.stream().map(i -> i.getTest().getId()).distinct().toList();
        Map<Integer, OrganizationTest> orgTestMap = organizationTestRepository.findByOrganization_IdAndTest_IdIn(organization.getId(), testIds)
                .stream().collect(Collectors.toMap(ot -> ot.getTest().getId(), ot -> ot));

        Set<Long> completePackageIds = findCompletePackageIds(allItems);
        Map<Long, List<String>> packageTestNames = allItems.stream()
                .filter(i -> i.getTestPackage() != null && completePackageIds.contains(i.getTestPackage().getId()))
                .collect(Collectors.groupingBy(
                        i -> i.getTestPackage().getId(),
                        Collectors.mapping(i -> i.getTest().getTestName(), Collectors.toList())
                ));

        List<BillableServiceRequest> billableServiceRequests = new ArrayList<>();
        Set<Long> processedPackageIds = new HashSet<>();
        for (ServiceRequest sr : serviceRequests) {
            List<ServiceRequestItem> srItems = allItems.stream()
                    .filter(i -> i.getServiceRequest().getId().equals(sr.getId())).toList();
            List<BillableTest> billableTests = new ArrayList<>();
            for (ServiceRequestItem item : srItems) {
                if (item.getTestPackage() != null && completePackageIds.contains(item.getTestPackage().getId())) {
                    Long pkgId = item.getTestPackage().getId();
                    if (!processedPackageIds.contains(pkgId)) {
                        processedPackageIds.add(pkgId);
                        BigDecimal pkgPrice = item.getTestPackage().getPrice() != null
                                ? item.getTestPackage().getPrice()
                                : BigDecimal.ZERO;
                        billableTests.add(new BillableTest(
                                null,
                                item.getTestPackage().getPackageName(),
                                pkgPrice,
                                "PACKAGE",
                                pkgId,
                                packageTestNames.getOrDefault(pkgId, List.of())
                        ));
                    }
                } else {
                    Test test = item.getTest();
                    OrganizationTest orgTest = orgTestMap.get(test.getId());
                    BigDecimal price = orgTest != null && orgTest.getPrice() != null
                            ? orgTest.getPrice()
                            : BigDecimal.ZERO;
                    billableTests.add(new BillableTest(test.getId(), test.getTestName(), price));
                }
            }
            billableServiceRequests.add(new BillableServiceRequest(sr.getId(), billableTests));
        }

        return new BillableDetailsResponse(encounter.getLocalEncounterValue(), billableServiceRequests);
    }

    @Transactional(readOnly = true)
    public PagedResponse<BillListResponse> searchBills(
            Integer organizationId, LocalDate startDate, LocalDate endDate, String query, int page, int size) {
        return searchBills(organizationId, startDate, endDate, query, page, size, "invoiceDate", "DESC");
    }

    @Transactional(readOnly = true)
    public PagedResponse<BillListResponse> searchBills(
            Integer organizationId, LocalDate startDate, LocalDate endDate, String query, int page, int size, String sortBy, String sortDir) {

        String mappedSortField = "invoiceDate";
        if ("name".equalsIgnoreCase(sortBy)) {
            mappedSortField = "patient.firstName";
        } else if ("amount".equalsIgnoreCase(sortBy)) {
            mappedSortField = "totalAmount";
        } else if ("status".equalsIgnoreCase(sortBy)) {
            mappedSortField = "status";
        }
        Sort.Direction direction = "ASC".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(page, size, Sort.by(direction, mappedSortField));

        Specification<Bill> spec = (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            Join<Bill, Patient> patientJoin = root.join("patient");

            predicates.add(cb.equal(root.get("organization").get("id"), organizationId));

            if (startDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("invoiceDate"), startDate.atStartOfDay().atOffset(ZoneOffset.UTC)));
            }
            if (endDate != null) {
                predicates.add(cb.lessThan(root.get("invoiceDate"), endDate.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC)));
            }

            if (StringUtils.isNotBlank(query)) {
                String likePattern = "%" + query.toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(patientJoin.get("firstName")), likePattern),
                        cb.like(cb.lower(patientJoin.get("lastName")), likePattern),
                        cb.like(cb.lower(patientJoin.get("localMrnValue")), likePattern),
                        cb.like(cb.lower(root.get("invoiceNumber")), likePattern)
                ));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Bill> billPage = billRepository.findAll(spec, pageable);
        List<Bill> bills = billPage.getContent();

        if (bills.isEmpty()) {
            return new PagedResponse<>(Collections.emptyList(), page, size, 0, 0);
        }

        List<Encounter> encounters = bills.stream().map(Bill::getEncounter).distinct().collect(Collectors.toList());
        List<ServiceRequest> serviceRequests = serviceRequestRepository.findByEncounterIn(encounters);
        List<ServiceRequestItem> serviceRequestItems = serviceRequestItemRepository.findByServiceRequestIn(serviceRequests);
        
        // Fetch test prices for this organization to populate TestItems in the response
        List<OrganizationTest> orgTests = organizationTestRepository.findByOrganization_Id(organizationId);
        Map<Integer, BigDecimal> testPriceMap = orgTests.stream()
                .filter(ot -> ot.getTest() != null)
                .collect(Collectors.toMap(
                        ot -> ot.getTest().getId(),
                        ot -> ot.getPrice() != null ? ot.getPrice() : BigDecimal.ZERO,
                        (p1, p2) -> p1
                ));

        Map<Integer, List<ServiceRequest>> encounterToSrMap = serviceRequests.stream()
                .collect(Collectors.groupingBy(sr -> sr.getEncounter().getId()));

        Map<Integer, List<String>> srToTestsMap = new HashMap<>();
        for (ServiceRequestItem item : serviceRequestItems) {
            if (item.getServiceRequest() != null && item.getTest() != null) {
                srToTestsMap
                        .computeIfAbsent(item.getServiceRequest().getId(), k -> new ArrayList<>())
                        .add(item.getTest().getTestName());
            }
        }

        List<BillListResponse> content = bills.stream().map(bill -> {
            Encounter encounter = bill.getEncounter();
            Patient patient = bill.getPatient();
            List<ServiceRequest> relatedSrs = encounterToSrMap.getOrDefault(encounter.getId(), Collections.emptyList());
            List<Integer> relatedSrIds = relatedSrs.stream().map(ServiceRequest::getId).collect(Collectors.toList());
            List<ServiceRequestItem> encounterItems = relatedSrs.stream()
                    .flatMap(sr -> serviceRequestItems.stream()
                            .filter(item -> item.getServiceRequest().getId().equals(sr.getId()) && item.getTest() != null))
                    .toList();

            List<BillListResponse.TestItem> testItems = buildPackageAwareTestItems(encounterItems, testPriceMap);

            List<String> testNames = encounterItems.stream()
                    .map(item -> item.getTest().getTestName())
                    .distinct()
                    .collect(Collectors.toList());

            return new BillListResponse(
                    bill.getId(),
                    bill.getInvoiceNumber(),
                    bill.getInvoiceDate(),
                    patient.getFirstName() + " " + patient.getLastName(),
                    patient.getLocalMrnValue(),
                    encounter.getId(),
                    encounter.getLocalEncounterValue(),
                    bill.getTotalAmount(),
                    bill.getDiscountAmount(),
                    bill.getNetAmount(),
                    bill.getPaidAmount(),
                    bill.getDiscountPercentage(),
                    bill.getStatus(),
                    relatedSrIds,
                    testNames,
                    testItems,
                    encounter.getStatus(),
                    resolveReferringDoctorName(encounter)
            );
        }).collect(Collectors.toList());

        PagedResponse<BillListResponse> response = new PagedResponse<>();
        response.setContent(content);
        response.setPage(billPage.getNumber());
        response.setSize(billPage.getSize());
        response.setTotalElements(billPage.getTotalElements());
        response.setTotalPages(billPage.getTotalPages());

        return response;
    }

    private BillResponse mapToBillResponse(Bill bill) {
        BillResponse response = new BillResponse();
        response.setId(bill.getId());
        response.setInvoiceNumber(bill.getInvoiceNumber());
        response.setInvoiceDate(bill.getInvoiceDate());
        response.setDueDate(bill.getDueDate());

        response.setEncounterId(bill.getEncounter().getId());
        response.setEncounterLocalValue(bill.getEncounter().getLocalEncounterValue());
        response.setReferenceDoctor(resolveReferringDoctorName(bill.getEncounter()));

        response.setPatientId(bill.getPatient().getId());
        response.setPatientMrn(bill.getPatient().getLocalMrnValue());
        response.setPatientName(bill.getPatient().getFirstName() + " " + bill.getPatient().getLastName());
        // Patient.contactPhone is already decrypted by JPA converter (JpaConverterJsonCipher)
        response.setPatientContactPhone(bill.getPatient().getContactPhone());

        response.setOrganizationId(bill.getOrganization().getId());
        response.setOrganizationName(bill.getOrganization().getOrganizationName());

        response.setTotalAmount(bill.getTotalAmount());
        response.setDiscountPercentage(bill.getDiscountPercentage());
        response.setDiscountAmount(bill.getDiscountAmount());
        response.setNetAmount(bill.getNetAmount());
        response.setPaidAmount(bill.getPaidAmount());
        response.setDueAmount(bill.getDueAmount());

        response.setStatus(bill.getStatus());
        response.setPaymentMethod(bill.getPaymentMethod());
        response.setPaymentDate(bill.getPaymentDate());
        response.setNotes(bill.getNotes());
        response.setCreatedAt(bill.getCreatedAt());
        response.setUpdatedAt(bill.getUpdatedAt());
        response.setPayments(resolveBillPaymentDetails(bill));

        // Map covered Service Requests
        List<ServiceRequest> serviceRequests = serviceRequestRepository.findByEncounterIn(Collections.singletonList(bill.getEncounter()));
        List<ServiceRequestItem> items = serviceRequestItemRepository.findByServiceRequestIn(serviceRequests);
        
        // Fetch prices
        List<OrganizationTest> orgTests = organizationTestRepository.findByOrganization_Id(bill.getOrganization().getId());
        Map<Integer, BigDecimal> priceMap = orgTests.stream()
                .filter(ot -> ot.getTest() != null)
                .collect(Collectors.toMap(
                        ot -> ot.getTest().getId(),
                        ot -> ot.getPrice() != null ? ot.getPrice() : BigDecimal.ZERO,
                        (p1, p2) -> p1
                ));

        List<BillResponse.BillServiceRequestDetails> srDetails = serviceRequests.stream().map(sr -> {
            BillResponse.BillServiceRequestDetails details = new BillResponse.BillServiceRequestDetails();
            details.setServiceRequestId(sr.getId());
            details.setServiceRequestLocalValue(sr.getLocalOrderValue());
            details.setStatus(sr.getStatus());
            details.setPriority(sr.getPriority());
            
            List<ServiceRequestResponse.TestDetailsResponse> tests = items.stream()
                    .filter(item -> item.getServiceRequest().getId().equals(sr.getId()) && item.getTest() != null)
                    .map(item -> {
                        ServiceRequestResponse.TestDetailsResponse t = new ServiceRequestResponse.TestDetailsResponse();
                        t.setTestId(item.getTest().getId());
                        t.setTestName(item.getTest().getTestName());
                        t.setTestLocalCode(item.getTest().getLocalCode());
                        t.setStatus(item.getStatus());
                        t.setPrice(priceMap.getOrDefault(item.getTest().getId(), BigDecimal.ZERO));
                        return t;
                    }).collect(Collectors.toList());
            
            details.setRequestedTests(tests);
            return details;
        }).collect(Collectors.toList());

        response.setServiceRequests(srDetails);
        List<ServiceRequestItem> billableItems = items.stream()
                .filter(item -> item.getTest() != null)
                .toList();
        response.setTestItems(buildPackageAwareTestItems(billableItems, priceMap));
        return response;
    }

    /**
     * Collapses complete test packages into single package line items while preserving
     * individual test tariffs for standalone or partial-package items.
     */
    private List<BillListResponse.TestItem> buildPackageAwareTestItems(
            List<ServiceRequestItem> encounterItems,
            Map<Integer, BigDecimal> testPriceMap) {
        Set<Long> completePackageIds = findCompletePackageIds(encounterItems);
        Set<Long> processedPackageIds = new HashSet<>();
        List<BillListResponse.TestItem> testItems = new ArrayList<>();

        for (ServiceRequestItem item : encounterItems) {
            if (item.getTest() == null) {
                continue;
            }
            if (item.getTestPackage() != null && completePackageIds.contains(item.getTestPackage().getId())) {
                Long pkgId = item.getTestPackage().getId();
                if (processedPackageIds.add(pkgId)) {
                    BigDecimal pkgPrice = item.getTestPackage().getPrice() != null
                            ? item.getTestPackage().getPrice()
                            : BigDecimal.ZERO;
                    testItems.add(new BillListResponse.TestItem(item.getTestPackage().getPackageName(), pkgPrice));
                }
            } else {
                testItems.add(new BillListResponse.TestItem(
                        item.getTest().getTestName(),
                        testPriceMap.getOrDefault(item.getTest().getId(), BigDecimal.ZERO)
                ));
            }
        }
        return testItems;
    }

    /**
     * Returns package IDs whose full configured test set is present in the given items.
     * Partial packages (e.g. when a user removes a test from a package) are excluded so they
     * fall back to individual test pricing.
     */
    private Set<Long> findCompletePackageIds(List<ServiceRequestItem> items) {
        Map<Long, TestPackage> packagesById = new HashMap<>();
        Map<Long, Set<Integer>> presentTestsByPkg = new HashMap<>();

        for (ServiceRequestItem item : items) {
            TestPackage pkg = item.getTestPackage();
            if (pkg != null && item.getTest() != null) {
                packagesById.putIfAbsent(pkg.getId(), pkg);
                presentTestsByPkg
                        .computeIfAbsent(pkg.getId(), k -> new HashSet<>())
                        .add(item.getTest().getId());
            }
        }

        Set<Long> completeIds = new HashSet<>();
        for (Map.Entry<Long, TestPackage> entry : packagesById.entrySet()) {
            TestPackage pkg = entry.getValue();
            List<Test> configuredTests = pkg.getTests();
            if (configuredTests == null || configuredTests.isEmpty()) {
                continue;
            }
            Set<Integer> presentIds = presentTestsByPkg.getOrDefault(entry.getKey(), Collections.emptySet());
            boolean allPresent = configuredTests.stream().allMatch(t -> presentIds.contains(t.getId()));
            if (allPresent) {
                completeIds.add(entry.getKey());
            }
        }
        return completeIds;
    }

    private List<BillResponse.BillPaymentDetails> resolveBillPaymentDetails(Bill bill) {
        List<BillResponse.BillPaymentDetails> result = new ArrayList<>();
        BigDecimal recordedSum = BigDecimal.ZERO;

        if (billPaymentRepository != null && bill.getId() != null) {
            List<BillPayment> storedPayments = billPaymentRepository.findByBillIdOrderByPaymentDateAscIdAsc(bill.getId());
            for (BillPayment p : storedPayments) {
                BigDecimal amt = p.getAmount() != null ? p.getAmount() : BigDecimal.ZERO;
                recordedSum = recordedSum.add(amt);
                result.add(new BillResponse.BillPaymentDetails(
                        p.getId(),
                        p.getReceiptNumber(),
                        amt,
                        p.getPaymentMethod(),
                        p.getPaymentDate(),
                        p.getNotes()
                ));
            }
        }

        // Reconcile any prior paid amount recorded before bill_payments tracking existed
        if (bill.getPaidAmount() != null && bill.getPaidAmount().compareTo(recordedSum) > 0) {
            BigDecimal priorPaid = bill.getPaidAmount().subtract(recordedSum).setScale(2, RoundingMode.HALF_UP);
            String priorReceipt = result.isEmpty()
                    ? bill.getInvoiceNumber() + "-P1"
                    : bill.getInvoiceNumber() + "-PRIOR";
            String priorMethod = result.isEmpty() && StringUtils.isNotBlank(bill.getPaymentMethod())
                    ? bill.getPaymentMethod()
                    : "PRIOR";
            OffsetDateTime priorDate = bill.getInvoiceDate() != null ? bill.getInvoiceDate() : bill.getPaymentDate();
            result.add(0, new BillResponse.BillPaymentDetails(
                    null,
                    priorReceipt,
                    priorPaid,
                    priorMethod,
                    priorDate,
                    "Prior recorded payments"
            ));
        }

        return result;
    }

    private String resolveReferringDoctorName(Encounter encounter) {
        if (encounter == null) {
            return null;
        }
        if (StringUtils.isNotBlank(encounter.getReferenceDoctor())) {
            return encounter.getReferenceDoctor().trim();
        }
        if (encounter.getReferringDoctor() != null && StringUtils.isNotBlank(encounter.getReferringDoctor().getDoctorName())) {
            return encounter.getReferringDoctor().getDoctorName().trim();
        }
        return null;
    }
}
