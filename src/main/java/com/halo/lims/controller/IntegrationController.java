package com.halo.lims.controller;

import com.halo.lims.dto.integration.BillIntegrationDto;
import com.halo.lims.dto.integration.LabPublicInfoDto;
import com.halo.lims.dto.integration.ReportDetailsIntegrationDto;
import com.halo.lims.dto.integration.ReportIntegrationDto;
import com.halo.lims.dto.integration.WalkInCheckInRequest;
import com.halo.lims.dto.integration.WalkInQueueEntryDto;
import com.halo.lims.service.InternalRequestAuthService;
import com.halo.lims.service.PhrIntegrationService;
import com.halo.lims.service.ReportStorageService;
import com.halo.lims.service.WalkInQueueService;
import com.halo.lims.util.PdfResponseHelper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/integration/phr")
public class IntegrationController {

    private final PhrIntegrationService phrIntegrationService;
    private final ReportStorageService reportStorageService;
    private final InternalRequestAuthService internalRequestAuthService;
    private final WalkInQueueService walkInQueueService;
    private final String reportStorageProvider;
    private final String reportStorageLocalBasePath;

    public IntegrationController(
            PhrIntegrationService phrIntegrationService,
            ReportStorageService reportStorageService,
            InternalRequestAuthService internalRequestAuthService,
            WalkInQueueService walkInQueueService,
            @Value("${app.report.storage.provider:local}") String reportStorageProvider,
            @Value("${app.report.storage.local.base-path:./data/lims-reports}") String reportStorageLocalBasePath
    ) {
        this.phrIntegrationService = phrIntegrationService;
        this.reportStorageService = reportStorageService;
        this.internalRequestAuthService = internalRequestAuthService;
        this.walkInQueueService = walkInQueueService;
        this.reportStorageProvider = reportStorageProvider;
        this.reportStorageLocalBasePath = reportStorageLocalBasePath;
    }

    @GetMapping("/storage-mode")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, String>> getStorageMode() {
        Map<String, String> response = new LinkedHashMap<>();
        response.put("provider", reportStorageProvider);
        response.put("localBasePath", reportStorageLocalBasePath);
        response.put("serviceImplementation", reportStorageService.getClass().getSimpleName());
        return ResponseEntity.ok(response);
    }

    @GetMapping("/reports")
    public ResponseEntity<List<ReportIntegrationDto>> getReports(
            HttpServletRequest request,
            @RequestParam String mobile
    ) {
        internalRequestAuthService.authorizeIntegrationCall(request, mobile);
        return ResponseEntity.ok(phrIntegrationService.getReports(mobile));
    }

    @GetMapping("/reports/{id}")
    public ResponseEntity<ReportDetailsIntegrationDto> getReportDetails(
            HttpServletRequest request,
            @PathVariable Integer id,
            @RequestParam String mobile
    ) {
        internalRequestAuthService.authorizeIntegrationCall(request, mobile);
        ReportDetailsIntegrationDto dto = phrIntegrationService.getReportDetails(id, mobile);
        return dto != null ? ResponseEntity.ok(dto) : ResponseEntity.notFound().build();
    }

    @GetMapping("/reports/{id}/pdf")
    public ResponseEntity<byte[]> getReportPdf(
            HttpServletRequest request,
            @PathVariable Integer id,
            @RequestParam String mobile,
            @RequestParam(defaultValue = "true") boolean withHeader,
            @RequestParam(defaultValue = "regular") String reportType
    ) {
        internalRequestAuthService.authorizeIntegrationCall(request, mobile);
        PhrIntegrationService.PdfPayload payload = phrIntegrationService.getReportPdf(id, mobile, withHeader, reportType);
        return payload != null ? PdfResponseHelper.inlinePdf(payload.bytes(), payload.filename()) : ResponseEntity.notFound().build();
    }

    @GetMapping("/bills")
    public ResponseEntity<List<BillIntegrationDto>> getBills(
            HttpServletRequest request,
            @RequestParam String mobile,
            @RequestParam(required = false) String patientName
    ) {
        internalRequestAuthService.authorizeIntegrationCall(request, mobile);
        return ResponseEntity.ok(phrIntegrationService.getBills(mobile, patientName));
    }

    @GetMapping("/analyte-history")
    public ResponseEntity<Map<String, Object>> getAnalyteHistory(
            HttpServletRequest request,
            @RequestParam String mobile,
            @RequestParam(required = false) String patientName
    ) {
        internalRequestAuthService.authorizeIntegrationCall(request, mobile);
        return ResponseEntity.ok(phrIntegrationService.getAnalyteHistory(mobile, patientName));
    }

    @GetMapping("/lab-info")
    public ResponseEntity<LabPublicInfoDto> getLabInfo(
            HttpServletRequest request,
            @RequestParam Integer orgId
    ) {
        internalRequestAuthService.authorizeServiceCall(request);
        return ResponseEntity.ok(walkInQueueService.getLabPublicInfo(orgId));
    }

    @PostMapping("/walkin-checkin")
    public ResponseEntity<WalkInQueueEntryDto> createWalkInCheckIn(
            HttpServletRequest request,
            @Valid @RequestBody WalkInCheckInRequest checkInRequest
    ) {
        internalRequestAuthService.authorizeIntegrationCall(request, checkInRequest.getMobile());
        return ResponseEntity.ok(walkInQueueService.createCheckIn(checkInRequest));
    }
}
