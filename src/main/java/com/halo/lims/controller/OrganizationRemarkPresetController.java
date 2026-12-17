package com.halo.lims.controller;

import com.halo.lims.model.OrganizationRemarkPreset;
import com.halo.lims.service.ReportRemarkService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/remark-presets")
public class OrganizationRemarkPresetController {

    private final ReportRemarkService reportRemarkService;

    public OrganizationRemarkPresetController(ReportRemarkService reportRemarkService) {
        this.reportRemarkService = reportRemarkService;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<OrganizationRemarkPreset>> listPresets(
            @RequestParam(defaultValue = "true") boolean activeOnly) {
        return ResponseEntity.ok(reportRemarkService.listPresets(activeOnly));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ORG_ADMIN', 'LAB_DIRECTOR', 'SUPER_ADMIN')")
    public ResponseEntity<OrganizationRemarkPreset> createPreset(@RequestBody Map<String, String> body) {
        OrganizationRemarkPreset created = reportRemarkService.createPreset(
                body.get("category"), body.get("label"), body.get("remarkText"));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ORG_ADMIN', 'LAB_DIRECTOR', 'SUPER_ADMIN')")
    public ResponseEntity<OrganizationRemarkPreset> updatePreset(
            @PathVariable Integer id,
            @RequestBody Map<String, Object> body) {
        String category = body.get("category") != null ? String.valueOf(body.get("category")) : null;
        String label = body.get("label") != null ? String.valueOf(body.get("label")) : null;
        String remarkText = body.get("remarkText") != null ? String.valueOf(body.get("remarkText")) : null;
        Boolean isActive = body.get("isActive") instanceof Boolean b ? b : null;
        return ResponseEntity.ok(reportRemarkService.updatePreset(id, category, label, remarkText, isActive));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ORG_ADMIN', 'LAB_DIRECTOR', 'SUPER_ADMIN')")
    public ResponseEntity<Void> deletePreset(@PathVariable Integer id) {
        reportRemarkService.deletePreset(id);
        return ResponseEntity.noContent().build();
    }
}
