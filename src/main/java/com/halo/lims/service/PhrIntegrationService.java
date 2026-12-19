package com.halo.lims.service;

import com.halo.lims.dto.integration.AnalyteIntegrationDto;
import com.halo.lims.dto.integration.BillIntegrationDto;
import com.halo.lims.dto.integration.ReportDetailsIntegrationDto;
import com.halo.lims.dto.integration.ReportIntegrationDto;
import com.halo.lims.model.Bill;
import com.halo.lims.model.DiagnosticReport;
import com.halo.lims.model.Observation;
import com.halo.lims.model.Patient;
import com.halo.lims.model.ServiceRequest;
import com.halo.lims.model.ServiceRequestItem;
import com.halo.lims.repository.BillRepository;
import com.halo.lims.repository.DiagnosticReportRepository;
import com.halo.lims.repository.ObservationRepository;
import com.halo.lims.repository.PatientRepository;
import com.halo.lims.repository.ServiceRequestItemRepository;
import com.halo.lims.repository.ServiceRequestRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class PhrIntegrationService {

    private static final Logger log = LoggerFactory.getLogger(PhrIntegrationService.class);

    private final PatientRepository patientRepository;
    private final BillRepository billRepository;
    private final DiagnosticReportRepository diagnosticReportRepository;
    private final ReportService reportService;
    private final ServiceRequestRepository serviceRequestRepository;
    private final ServiceRequestItemRepository serviceRequestItemRepository;
    private final ObservationRepository observationRepository;
    private final TransactionTemplate readOnlyTxTemplate;

    public PhrIntegrationService(
            PatientRepository patientRepository,
            BillRepository billRepository,
            DiagnosticReportRepository diagnosticReportRepository,
            ReportService reportService,
            ServiceRequestRepository serviceRequestRepository,
            ServiceRequestItemRepository serviceRequestItemRepository,
            ObservationRepository observationRepository,
            PlatformTransactionManager transactionManager
    ) {
        this.patientRepository = patientRepository;
        this.billRepository = billRepository;
        this.diagnosticReportRepository = diagnosticReportRepository;
        this.reportService = reportService;
        this.serviceRequestRepository = serviceRequestRepository;
        this.serviceRequestItemRepository = serviceRequestItemRepository;
        this.observationRepository = observationRepository;
        this.readOnlyTxTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTxTemplate.setReadOnly(true);
    }

    @Transactional(readOnly = true)
    public List<ReportIntegrationDto> getReports(String mobile) {
        List<Patient> patients = findPatientsByMobile(mobile);
        if (patients.isEmpty()) {
            return new ArrayList<>();
        }

        List<ReportIntegrationDto> response = new ArrayList<>();
        for (Patient patient : patients) {
            String patientName = formatPatientName(patient);
            for (ServiceRequest req : serviceRequestRepository.findByPatient(patient)) {
                if ("cancelled".equalsIgnoreCase(req.getStatus())) {
                    continue;
                }
                DiagnosticReport report = diagnosticReportRepository.findByServiceRequest_Id(req.getId()).orElse(null);
                if (!isReportAuthorized(req, report)) {
                    continue;
                }
                List<ServiceRequestItem> items = serviceRequestItemRepository.findByServiceRequest(req);
                if (items.isEmpty()) {
                    continue;
                }

                ReportIntegrationDto dto = new ReportIntegrationDto();
                dto.serviceRequestId = req.getId();
                dto.encounterId = req.getEncounter() != null ? req.getEncounter().getId() : null;
                dto.status = resolveDisplayStatus(req);
                dto.localOrderValue = req.getLocalOrderValue();
                dto.createdAt = req.getCreatedAt() != null ? req.getCreatedAt().toString() : "";
                dto.patientName = patientName;
                dto.relationship = patient.getRelationship();
                dto.isDependent = patient.getIsDependent();
                dto.reportGcsUrl = report != null ? report.getReportGcsUrl() : null;
                if (req.getEncounter() != null && req.getEncounter().getServiceProvider() != null) {
                    dto.labName = req.getEncounter().getServiceProvider().getOrganizationName();
                }
                dto.tests = items.stream()
                        .filter(item -> item.getTest() != null)
                        .map(item -> item.getTest().getTestName())
                        .collect(Collectors.toList());
                response.add(dto);
            }
        }
        return response;
    }

    @Transactional(readOnly = true)
    public ReportDetailsIntegrationDto getReportDetails(Integer id, String mobile) {
        ServiceRequest req = requireAuthorizedServiceRequest(
                id, mobile, "Report results have not yet been approved by a pathologist."
        );
        if (req == null) {
            return null;
        }

        ReportDetailsIntegrationDto dto = new ReportDetailsIntegrationDto();
        dto.serviceRequestId = req.getId();
        dto.localOrderValue = req.getLocalOrderValue();
        dto.status = resolveDisplayStatus(req);
        dto.createdAt = req.getCreatedAt() != null ? req.getCreatedAt().toString() : "";
        dto.patientName = req.getPatient() != null ? formatPatientName(req.getPatient()) : null;

        DiagnosticReport report = diagnosticReportRepository.findByServiceRequest_Id(req.getId()).orElse(null);
        dto.reportGcsUrl = report != null ? report.getReportGcsUrl() : null;
        if (req.getEncounter() != null && req.getEncounter().getServiceProvider() != null) {
            dto.labName = req.getEncounter().getServiceProvider().getOrganizationName();
        }

        dto.analytes = observationRepository.findByServiceRequestId(id).stream().map(obs -> {
            AnalyteIntegrationDto analyte = new AnalyteIntegrationDto();
            analyte.name = obs.getAnalyte() != null ? obs.getAnalyte().getAnalyteName() : "Unknown";
            analyte.result = obs.getValueNumeric() != null ? obs.getValueNumeric().toString() : obs.getValueString();
            analyte.unit = obs.getUnit() != null ? obs.getUnit().getName() : "";
            analyte.referenceRange = obs.getReferenceRange() != null ? obs.getReferenceRange().getTextRange() : "";
            analyte.statusColor = resolveStatusColor(obs);
            analyte.testName = (obs.getAnalyte() != null && obs.getAnalyte().getParentTest() != null)
                    ? obs.getAnalyte().getParentTest().getTestName()
                    : null;
            return analyte;
        }).collect(Collectors.toList());

        return dto;
    }

    public PdfPayload getReportPdf(Integer id, String mobile, boolean withHeader, String reportType) {
        Boolean authorized = readOnlyTxTemplate.execute(status ->
                requireAuthorizedServiceRequest(
                        id, mobile, "Report PDF is unavailable until approved by a pathologist."
                ) != null
        );
        if (!Boolean.TRUE.equals(authorized)) {
            return null;
        }

        try {
            byte[] pdfBytes = reportService.getStoredOrGeneratedPdfReport(id, withHeader, reportType);
            String filename = reportService.resolvePdfFileName(id, reportType);
            return new PdfPayload(pdfBytes, filename);
        } catch (IllegalStateException ex) {
            String detail = ex.getMessage();
            if (ex.getCause() != null && ex.getCause().getMessage() != null) {
                detail += " | root cause: " + ex.getCause().getMessage();
            }
            log.warn("Report PDF generation failed for serviceRequest={}: {}", id, detail, ex);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, detail, ex);
        } catch (RuntimeException ex) {
            log.error("Unexpected error generating PDF for serviceRequest={}", id, ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "PDF generation failed: " + ex.getMessage(), ex);
        }
    }

    @Transactional(readOnly = true)
    public List<BillIntegrationDto> getBills(String mobile, String patientName) {
        List<Patient> patients = filterByPatientName(findPatientsByMobile(mobile), patientName);
        if (patients.isEmpty()) {
            return new ArrayList<>();
        }

        List<BillIntegrationDto> response = new ArrayList<>();
        for (Patient patient : patients) {
            String pName = formatPatientName(patient);
            for (Bill bill : billRepository.findByPatient(patient)) {
                BillIntegrationDto dto = new BillIntegrationDto();
                dto.billId = bill.getId();
                dto.invoiceNumber = bill.getInvoiceNumber();
                dto.status = bill.getStatus();
                dto.netAmount = bill.getNetAmount();
                dto.amountPaid = bill.getPaidAmount();
                dto.amountDue = bill.getDueAmount();
                dto.totalAmount = bill.getTotalAmount();
                dto.discountAmount = bill.getDiscountAmount();
                dto.paymentMethod = bill.getPaymentMethod();
                dto.invoiceDate = bill.getInvoiceDate() != null ? bill.getInvoiceDate().toString() : "";
                dto.patientName = pName;
                response.add(dto);
            }
        }
        return response;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getAnalyteHistory(String mobile, String patientName) {
        List<Patient> patients = filterByPatientName(findPatientsByMobile(mobile), patientName);
        if (patients.isEmpty()) {
            return Map.of("tests", new ArrayList<>());
        }

        List<Observation> observations = observationRepository.findByPatientInOrderByEffectiveDateTimeDesc(patients);
        Map<String, List<Observation>> byAnalyte = new LinkedHashMap<>();
        for (Observation obs : observations) {
            if (obs.getAnalyte() == null || obs.getValueNumeric() == null || "cancelled".equalsIgnoreCase(obs.getStatus())) {
                continue;
            }
            if (!"final".equalsIgnoreCase(obs.getStatus())) {
                continue;
            }
            if (obs.getServiceRequest() != null && !isReportAuthorized(obs.getServiceRequest())) {
                continue;
            }
            byAnalyte.computeIfAbsent(obs.getAnalyte().getAnalyteName(), k -> new ArrayList<>()).add(obs);
        }

        List<Map<String, Object>> analytesList = new ArrayList<>();
        for (Map.Entry<String, List<Observation>> entry : byAnalyte.entrySet()) {
            List<Observation> history = entry.getValue();
            if (history.isEmpty()) continue;

            Observation currentObs = history.get(0);
            List<Map<String, Object>> historyList = new ArrayList<>();
            for (Observation obs : history) {
                Map<String, Object> h = new LinkedHashMap<>();
                h.put("date", obs.getEffectiveDateTime() != null ? obs.getEffectiveDateTime().toLocalDate().toString() : "");
                h.put("value", obs.getValueNumeric().toString());
                h.put("status", resolveHistoryStatus(obs));
                historyList.add(h);
            }

            String trend = "stable";
            String prevValue = null;
            String prevDate = null;
            if (history.size() > 1) {
                Observation prevObs = history.get(1);
                prevValue = prevObs.getValueNumeric().toString();
                prevDate = prevObs.getEffectiveDateTime() != null ? prevObs.getEffectiveDateTime().toLocalDate().toString() : "";
                double curr = currentObs.getValueNumeric().doubleValue();
                double prev = prevObs.getValueNumeric().doubleValue();
                if (curr > prev) trend = "up";
                else if (curr < prev) trend = "down";
            }

            Map<String, Object> analyteMap = new LinkedHashMap<>();
            analyteMap.put("name", entry.getKey());
            analyteMap.put("unit", currentObs.getUnit() != null ? currentObs.getUnit().getName() : "");
            analyteMap.put("reference_range", currentObs.getReferenceRange() != null ? currentObs.getReferenceRange().getTextRange() : "");
            analyteMap.put("current_value", currentObs.getValueNumeric().toString());
            analyteMap.put("previous_value", prevValue);
            analyteMap.put("current_date", currentObs.getEffectiveDateTime() != null ? currentObs.getEffectiveDateTime().toLocalDate().toString() : "");
            analyteMap.put("previous_date", prevDate);
            analyteMap.put("status_color", resolveStatusColor(currentObs));
            analyteMap.put("trend", trend);
            analyteMap.put("history", historyList);
            analytesList.add(analyteMap);
        }

        Map<String, Object> testMap = new LinkedHashMap<>();
        testMap.put("test_name", "All Biomarkers");
        testMap.put("analytes", analytesList);
        return Map.of("tests", List.of(testMap));
    }

    private ServiceRequest requireAuthorizedServiceRequest(Integer id, String mobile, String forbiddenMsg) {
        ServiceRequest req = serviceRequestRepository.findById(id).orElse(null);
        if (req == null || !canAccessServiceRequest(req, mobile)) {
            return null;
        }
        if (!isReportAuthorized(req)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, forbiddenMsg);
        }
        return req;
    }

    private boolean isReportAuthorized(ServiceRequest req) {
        if (req == null) return false;
        if (isEncounterApprovedOrCompleted(req)) {
            return true;
        }
        Optional<DiagnosticReport> rep = diagnosticReportRepository.findByServiceRequest_Id(req.getId());
        return rep.isPresent() && isReportFinal(rep.get());
    }

    private boolean isReportAuthorized(ServiceRequest req, DiagnosticReport report) {
        if (req == null) return false;
        if (isEncounterApprovedOrCompleted(req)) {
            return true;
        }
        return isReportFinal(report);
    }

    private boolean isEncounterApprovedOrCompleted(ServiceRequest req) {
        if (req.getEncounter() != null && req.getEncounter().getStatus() != null) {
            String s = req.getEncounter().getStatus().trim().toLowerCase();
            return "approved".equals(s) || "completed".equals(s);
        }
        return false;
    }

    private boolean isReportFinal(DiagnosticReport report) {
        return report != null && report.getStatus() != null && "final".equalsIgnoreCase(report.getStatus().trim());
    }

    private String resolveDisplayStatus(ServiceRequest req) {
        if (req.getEncounter() != null) {
            String encStatus = req.getEncounter().getStatus();
            if ("APPROVED".equalsIgnoreCase(encStatus) || "COMPLETED".equalsIgnoreCase(encStatus)) {
                return "completed";
            }
        }
        return req.getStatus();
    }

    private List<Patient> findPatientsByMobile(String mobile) {
        String normalizedMobile = Patient.normalizePhone(mobile);
        if (normalizedMobile == null) {
            return new ArrayList<>();
        }
        return patientRepository.findByContactPhoneNormalized(normalizedMobile);
    }

    private List<Patient> filterByPatientName(List<Patient> patients, String patientName) {
        if (patientName == null || patientName.trim().isEmpty()) {
            return patients;
        }
        String target = patientName.toLowerCase().trim();
        return patients.stream()
                .filter(p -> formatPatientName(p).toLowerCase().equals(target))
                .collect(Collectors.toList());
    }

    private boolean canAccessServiceRequest(ServiceRequest serviceRequest, String mobile) {
        if (serviceRequest == null || serviceRequest.getPatient() == null) {
            return false;
        }
        Integer patientId = serviceRequest.getPatient().getId();
        return findPatientsByMobile(mobile).stream().map(Patient::getId).anyMatch(patientId::equals);
    }

    private static String formatPatientName(Patient patient) {
        String first = patient.getFirstName() != null ? patient.getFirstName() : "";
        String last = patient.getLastName() != null ? patient.getLastName() : "";
        return (first + " " + last).trim();
    }

    private static String resolveStatusColor(Observation obs) {
        String statusColor = "GREEN";
        if (obs.getValueNumeric() != null && obs.getReferenceRange() != null) {
            double val = obs.getValueNumeric().doubleValue();
            Double low = obs.getReferenceRange().getLowValue() != null ? obs.getReferenceRange().getLowValue().doubleValue() : null;
            Double high = obs.getReferenceRange().getHighValue() != null ? obs.getReferenceRange().getHighValue().doubleValue() : null;
            if ((low != null && val < low) || (high != null && val > high)) {
                statusColor = "RED";
            } else if (low != null && high != null && (high - low) > 0) {
                double band = (high - low) * 0.1;
                if (val <= (low + band) || val >= (high - band)) {
                    statusColor = "AMBER";
                }
            }
        }
        if ("GREEN".equals(statusColor) && obs.getInterpretationCode() != null) {
            String code = obs.getInterpretationCode().trim().toUpperCase();
            if (code.equals("H") || code.equals("HH") || code.equals("L") || code.equals("LL") || code.equals("A")
                    || code.contains("ABNORMAL") || code.contains("POSITIVE") || code.contains("REACTIVE")
                    || code.equals("POS") || code.equals("R")) {
                statusColor = "RED";
            } else if (code.contains("BORDERLINE") || code.contains("WARN") || code.contains("AMBER")) {
                statusColor = "AMBER";
            }
        }
        return statusColor;
    }

    private static String resolveHistoryStatus(Observation obs) {
        String status = "normal";
        if (obs.getReferenceRange() != null) {
            double val = obs.getValueNumeric().doubleValue();
            Double low = obs.getReferenceRange().getLowValue() != null ? obs.getReferenceRange().getLowValue().doubleValue() : null;
            Double high = obs.getReferenceRange().getHighValue() != null ? obs.getReferenceRange().getHighValue().doubleValue() : null;
            if (low != null && val < low) status = "low";
            else if (high != null && val > high) status = "high";
        }
        if ("normal".equals(status) && obs.getInterpretationCode() != null) {
            String code = obs.getInterpretationCode().trim().toUpperCase();
            if (code.equals("L") || code.equals("LL")) status = "low";
            else if (code.equals("H") || code.equals("HH") || code.equals("A") || code.contains("ABNORMAL")) status = "high";
        }
        return status;
    }

    public record PdfPayload(byte[] bytes, String filename) {
    }
}
