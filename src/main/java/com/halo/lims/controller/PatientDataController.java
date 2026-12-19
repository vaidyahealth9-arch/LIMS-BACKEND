package com.halo.lims.controller;

import com.halo.lims.dto.patient.PatientExportRowDto;
import com.halo.lims.service.ExcelService;
import com.halo.lims.service.PatientDataService;
import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@RestController
@RequestMapping("/api/patients/data")
public class PatientDataController {

    private final ExcelService excelService;
    private final PatientDataService patientDataService;

    public PatientDataController(ExcelService excelService, PatientDataService patientDataService) {
        this.excelService = excelService;
        this.patientDataService = patientDataService;
    }

    @PostMapping("/import")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST')")
    public ResponseEntity<String> importPatients(@RequestParam("file") MultipartFile file) {
        try {
            excelService.importPatients(file);
            return ResponseEntity.ok("Patients imported successfully");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Error importing patients. Please check the file format and try again.");
        }
    }

    @GetMapping("/preview")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'DOCTOR', 'TECHNICIAN') and @securityService.isUserInOrganization(#organizationId)")
    public ResponseEntity<Page<PatientExportRowDto>> previewPatients(
            @RequestParam("organizationId") Integer organizationId,
            @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(value = "gender", required = false) String gender,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "10") int size) {
        return ResponseEntity.ok(
                patientDataService.previewPatients(organizationId, startDate, endDate, gender, search, page, size)
        );
    }

    @GetMapping("/export")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'DOCTOR', 'TECHNICIAN') and @securityService.isUserInOrganization(#organizationId)")
    public ResponseEntity<InputStreamResource> exportPatients(
            @RequestParam("organizationId") Integer organizationId,
            @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(value = "gender", required = false) String gender,
            @RequestParam(value = "search", required = false) String search) throws IOException {
        ByteArrayInputStream in = patientDataService.exportPatients(organizationId, startDate, endDate, gender, search);

        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm"));
        HttpHeaders headers = new HttpHeaders();
        headers.add("Content-Disposition", "attachment; filename=Patients_Export_ORG" + organizationId + "_" + timestamp + ".xlsx");

        return ResponseEntity
                .ok()
                .headers(headers)
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(new InputStreamResource(in));
    }
}
