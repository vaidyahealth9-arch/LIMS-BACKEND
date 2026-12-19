package com.halo.lims.service;

import com.halo.lims.dto.referral.*;
import com.halo.lims.model.*;
import com.halo.lims.repository.*;
import com.halo.lims.security.SecurityService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ReferringDoctorService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final ReferringDoctorRepository doctorRepository;
    private final OrganizationRepository organizationRepository;
    private final EncounterRepository encounterRepository;
    private final BillRepository billRepository;
    private final ReferralPayoutRepository referralPayoutRepository;
    private final SecurityService securityService;

    public ReferringDoctorService(ReferringDoctorRepository doctorRepository,
                                  OrganizationRepository organizationRepository,
                                  EncounterRepository encounterRepository,
                                  BillRepository billRepository,
                                  ReferralPayoutRepository referralPayoutRepository,
                                  SecurityService securityService) {
        this.doctorRepository = doctorRepository;
        this.organizationRepository = organizationRepository;
        this.encounterRepository = encounterRepository;
        this.billRepository = billRepository;
        this.referralPayoutRepository = referralPayoutRepository;
        this.securityService = securityService;
    }

    @Transactional(readOnly = true)
    public List<ReferringDoctorSummaryResponse> getDoctorsWithSummary(
            Integer organizationId, LocalDate fromDate, LocalDate toDate) {
        Organization org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + organizationId));

        List<ReferringDoctor> doctors = doctorRepository.findByOrganization(org);
        boolean hasDateFilter = fromDate != null || toDate != null;

        Map<Long, BillingStats> periodStats = toBillingStatsMap(
                hasDateFilter
                        ? billRepository.sumReferralBillingByOrganizationBetween(
                                organizationId, resolveStart(fromDate), resolveEnd(toDate))
                        : billRepository.sumReferralBillingByOrganization(organizationId)
        );

        Map<Long, BillingStats> allTimeStats = hasDateFilter
                ? toBillingStatsMap(billRepository.sumReferralBillingByOrganization(organizationId))
                : periodStats;

        Map<Long, BigDecimal> settledMap = toSettledMap(
                referralPayoutRepository.sumPaidAmountByDoctorForOrganization(organizationId));

        return doctors.stream()
                .map(doc -> buildSummary(doc, periodStats.get(doc.getId()),
                        allTimeStats.get(doc.getId()), settledMap.getOrDefault(doc.getId(), BigDecimal.ZERO)))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public ReferralLedgerResponse getDoctorLedger(
            Integer organizationId, Long doctorId, LocalDate fromDate, LocalDate toDate) {
        ReferringDoctor doc = requireDoctorInOrg(organizationId, doctorId);
        boolean hasDateFilter = fromDate != null || toDate != null;

        List<Bill> bills = hasDateFilter
                ? billRepository.findReferralBillsByDoctorBetween(
                        organizationId, doctorId, resolveStart(fromDate), resolveEnd(toDate))
                : billRepository.findReferralBillsByDoctor(organizationId, doctorId);

        BigDecimal periodBilled = bills.stream()
                .map(b -> b.getNetAmount() != null ? b.getNetAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BillingStats periodStats = new BillingStats(bills.size(), periodBilled);
        BillingStats allTimeStats = hasDateFilter
                ? toBillingStatsMap(billRepository.sumReferralBillingByOrganization(organizationId))
                        .getOrDefault(doctorId, new BillingStats(0, BigDecimal.ZERO))
                : periodStats;

        List<ReferralPayout> payouts = referralPayoutRepository
                .findByOrganization_IdAndReferringDoctor_IdOrderByPaidAtDesc(organizationId, doctorId);
        BigDecimal totalSettled = payouts.stream()
                .map(p -> p.getAmountPaid() != null ? p.getAmountPaid() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal rate = doc.getCommissionPercent() != null ? doc.getCommissionPercent() : BigDecimal.ZERO;

        List<ReferralBillItemResponse> invoiceDtos = bills.stream()
                .map(b -> ReferralBillItemResponse.builder()
                        .billId(b.getId())
                        .invoiceNumber(b.getInvoiceNumber())
                        .invoiceDate(b.getInvoiceDate())
                        .patientName(formatPatientName(b.getPatient()))
                        .encounterCode(b.getEncounter() != null ? b.getEncounter().getLocalEncounterValue() : null)
                        .totalAmount(b.getTotalAmount())
                        .discountAmount(b.getDiscountAmount())
                        .netAmount(b.getNetAmount())
                        .paidAmount(b.getPaidAmount())
                        .dueAmount(b.getDueAmount())
                        .status(b.getStatus())
                        .commissionAmount(computeCommission(b.getNetAmount(), rate))
                        .build())
                .collect(Collectors.toList());

        List<ReferralPayoutResponse> payoutDtos = payouts.stream()
                .map(this::toPayoutResponse)
                .collect(Collectors.toList());

        return ReferralLedgerResponse.builder()
                .doctor(buildSummary(doc, periodStats, allTimeStats, totalSettled))
                .invoices(invoiceDtos)
                .payouts(payoutDtos)
                .build();
    }

    @Transactional
    public ReferralPayoutResponse recordPayout(
            Integer organizationId, Long doctorId, ReferralPayoutRequest request, Integer recordedByUserId) {
        ReferringDoctor doc = requireDoctorInOrg(organizationId, doctorId);

        String method = (request.getPaymentMethod() != null && !request.getPaymentMethod().isBlank())
                ? request.getPaymentMethod().trim().toUpperCase()
                : "BANK_TRANSFER";

        ReferralPayout payout = ReferralPayout.builder()
                .organization(doc.getOrganization())
                .referringDoctor(doc)
                .amountPaid(request.getAmountPaid().setScale(2, RoundingMode.HALF_UP))
                .paymentMethod(method)
                .referenceNo(request.getReferenceNo() != null ? request.getReferenceNo().trim() : null)
                .periodFrom(request.getPeriodFrom())
                .periodTo(request.getPeriodTo())
                .notes(request.getNotes() != null ? request.getNotes().trim() : null)
                .paidAt(OffsetDateTime.now())
                .recordedByUserId(recordedByUserId)
                .build();

        return toPayoutResponse(referralPayoutRepository.save(payout));
    }

    @Transactional
    public ReferringDoctorSummaryResponse createDoctor(Integer organizationId, Map<String, Object> body) {
        Organization org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + organizationId));

        String doctorName = body.get("doctorName") != null ? body.get("doctorName").toString().trim() : "";
        if (doctorName.isEmpty()) {
            throw new IllegalArgumentException("Doctor name is required");
        }

        var existing = doctorRepository.findFirstByOrganizationAndDoctorNameIgnoreCase(org, doctorName);
        if (existing.isPresent()) {
            ReferringDoctor doc = existing.get();
            if (Boolean.FALSE.equals(doc.getIsActive())) {
                doc.setIsActive(true);
                doc = doctorRepository.save(doc);
            }
            return buildSummary(doc, null, null, BigDecimal.ZERO);
        }

        ReferringDoctor doc = ReferringDoctor.builder()
                .organization(org)
                .doctorName(doctorName)
                .clinicName((String) body.get("clinicName"))
                .contactPhone((String) body.get("contactPhone"))
                .contactEmail((String) body.get("contactEmail"))
                .mciRegNo((String) body.get("mciRegNo"))
                .commissionPercent(parseCommissionPercent(body.get("commissionPercent")))
                .isActive(body.get("isActive") != null ? (Boolean) body.get("isActive") : true)
                .build();

        return buildSummary(doctorRepository.save(doc), null, null, BigDecimal.ZERO);
    }

    @Transactional
    public ReferringDoctorSummaryResponse updateDoctor(Long id, Map<String, Object> body) {
        ReferringDoctor doc = requireDoctorAccess(id);

        if (body.containsKey("doctorName")) doc.setDoctorName((String) body.get("doctorName"));
        if (body.containsKey("clinicName")) doc.setClinicName((String) body.get("clinicName"));
        if (body.containsKey("contactPhone")) doc.setContactPhone((String) body.get("contactPhone"));
        if (body.containsKey("contactEmail")) doc.setContactEmail((String) body.get("contactEmail"));
        if (body.containsKey("mciRegNo")) doc.setMciRegNo((String) body.get("mciRegNo"));
        if (body.containsKey("commissionPercent") && body.get("commissionPercent") != null) {
            doc.setCommissionPercent(parseCommissionPercent(body.get("commissionPercent")));
        }
        if (body.containsKey("isActive") && body.get("isActive") != null) {
            doc.setIsActive((Boolean) body.get("isActive"));
        }

        return buildSummary(doctorRepository.save(doc), null, null, BigDecimal.ZERO);
    }

    private BigDecimal parseCommissionPercent(Object raw) {
        if (raw == null) return BigDecimal.ZERO;
        String text = raw.toString().trim();
        BigDecimal value = text.isEmpty() ? BigDecimal.ZERO : new BigDecimal(text);
        if (value.compareTo(BigDecimal.ZERO) < 0 || value.compareTo(HUNDRED) > 0) {
            throw new IllegalArgumentException("Commission percent must be between 0 and 100");
        }
        return value;
    }

    @Transactional
    public void deleteDoctor(Long id) {
        requireDoctorAccess(id);
        encounterRepository.clearReferringDoctorByDoctorId(id);
        doctorRepository.deleteById(id);
    }

    private ReferringDoctor requireDoctorAccess(Long doctorId) {
        ReferringDoctor doc = doctorRepository.findById(doctorId)
                .orElseThrow(() -> new IllegalArgumentException("Doctor not found: " + doctorId));
        if (securityService.isSuperAdmin()) {
            return doc;
        }
        Integer orgId = securityService.getCurrentOrganizationId();
        if (doc.getOrganization() == null || !doc.getOrganization().getId().equals(orgId)) {
            throw new IllegalArgumentException("Doctor does not belong to organization: " + orgId);
        }
        return doc;
    }

    private ReferringDoctor requireDoctorInOrg(Integer organizationId, Long doctorId) {
        ReferringDoctor doc = doctorRepository.findById(doctorId)
                .orElseThrow(() -> new IllegalArgumentException("Doctor not found: " + doctorId));
        if (doc.getOrganization() == null || !doc.getOrganization().getId().equals(organizationId)) {
            throw new IllegalArgumentException("Doctor does not belong to organization: " + organizationId);
        }
        return doc;
    }

    private ReferringDoctorSummaryResponse buildSummary(
            ReferringDoctor doc, BillingStats period, BillingStats allTime, BigDecimal totalSettled) {
        long count = period != null ? period.count() : 0L;
        BigDecimal billed = period != null ? period.amountBilled() : BigDecimal.ZERO;
        BigDecimal allTimeBilled = allTime != null ? allTime.amountBilled() : BigDecimal.ZERO;
        BigDecimal rate = doc.getCommissionPercent() != null ? doc.getCommissionPercent() : BigDecimal.ZERO;

        BigDecimal commissionEarned = computeCommission(billed, rate);
        BigDecimal allTimeEarned = computeCommission(allTimeBilled, rate);
        BigDecimal settled = totalSettled != null ? totalSettled.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        BigDecimal pending = allTimeEarned.subtract(settled).max(BigDecimal.ZERO);

        return ReferringDoctorSummaryResponse.builder()
                .id(doc.getId())
                .organizationId(doc.getOrganization() != null ? doc.getOrganization().getId() : null)
                .doctorName(doc.getDoctorName())
                .clinicName(doc.getClinicName())
                .contactPhone(doc.getContactPhone())
                .contactEmail(doc.getContactEmail())
                .mciRegNo(doc.getMciRegNo())
                .commissionPercent(rate)
                .isActive(doc.getIsActive())
                .createdAt(doc.getCreatedAt())
                .updatedAt(doc.getUpdatedAt())
                .referralCount(count)
                .amountBilled(billed.setScale(2, RoundingMode.HALF_UP))
                .commissionEarned(commissionEarned)
                .totalSettled(settled)
                .pendingCommission(pending)
                .build();
    }

    private ReferralPayoutResponse toPayoutResponse(ReferralPayout p) {
        return ReferralPayoutResponse.builder()
                .id(p.getId())
                .referringDoctorId(p.getReferringDoctor() != null ? p.getReferringDoctor().getId() : null)
                .amountPaid(p.getAmountPaid())
                .paymentMethod(p.getPaymentMethod())
                .referenceNo(p.getReferenceNo())
                .periodFrom(p.getPeriodFrom())
                .periodTo(p.getPeriodTo())
                .notes(p.getNotes())
                .paidAt(p.getPaidAt())
                .build();
    }

    private BigDecimal computeCommission(BigDecimal netAmount, BigDecimal commissionPercent) {
        if (netAmount == null || commissionPercent == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return netAmount.multiply(commissionPercent)
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    private Map<Long, BillingStats> toBillingStatsMap(List<Object[]> rows) {
        Map<Long, BillingStats> map = new HashMap<>();
        for (Object[] row : rows) {
            Long doctorId = ((Number) row[0]).longValue();
            long count = ((Number) row[1]).longValue();
            BigDecimal sum = row[2] instanceof BigDecimal bd ? bd : new BigDecimal(row[2].toString());
            map.put(doctorId, new BillingStats(count, sum));
        }
        return map;
    }

    private Map<Long, BigDecimal> toSettledMap(List<Object[]> rows) {
        Map<Long, BigDecimal> map = new HashMap<>();
        for (Object[] row : rows) {
            Long doctorId = ((Number) row[0]).longValue();
            BigDecimal sum = row[1] instanceof BigDecimal bd ? bd : new BigDecimal(row[1].toString());
            map.put(doctorId, sum);
        }
        return map;
    }

    private OffsetDateTime resolveStart(LocalDate fromDate) {
        LocalDate effective = fromDate != null ? fromDate : LocalDate.of(1970, 1, 1);
        return effective.atStartOfDay().atOffset(OffsetDateTime.now().getOffset());
    }

    private OffsetDateTime resolveEnd(LocalDate toDate) {
        LocalDate effective = toDate != null ? toDate : LocalDate.of(2999, 12, 31);
        return effective.atTime(LocalTime.MAX).atOffset(OffsetDateTime.now().getOffset());
    }

    private String formatPatientName(Patient patient) {
        if (patient == null) return "—";
        String first = patient.getFirstName() != null ? patient.getFirstName().trim() : "";
        String last = patient.getLastName() != null ? patient.getLastName().trim() : "";
        String full = (first + " " + last).trim();
        return full.isEmpty() ? "Patient #" + patient.getId() : full;
    }

    private record BillingStats(long count, BigDecimal amountBilled) {}
}
