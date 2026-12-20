package com.halo.lims.controller;

import com.halo.lims.dto.integration.WalkInQueueEntryDto;
import com.halo.lims.service.WalkInQueueService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/walkin-queue")
public class WalkInQueueController {

    private final WalkInQueueService walkInQueueService;
    private final String phrWebUrl;

    public WalkInQueueController(
            WalkInQueueService walkInQueueService,
            @Value("${app.phr.web-url:http://localhost:5173}") String phrWebUrl
    ) {
        this.walkInQueueService = walkInQueueService;
        this.phrWebUrl = phrWebUrl != null ? phrWebUrl.trim() : "http://localhost:5173";
    }

    @GetMapping("/config")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'DOCTOR', 'TECHNICIAN')")
    public ResponseEntity<Map<String, String>> getConfig() {
        return ResponseEntity.ok(Map.of("phrWebUrl", phrWebUrl));
    }

    @GetMapping("/today")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'DOCTOR', 'TECHNICIAN')")
    public ResponseEntity<List<WalkInQueueEntryDto>> getTodayQueue(
            @RequestParam(required = false) Integer organizationId
    ) {
        return ResponseEntity.ok(walkInQueueService.getTodayWaitingQueue(organizationId));
    }

    @PostMapping("/{id}/admit")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'DOCTOR', 'TECHNICIAN')")
    public ResponseEntity<WalkInQueueService.AdmitResult> admitEntry(@PathVariable Integer id) {
        return ResponseEntity.ok(walkInQueueService.admitEntry(id));
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'DOCTOR', 'TECHNICIAN')")
    public ResponseEntity<WalkInQueueEntryDto> completeEntry(@PathVariable Integer id) {
        return ResponseEntity.ok(walkInQueueService.completeEntry(id));
    }

    @PostMapping("/{id}/dismiss")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'DOCTOR', 'TECHNICIAN')")
    public ResponseEntity<WalkInQueueEntryDto> dismissEntry(@PathVariable Integer id) {
        return ResponseEntity.ok(walkInQueueService.dismissEntry(id));
    }
}
