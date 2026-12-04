package com.halo.lims.service;

import com.halo.lims.constant.ServiceRequestStatus;
import com.halo.lims.dto.dashboard.DashboardResponse;
import com.halo.lims.model.Patient;
import com.halo.lims.model.ServiceRequest;
import com.halo.lims.model.User;
import com.halo.lims.repository.BillRepository;
import com.halo.lims.repository.PatientRepository;
import com.halo.lims.repository.ServiceRequestItemRepository;
import com.halo.lims.repository.ServiceRequestRepository;
import com.halo.lims.security.SecurityService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class DashboardService {

    private static final ZoneId LAB_ZONE = ZoneId.of("Asia/Kolkata");

    private final PatientRepository patientRepository;
    private final BillRepository billRepository;
    private final ServiceRequestRepository serviceRequestRepository;
    private final ServiceRequestItemRepository serviceRequestItemRepository;
    private final SecurityService securityService;

    public DashboardService(
            PatientRepository patientRepository,
            BillRepository billRepository,
            ServiceRequestRepository serviceRequestRepository,
            ServiceRequestItemRepository serviceRequestItemRepository,
            SecurityService securityService
    ) {
        this.patientRepository = patientRepository;
        this.billRepository = billRepository;
        this.serviceRequestRepository = serviceRequestRepository;
        this.serviceRequestItemRepository = serviceRequestItemRepository;
        this.securityService = securityService;
    }

    public DashboardResponse getDashboardData(int requestedDays) {
        int days = normalizeDays(requestedDays);
        DashboardResponse response = new DashboardResponse();

        Integer organizationId = getCurrentOrganizationId();
        if (organizationId == null) {
            return response;
        }

        LocalDate today = LocalDate.now(LAB_ZONE);
        OffsetDateTime startOfDay = today.atStartOfDay(LAB_ZONE).toOffsetDateTime();
        OffsetDateTime endOfDay = today.atTime(LocalTime.MAX).atZone(LAB_ZONE).toOffsetDateTime();
        OffsetDateTime periodStart = today.minusDays(days - 1L).atStartOfDay(LAB_ZONE).toOffsetDateTime();

        response.setNewPatientsToday(patientRepository.countByOrganizationIdAndCreatedAtBetween(organizationId, startOfDay, endOfDay));
        response.setTotalPatients(patientRepository.countByOrganizationId(organizationId));

        BigDecimal revToday = billRepository.sumNetAmountByOrganizationIdAndInvoiceDateBetween(organizationId, startOfDay, endOfDay);
        response.setRevenueToday(revToday != null ? revToday : BigDecimal.ZERO);

        BigDecimal colToday = billRepository.sumPaidAmountByOrganizationIdAndInvoiceDateBetween(organizationId, startOfDay, endOfDay);
        response.setCollectedToday(colToday != null ? colToday : BigDecimal.ZERO);

        String activeCode = ServiceRequestStatus.ACTIVE.getCode();
        String completedCode = ServiceRequestStatus.COMPLETED.getCode();
        response.setPendingServiceRequests(serviceRequestRepository.countByPatient_OrganizationIdAndStatus(organizationId, activeCode));
        response.setUrgentPendingCount(serviceRequestRepository.countUrgentByOrganizationAndStatus(organizationId, activeCode));
        response.setCompletedToday(serviceRequestRepository.countByOrganizationAndStatusAndUpdatedAtBetween(organizationId, completedCode, startOfDay, endOfDay));

        Double avgTat = serviceRequestRepository.findAverageTatHoursByOrganization(organizationId, completedCode, periodStart);
        response.setAverageTat(avgTat != null ? Math.max(0.0, avgTat) : 0.0);

        populatePeriodFinancials(response, organizationId, periodStart);
        response.setWeeklyRevenue(getDailyFinancialSeries(organizationId, today, days, periodStart));
        response.setRecentWorklist(getRecentWorklist(organizationId, activeCode));
        response.setTopReferrers(getTopReferrers(organizationId, periodStart));
        response.setTopTests(getTopTests(organizationId, periodStart));

        return response;
    }

    private int normalizeDays(int requestedDays) {
        if (requestedDays == 1 || requestedDays == 30 || requestedDays == 90) {
            return requestedDays;
        }
        return 7;
    }

    private void populatePeriodFinancials(DashboardResponse response, Integer organizationId, OffsetDateTime periodStart) {
        List<Object[]> totals = billRepository.findPeriodFinancialTotalsByOrganization(organizationId, periodStart);
        BigDecimal billed = BigDecimal.ZERO;
        BigDecimal collected = BigDecimal.ZERO;
        BigDecimal dues = BigDecimal.ZERO;
        long count = 0;

        if (totals != null && !totals.isEmpty()) {
            Object[] row = totals.get(0);
            billed = row[0] != null ? (BigDecimal) row[0] : BigDecimal.ZERO;
            collected = row[1] != null ? (BigDecimal) row[1] : BigDecimal.ZERO;
            dues = row[2] != null ? (BigDecimal) row[2] : BigDecimal.ZERO;
            count = row[3] != null ? ((Number) row[3]).longValue() : 0L;
        }

        response.setTotalBilled(billed);
        response.setTotalCollected(collected);
        response.setPendingDues(dues);
        response.setInvoicesCount(count);
        response.setPendingInvoicesCount(billRepository.countPendingDueBillsByOrganization(organizationId));

        if (billed.compareTo(BigDecimal.ZERO) > 0) {
            double efficiency = collected.multiply(BigDecimal.valueOf(100))
                    .divide(billed, 1, RoundingMode.HALF_UP)
                    .doubleValue();
            response.setCollectionEfficiencyPct(Math.min(100.0, Math.max(0.0, efficiency)));
        } else {
            response.setCollectionEfficiencyPct(0.0);
        }
    }

    private List<Map<String, Object>> getDailyFinancialSeries(Integer organizationId, LocalDate today, int days, OffsetDateTime periodStart) {
        List<Object[]> results = billRepository.findDailyFinancialSummaryByOrganization(organizationId, periodStart);
        Map<LocalDate, Object[]> byDate = new HashMap<>();
        for (Object[] row : results) {
            if (row[0] instanceof java.sql.Date sqlDate) {
                byDate.put(sqlDate.toLocalDate(), row);
            } else if (row[0] instanceof LocalDate localDate) {
                byDate.put(localDate, row);
            }
        }

        List<Map<String, Object>> series = new ArrayList<>(days);
        for (int i = days - 1; i >= 0; i--) {
            LocalDate date = today.minus(i, ChronoUnit.DAYS);
            Object[] row = byDate.get(date);
            BigDecimal billed = row != null && row[1] != null ? (BigDecimal) row[1] : BigDecimal.ZERO;
            BigDecimal collected = row != null && row[2] != null ? (BigDecimal) row[2] : BigDecimal.ZERO;
            long billCount = row != null && row[3] != null ? ((Number) row[3]).longValue() : 0L;

            Map<String, Object> dayEntry = new HashMap<>();
            dayEntry.put("date", date);
            dayEntry.put("revenue", billed);
            dayEntry.put("collected", collected);
            dayEntry.put("billCount", billCount);
            series.add(dayEntry);
        }
        return series;
    }

    private List<Map<String, Object>> getRecentWorklist(Integer organizationId, String activeCode) {
        List<ServiceRequest> requests = serviceRequestRepository.findRecentWorklistByOrganizationAndStatus(
                organizationId, activeCode, PageRequest.of(0, 8));
        if (requests.isEmpty()) {
            return Collections.emptyList();
        }

        List<Integer> ids = requests.stream().map(ServiceRequest::getId).toList();
        Map<Integer, Long> testCounts = new HashMap<>();
        for (Object[] row : serviceRequestItemRepository.countItemsByServiceRequestIds(ids)) {
            testCounts.put((Integer) row[0], ((Number) row[1]).longValue());
        }

        List<Map<String, Object>> worklist = new ArrayList<>(requests.size());
        for (ServiceRequest sr : requests) {
            Patient p = sr.getPatient();
            String fullName = p != null
                    ? (p.getFirstName() + (p.getLastName() != null && !p.getLastName().isBlank() ? " " + p.getLastName() : "")).trim()
                    : "Unknown Patient";

            Map<String, Object> item = new HashMap<>();
            item.put("id", sr.getId());
            item.put("orderCode", sr.getLocalOrderValue());
            item.put("patientName", fullName);
            item.put("patientMrn", p != null ? p.getLocalMrnValue() : "");
            item.put("priority", sr.getPriority() != null ? sr.getPriority() : "routine");
            item.put("status", sr.getStatus());
            item.put("orderDate", sr.getOrderDate());
            item.put("testCount", testCounts.getOrDefault(sr.getId(), 0L));
            worklist.add(item);
        }
        return worklist;
    }

    private List<Map<String, Object>> getTopReferrers(Integer organizationId, OffsetDateTime periodStart) {
        List<Object[]> rows = billRepository.findTopReferringDoctorsByOrganization(organizationId, periodStart, PageRequest.of(0, 5));
        List<Map<String, Object>> list = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            Map<String, Object> entry = new HashMap<>();
            entry.put("doctorName", row[0]);
            entry.put("clinicName", row[1]);
            entry.put("billCount", ((Number) row[2]).longValue());
            entry.put("totalRevenue", row[3] != null ? row[3] : BigDecimal.ZERO);
            list.add(entry);
        }
        return list;
    }

    private List<Map<String, Object>> getTopTests(Integer organizationId, OffsetDateTime periodStart) {
        List<Object[]> rows = serviceRequestItemRepository.findTopOrderedTestsByOrganization(organizationId, periodStart, PageRequest.of(0, 5));
        List<Map<String, Object>> list = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            Map<String, Object> entry = new HashMap<>();
            entry.put("testName", row[0]);
            entry.put("orderCount", ((Number) row[1]).longValue());
            list.add(entry);
        }
        return list;
    }

    private Integer getCurrentOrganizationId() {
        return securityService.getCurrentOrganizationId();
    }
}
