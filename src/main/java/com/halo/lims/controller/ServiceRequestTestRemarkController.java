package com.halo.lims.controller;

import com.halo.lims.model.ServiceRequestTestRemark;
import com.halo.lims.service.ReportRemarkService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/service-requests/{serviceRequestId}/test-remarks")
public class ServiceRequestTestRemarkController {

    private final ReportRemarkService reportRemarkService;

    public ServiceRequestTestRemarkController(ReportRemarkService reportRemarkService) {
        this.reportRemarkService = reportRemarkService;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<ServiceRequestTestRemark>> getRemarks(@PathVariable Integer serviceRequestId) {
        return ResponseEntity.ok(reportRemarkService.getTestRemarks(serviceRequestId));
    }

    @PutMapping("/{testId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ServiceRequestTestRemark> upsertRemark(
            @PathVariable Integer serviceRequestId,
            @PathVariable Integer testId,
            @RequestBody Map<String, String> body) {
        ServiceRequestTestRemark saved = reportRemarkService.upsertTestRemark(
                serviceRequestId, testId, body.get("remarkText"), body.get("authorName"));
        return saved != null ? ResponseEntity.ok(saved) : ResponseEntity.noContent().build();
    }
}
