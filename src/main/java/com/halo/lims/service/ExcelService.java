package com.halo.lims.service;

import com.halo.lims.dto.billing.BillResponse;
import com.halo.lims.dto.patient.PatientExportRowDto;
import com.halo.lims.model.Organization;
import com.halo.lims.model.Patient;
import com.halo.lims.model.Bill;
import com.halo.lims.repository.OrganizationRepository;
import com.halo.lims.repository.PatientRepository;
import com.halo.lims.repository.BillRepository;
import com.halo.lims.security.SecurityService;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ExcelService {

    private static final Logger logger = LoggerFactory.getLogger(ExcelService.class);

    private final PatientRepository patientRepository;
    private final BillRepository billRepository;
    private final BillingService billingService;
    private final OrganizationRepository organizationRepository;
    private final SecurityService securityService;

    public ExcelService(PatientRepository patientRepository, BillRepository billRepository, BillingService billingService, OrganizationRepository organizationRepository, SecurityService securityService) {
        this.patientRepository = patientRepository;
        this.billRepository = billRepository;
        this.billingService = billingService;
        this.organizationRepository = organizationRepository;
        this.securityService = securityService;
    }

    public void importPatients(MultipartFile file) {
        Integer orgId = securityService.getCurrentOrganizationId();
        if (orgId == null) {
            throw new IllegalStateException("No authenticated organization context for patient import");
        }
        Organization organization = organizationRepository.findById(orgId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + orgId));

        try (Workbook workbook = new XSSFWorkbook(file.getInputStream())) {
            Sheet sheet = workbook.getSheetAt(0);
            Iterator<Row> rows = sheet.iterator();

            List<Patient> patients = new ArrayList<>();

            int rowNumber = 0;
            Map<String, Integer> columnMap = new HashMap<>();
            while (rows.hasNext()) {
                Row currentRow = rows.next();

                // skip header
                if (rowNumber == 0) {
                    for (Cell cell : currentRow) {
                        columnMap.put(cell.getStringCellValue(), cell.getColumnIndex());
                    }
                    rowNumber++;
                    continue;
                }

                try {
                    Patient patient = new Patient();
                    patient.setOrganization(organization);
                    patient.setFirstName(getStringCellValue(currentRow.getCell(columnMap.get("First Name"))));
                    patient.setLastName(getStringCellValue(currentRow.getCell(columnMap.get("Last Name"))));
                    patient.setGender(getStringCellValue(currentRow.getCell(columnMap.get("Gender"))));
                    patient.setDateOfBirth(getLocalDateCellValue(currentRow.getCell(columnMap.get("Date of Birth"))));
                    patient.setContactPhone(getStringCellValue(currentRow.getCell(columnMap.get("Phone"))));
                    patient.setContactEmail(getStringCellValue(currentRow.getCell(columnMap.get("Email"))));

                    patients.add(patient);
                } catch (Exception e) {
                    // Log the error and continue to the next row
                    logger.error("Error processing row " + rowNumber + ": " + e.getMessage());
                }
                rowNumber++;
            }

            patientRepository.saveAll(patients);
        } catch (IOException e) {
            throw new RuntimeException("fail to parse Excel file: " + e.getMessage());
        }
    }

    public ByteArrayInputStream exportPatients(List<Patient> patients) throws IOException {
        String[] columns = {
                "ID",
                "MRN",
                "First Name",
                "Last Name",
                "Gender",
                "Date of Birth",
                "Phone",
                "Email",
                "Tests Done",
                "Invoice Numbers",
                "Bill Statuses",
                "Total Billed",
                "Total Paid",
                "Total Due",
                "Last Payment Method",
                "Last Payment Date"
        };

        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream();) {
            Sheet sheet = workbook.createSheet("Patients");

            Row headerRow = sheet.createRow(0);

            for (int col = 0; col < columns.length; col++) {
                Cell cell = headerRow.createCell(col);
                cell.setCellValue(columns[col]);
            }

            List<PatientExportRowDto> exportRows = buildPatientExportRows(patients);
            int rowIdx = 1;
            for (PatientExportRowDto dto : exportRows) {
                Row row = sheet.createRow(rowIdx++);
                row.createCell(0).setCellValue(dto.getId() != null ? dto.getId() : 0);
                row.createCell(1).setCellValue(dto.getMrn());
                row.createCell(2).setCellValue(dto.getFirstName());
                row.createCell(3).setCellValue(dto.getLastName());
                row.createCell(4).setCellValue(dto.getGender());
                if (dto.getDateOfBirth() != null) {
                    row.createCell(5).setCellValue(dto.getDateOfBirth());
                }
                row.createCell(6).setCellValue(dto.getContactPhone());
                row.createCell(7).setCellValue(dto.getContactEmail());
                row.createCell(8).setCellValue(dto.getTestsDone());
                row.createCell(9).setCellValue(dto.getInvoiceNumbers());
                row.createCell(10).setCellValue(dto.getBillStatuses());
                row.createCell(11).setCellValue(safeBigDecimal(dto.getTotalBilled()).doubleValue());
                row.createCell(12).setCellValue(safeBigDecimal(dto.getTotalPaid()).doubleValue());
                row.createCell(13).setCellValue(safeBigDecimal(dto.getTotalDue()).doubleValue());
                row.createCell(14).setCellValue(dto.getLastPaymentMethod());
                row.createCell(15).setCellValue(dto.getLastPaymentDate());
            }

            workbook.write(out);
            return new ByteArrayInputStream(out.toByteArray());
        }
    }

    public List<PatientExportRowDto> buildPatientExportRows(List<Patient> patients) {
        if (patients == null || patients.isEmpty()) {
            return List.of();
        }

        List<Integer> patientIds = patients.stream()
                .map(Patient::getId)
                .filter(id -> id != null)
                .collect(Collectors.toList());

        Map<Integer, List<BillResponse>> billsByPatientId = new HashMap<>();
        if (!patientIds.isEmpty()) {
            List<Bill> allBills = billRepository.findByPatient_IdIn(patientIds);
            for (Bill bill : allBills) {
                if (bill.getPatient() == null || bill.getPatient().getId() == null) {
                    continue;
                }
                Integer pid = bill.getPatient().getId();
                billsByPatientId
                        .computeIfAbsent(pid, k -> new ArrayList<>())
                        .add(billingService.getBillById(bill.getId()));
            }
        }

        List<PatientExportRowDto> rows = new ArrayList<>(patients.size());
        for (Patient patient : patients) {
            List<BillResponse> billResponses = billsByPatientId.getOrDefault(patient.getId(), List.of());
            Set<String> testNames = new LinkedHashSet<>();
            Set<String> invoiceNumbers = new LinkedHashSet<>();
            Set<String> billStatuses = new LinkedHashSet<>();

            java.math.BigDecimal totalBilled = java.math.BigDecimal.ZERO;
            java.math.BigDecimal totalPaid = java.math.BigDecimal.ZERO;
            java.math.BigDecimal totalDue = java.math.BigDecimal.ZERO;
            String lastPaymentMethod = "";
            String lastPaymentDate = "";

            for (BillResponse billResponse : billResponses) {
                if (billResponse.getInvoiceNumber() != null) {
                    invoiceNumbers.add(billResponse.getInvoiceNumber());
                }
                if (billResponse.getStatus() != null) {
                    billStatuses.add(billResponse.getStatus());
                }
                totalBilled = totalBilled.add(safeBigDecimal(billResponse.getNetAmount()));
                totalPaid = totalPaid.add(safeBigDecimal(billResponse.getPaidAmount()));
                totalDue = totalDue.add(safeBigDecimal(billResponse.getDueAmount()));
                if (billResponse.getPaymentMethod() != null && !billResponse.getPaymentMethod().isBlank()) {
                    lastPaymentMethod = billResponse.getPaymentMethod();
                }
                if (billResponse.getPaymentDate() != null) {
                    lastPaymentDate = billResponse.getPaymentDate().toString();
                }

                if (billResponse.getServiceRequests() != null) {
                    billResponse.getServiceRequests().forEach(serviceRequest -> {
                        if (serviceRequest.getRequestedTests() != null) {
                            serviceRequest.getRequestedTests().forEach(test -> {
                                if (test.getTestName() != null && !test.getTestName().isBlank()) {
                                    testNames.add(test.getTestName());
                                }
                            });
                        }
                    });
                }
            }

            PatientExportRowDto dto = new PatientExportRowDto();
            dto.setId(patient.getId());
            dto.setMrn(patient.getLocalMrnValue());
            dto.setFirstName(patient.getFirstName());
            dto.setLastName(patient.getLastName());
            dto.setGender(patient.getGender());
            dto.setDateOfBirth(patient.getDateOfBirth() != null ? patient.getDateOfBirth().toString() : null);
            dto.setContactPhone(patient.getContactPhone());
            dto.setContactEmail(patient.getContactEmail());
            dto.setTestsDone(String.join(", ", testNames));
            dto.setInvoiceNumbers(String.join(", ", invoiceNumbers));
            dto.setBillStatuses(String.join(", ", billStatuses));
            dto.setTotalBilled(totalBilled);
            dto.setTotalPaid(totalPaid);
            dto.setTotalDue(totalDue);
            dto.setLastPaymentMethod(lastPaymentMethod);
            dto.setLastPaymentDate(lastPaymentDate);
            rows.add(dto);
        }

        return rows;
    }

    private java.math.BigDecimal safeBigDecimal(java.math.BigDecimal value) {
        return value == null ? java.math.BigDecimal.ZERO : value;
    }

    private String getStringCellValue(Cell cell) {
        if (cell == null) {
            return null;
        }
        switch (cell.getCellType()) {
            case STRING:
                return cell.getStringCellValue();
            case NUMERIC:
                return String.valueOf(cell.getNumericCellValue());
            default:
                return null;
        }
    }

    private LocalDate getLocalDateCellValue(Cell cell) {
        if (cell == null) {
            return null;
        }
        switch (cell.getCellType()) {
            case STRING:
                String dateString = cell.getStringCellValue();
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern("[yyyy-MM-dd][MM/dd/yyyy][M/d/yy]");
                return LocalDate.parse(dateString, formatter);
            case NUMERIC:
                return cell.getLocalDateTimeCellValue().toLocalDate();
            default:
                return null;
        }
    }
}
