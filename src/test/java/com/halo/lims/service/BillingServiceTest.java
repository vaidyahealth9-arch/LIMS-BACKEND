package com.halo.lims.service;

import com.halo.lims.dto.PagedResponse;
import com.halo.lims.dto.billing.BillCreateRequest;
import com.halo.lims.dto.billing.BillListResponse;
import com.halo.lims.dto.billing.BillResponse;
import com.halo.lims.dto.billing.BillableDetailsResponse;
import com.halo.lims.dto.billing.BillableTest;
import com.halo.lims.model.Bill;
import com.halo.lims.model.Encounter;
import com.halo.lims.model.Organization;
import com.halo.lims.model.OrganizationTest;
import com.halo.lims.model.Patient;
import com.halo.lims.model.ServiceRequest;
import com.halo.lims.model.ServiceRequestItem;
import com.halo.lims.model.Test;
import com.halo.lims.model.TestPackage;
import com.halo.lims.repository.BillLineItemRepository;
import com.halo.lims.repository.BillRepository;
import com.halo.lims.repository.EncounterRepository;
import com.halo.lims.repository.OrganizationRepository;
import com.halo.lims.repository.OrganizationTestRepository;
import com.halo.lims.repository.ServiceRequestItemRepository;
import com.halo.lims.repository.ServiceRequestRepository;
import com.halo.lims.security.AesGcmEncryptionUtil;
import com.halo.lims.security.SecurityService;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

class BillingServiceTest {

    @InjectMocks
    private BillingService billingService;

    @Mock private BillRepository billRepository;
    @Mock private EncounterRepository encounterRepository;
    @Mock private ServiceRequestRepository serviceRequestRepository;
    @Mock private ServiceRequestItemRepository serviceRequestItemRepository;
    @Mock private OrganizationTestRepository organizationTestRepository;
    @Mock private OrganizationRepository organizationRepository;
    @Mock private SecurityService securityService;
    @Mock private AesGcmEncryptionUtil aesGcmEncryptionUtil;
    @Mock private IdentifierGenerationService identifierGenerationService;
    @Mock private BillLineItemRepository billLineItemRepository;
    @Mock private ActivityAuditService activityAuditService;

    private Organization org;
    private Patient patient;
    private Encounter encounter;
    private ServiceRequest sr;
    private Test t1;
    private Test t2;
    private Test t3;
    private TestPackage pkg;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        org = Organization.builder().id(10).organizationName("Demo Lab").build();
        patient = Patient.builder().id(20).organization(org).firstName("Sai").lastName("Tada").localMrnValue("MRN-1").contactPhone("enc").build();
        encounter = Encounter.builder().id(30).patient(patient).localEncounterValue("ENC-1").referenceDoctor("Dr. Ranju").status("IN_PROGRESS").build();
        sr = ServiceRequest.builder().id(40).patient(patient).encounter(encounter).localOrderValue("SR-1").status("active").priority("routine").build();

        t1 = Test.builder().id(1).testName("Sodium").localCode("NA").build();
        t2 = Test.builder().id(2).testName("Potassium").localCode("K").build();
        t3 = Test.builder().id(3).testName("Creatinine").localCode("CR").build();

