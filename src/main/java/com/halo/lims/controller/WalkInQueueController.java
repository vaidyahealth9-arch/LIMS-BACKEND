package com.halo.lims.controller;

import com.halo.lims.dto.integration.WalkInQueueEntryDto;
import com.halo.lims.service.WalkInQueueService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/walkin-queue")
public class WalkInQueueController {

    private final WalkInQueueService walkInQueueService;

    public WalkInQueueController(WalkInQueueService walkInQueueService) {
        this.walkInQueueService = walkInQueueService;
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

    @PostMapping("/{id}/dismiss")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'DOCTOR', 'TECHNICIAN')")
    public ResponseEntity<WalkInQueueEntryDto> dismissEntry(@PathVariable Integer id) {
        return ResponseEntity.ok(walkInQueueService.dismissEntry(id));
    }
}
