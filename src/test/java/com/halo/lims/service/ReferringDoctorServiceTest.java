package com.halo.lims.service;

import com.halo.lims.dto.referral.ReferralLedgerResponse;
import com.halo.lims.dto.referral.ReferralPayoutRequest;
import com.halo.lims.dto.referral.ReferralPayoutResponse;
import com.halo.lims.dto.referral.ReferringDoctorSummaryResponse;
import com.halo.lims.model.*;
import com.halo.lims.repository.*;
import com.halo.lims.security.SecurityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReferringDoctorServiceTest {

    @Mock private ReferringDoctorRepository doctorRepository;
    @Mock private OrganizationRepository organizationRepository;
    @Mock private EncounterRepository encounterRepository;
    @Mock private BillRepository billRepository;
    @Mock private ReferralPayoutRepository referralPayoutRepository;
    @Mock private SecurityService securityService;

    @InjectMocks
    private ReferringDoctorService service;

    private Organization org;
    private ReferringDoctor doctor;

    @BeforeEach
    void setUp() {
        org = new Organization();
        org.setId(1);

        doctor = ReferringDoctor.builder()
                .id(10L)
                .organization(org)
                .doctorName("Sai")
                .commissionPercent(new BigDecimal("10.00"))
                .isActive(true)
                .build();
    }

    @Test
    void getDoctorsWithSummary_computesBilledEarnedSettledAndPending() {
        when(organizationRepository.findById(1)).thenReturn(Optional.of(org));
        when(doctorRepository.findByOrganization(org)).thenReturn(List.of(doctor));
        when(billRepository.sumReferralBillingByOrganization(1))
                .thenReturn(Collections.singletonList(new Object[]{10L, 3L, new BigDecimal("5000.00")}));
        when(referralPayoutRepository.sumPaidAmountByDoctorForOrganization(1))
                .thenReturn(Collections.singletonList(new Object[]{10L, new BigDecimal("150.00")}));

        List<ReferringDoctorSummaryResponse> result = service.getDoctorsWithSummary(1, null, null);

        assertEquals(1, result.size());
        ReferringDoctorSummaryResponse summary = result.get(0);
        assertEquals(3L, summary.getReferralCount());
        assertEquals(new BigDecimal("5000.00"), summary.getAmountBilled());
        assertEquals(new BigDecimal("500.00"), summary.getCommissionEarned());
        assertEquals(new BigDecimal("150.00"), summary.getTotalSettled());
        assertEquals(new BigDecimal("350.00"), summary.getPendingCommission());
    }

    @Test
    void getDoctorLedger_rejectsCrossTenantAccess() {
        when(doctorRepository.findById(10L)).thenReturn(Optional.of(doctor));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.getDoctorLedger(999, 10L, null, null)
        );
        assertTrue(ex.getMessage().contains("does not belong to organization"));
    }

    @Test
    void recordPayout_savesAndReturnsResponse() {
        when(doctorRepository.findById(10L)).thenReturn(Optional.of(doctor));
        when(referralPayoutRepository.save(any(ReferralPayout.class))).thenAnswer(inv -> {
            ReferralPayout p = inv.getArgument(0);
            p.setId(77L);
            return p;
        });

        ReferralPayoutRequest req = new ReferralPayoutRequest();
        req.setAmountPaid(new BigDecimal("200"));
        req.setPaymentMethod("upi");
        req.setReferenceNo("UTR123");

        ReferralPayoutResponse resp = service.recordPayout(1, 10L, req, 5);

        assertEquals(77L, resp.getId());
        assertEquals(new BigDecimal("200.00"), resp.getAmountPaid());
        assertEquals("UPI", resp.getPaymentMethod());
        assertEquals("UTR123", resp.getReferenceNo());
    }

    @Test
    void getDoctorLedger_returnsInvoicesWithCommission() {
        Patient patient = new Patient();
        patient.setId(101);
        patient.setFirstName("Aarav");
        patient.setLastName("Sharma");

        Encounter encounter = new Encounter();
        encounter.setId(201);
        encounter.setLocalEncounterValue("ENC-201");
        encounter.setReferringDoctor(doctor);

        Bill bill = Bill.builder()
                .id(301)
                .invoiceNumber("INV-301")
                .invoiceDate(OffsetDateTime.now())
                .patient(patient)
                .encounter(encounter)
                .organization(org)
                .totalAmount(new BigDecimal("1200.00"))
                .discountAmount(new BigDecimal("200.00"))
                .netAmount(new BigDecimal("1000.00"))
                .paidAmount(new BigDecimal("1000.00"))
                .dueAmount(BigDecimal.ZERO)
                .status("PAID")
                .build();

        when(doctorRepository.findById(10L)).thenReturn(Optional.of(doctor));
        when(billRepository.findReferralBillsByDoctor(1, 10L)).thenReturn(List.of(bill));
        when(referralPayoutRepository.findByOrganization_IdAndReferringDoctor_IdOrderByPaidAtDesc(1, 10L))
                .thenReturn(List.of());

        ReferralLedgerResponse ledger = service.getDoctorLedger(1, 10L, null, null);

        assertEquals(1, ledger.getInvoices().size());
        assertEquals(new BigDecimal("100.00"), ledger.getInvoices().get(0).getCommissionAmount());
        assertEquals("Aarav Sharma", ledger.getInvoices().get(0).getPatientName());
    }

    @Test
    void updateDoctor_updatesCommissionPercentAndReturnsDto() {
        when(securityService.getCurrentOrganizationId()).thenReturn(1);
        when(doctorRepository.findById(10L)).thenReturn(Optional.of(doctor));
        when(doctorRepository.save(any(ReferringDoctor.class))).thenAnswer(inv -> inv.getArgument(0));

        ReferringDoctorSummaryResponse updated = service.updateDoctor(10L, java.util.Map.of("commissionPercent", 12.5));

        assertEquals(10L, updated.getId());
        assertEquals(1, updated.getOrganizationId());
        assertEquals(new BigDecimal("12.5"), updated.getCommissionPercent());
    }
}