        pkg = TestPackage.builder()
                .id(100L)
                .packageName("Basic Panel")
                .packageCode("PKG-1")
                .price(new BigDecimal("400.00"))
                .tests(List.of(t1, t2, t3))
                .build();
    }

    @org.junit.jupiter.api.Test
    void getBillableDetails_shouldFallBackToIndividualPricesWhenPackageTestDeleted() {
        ServiceRequestItem i1 = ServiceRequestItem.builder().serviceRequest(sr).test(t1).testPackage(pkg).build();
        ServiceRequestItem i2 = ServiceRequestItem.builder().serviceRequest(sr).test(t2).testPackage(pkg).build();

        OrganizationTest ot1 = OrganizationTest.builder().organization(org).test(t1).price(new BigDecimal("150.00")).isEnabled(true).build();
        OrganizationTest ot2 = OrganizationTest.builder().organization(org).test(t2).price(new BigDecimal("300.00")).isEnabled(true).build();

        when(encounterRepository.findById(30)).thenReturn(Optional.of(encounter));
        when(securityService.isUserInOrganization(10)).thenReturn(true);
        when(serviceRequestRepository.findByEncounter(encounter)).thenReturn(List.of(sr));
        when(serviceRequestItemRepository.findByServiceRequestIn(List.of(sr))).thenReturn(List.of(i1, i2));
        when(organizationTestRepository.findByOrganization_IdAndTest_IdIn(eq(10), any())).thenReturn(List.of(ot1, ot2));

        BillableDetailsResponse response = billingService.getBillableDetailsForEncounter(30);
        List<BillableTest> billedTests = response.getServiceRequests().get(0).getTests();

        assertEquals(2, billedTests.size());
        assertEquals("TEST", billedTests.get(0).getSourceType());
        assertEquals(new BigDecimal("150.00"), billedTests.get(0).getPrice());
        assertEquals(new BigDecimal("300.00"), billedTests.get(1).getPrice());
    }

    @org.junit.jupiter.api.Test
    void createBill_shouldUsePackagePriceWhenAllTestsPresentAndIncludeReferenceDoctor() {
        ServiceRequestItem i1 = ServiceRequestItem.builder().serviceRequest(sr).test(t1).testPackage(pkg).build();
        ServiceRequestItem i2 = ServiceRequestItem.builder().serviceRequest(sr).test(t2).testPackage(pkg).build();
        ServiceRequestItem i3 = ServiceRequestItem.builder().serviceRequest(sr).test(t3).testPackage(pkg).build();

        OrganizationTest ot1 = OrganizationTest.builder().organization(org).test(t1).price(new BigDecimal("150.00")).isEnabled(true).build();
        OrganizationTest ot2 = OrganizationTest.builder().organization(org).test(t2).price(new BigDecimal("150.00")).isEnabled(true).build();
        OrganizationTest ot3 = OrganizationTest.builder().organization(org).test(t3).price(new BigDecimal("180.00")).isEnabled(true).build();

        when(encounterRepository.findById(30)).thenReturn(Optional.of(encounter));
        when(securityService.isUserInOrganization(10)).thenReturn(true);
        when(serviceRequestRepository.findAllById(List.of(40))).thenReturn(List.of(sr));
        when(billRepository.findByEncounterOrderByCreatedAtAsc(encounter)).thenReturn(List.of());
        when(serviceRequestItemRepository.findByServiceRequestIn(List.of(sr))).thenReturn(List.of(i1, i2, i3));
        when(organizationTestRepository.findByOrganization_IdAndTest_IdIn(eq(10), any())).thenReturn(List.of(ot1, ot2, ot3));
        when(organizationTestRepository.findByOrganization_Id(10)).thenReturn(List.of(ot1, ot2, ot3));
        when(identifierGenerationService.generateBillValue(10, 3)).thenReturn("IDEMO-2600001");
        when(aesGcmEncryptionUtil.decrypt("enc")).thenReturn("9999999999");
        when(billRepository.save(any(Bill.class))).thenAnswer(inv -> {
            Bill b = inv.getArgument(0);
            b.setId(99);
            return b;
        });
        when(serviceRequestRepository.findByEncounterIn(List.of(encounter))).thenReturn(List.of(sr));

        BillCreateRequest req = new BillCreateRequest();
        req.setEncounterId(30);
        req.setServiceRequestIds(List.of(40));
        req.setInitialPaidAmount(new BigDecimal("400.00"));
        req.setInitialPaymentMethod("CASH");

        BillResponse response = billingService.createBill(req);
        assertEquals(0, new BigDecimal("400.00").compareTo(response.getTotalAmount()));
        assertEquals("Dr. Ranju", response.getReferenceDoctor());
    }

    @org.junit.jupiter.api.Test
    @SuppressWarnings("unchecked")
    void searchBills_shouldReturnReferenceDoctorAndIndividualPricesForPartialPackage() {
        ServiceRequestItem i1 = ServiceRequestItem.builder().serviceRequest(sr).test(t1).testPackage(pkg).build();
        ServiceRequestItem i2 = ServiceRequestItem.builder().serviceRequest(sr).test(t2).testPackage(pkg).build();
        OrganizationTest ot1 = OrganizationTest.builder().organization(org).test(t1).price(new BigDecimal("150.00")).isEnabled(true).build();
        OrganizationTest ot2 = OrganizationTest.builder().organization(org).test(t2).price(new BigDecimal("300.00")).isEnabled(true).build();

        Bill bill = Bill.builder()
                .id(99)
                .invoiceNumber("IDEMO-2600001")
                .invoiceDate(OffsetDateTime.now())
                .encounter(encounter)
                .patient(patient)
                .organization(org)
                .totalAmount(new BigDecimal("450.00"))
                .discountAmount(BigDecimal.ZERO)
                .netAmount(new BigDecimal("450.00"))
                .paidAmount(new BigDecimal("450.00"))
                .discountPercentage(BigDecimal.ZERO)
                .status("PAID")
                .build();

        when(billRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(bill)));
        when(serviceRequestRepository.findByEncounterIn(List.of(encounter))).thenReturn(List.of(sr));
        when(serviceRequestItemRepository.findByServiceRequestIn(List.of(sr))).thenReturn(List.of(i1, i2));
        when(organizationTestRepository.findByOrganization_Id(10)).thenReturn(List.of(ot1, ot2));

        PagedResponse<BillListResponse> result = billingService.searchBills(10, null, null, null, 0, 10);
        assertEquals(1, result.getContent().size());
        BillListResponse item = result.getContent().get(0);
        assertEquals("Dr. Ranju", item.getReferenceDoctor());
        assertEquals(2, item.getTestItems().size());
        assertEquals(new BigDecimal("150.00"), item.getTestItems().get(0).getPrice());
        assertEquals(new BigDecimal("300.00"), item.getTestItems().get(1).getPrice());
    }
}
