package com.halo.lims.controller;

import com.halo.lims.model.TransitManifest;
import com.halo.lims.service.TransitManifestService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/transit-manifests")
public class TransitManifestController {

    private final TransitManifestService transitManifestService;

    public TransitManifestController(TransitManifestService transitManifestService) {
        this.transitManifestService = transitManifestService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'TECHNICIAN', 'RECEPTIONIST') and @securityService.isUserInOrganization(#branchId)")
    public ResponseEntity<List<TransitManifest>> getManifests(
            @RequestParam Integer branchId,
            @RequestParam(defaultValue = "all") String direction) {
        return ResponseEntity.ok(transitManifestService.getManifests(branchId, direction));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TECHNICIAN', 'RECEPTIONIST')")
    public ResponseEntity<TransitManifest> getManifestById(@PathVariable Long id) {
        return ResponseEntity.ok(transitManifestService.getManifestById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'TECHNICIAN', 'RECEPTIONIST')")
    public ResponseEntity<TransitManifest> createManifest(@RequestBody Map<String, Object> body) {
        return new ResponseEntity<>(transitManifestService.createManifest(body), HttpStatus.CREATED);
    }

    @PostMapping("/{id}/receive")
    @PreAuthorize("hasAnyRole('ADMIN', 'TECHNICIAN', 'RECEPTIONIST')")
    public ResponseEntity<TransitManifest> receiveManifest(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        return ResponseEntity.ok(transitManifestService.receiveManifest(id));
    }
}
