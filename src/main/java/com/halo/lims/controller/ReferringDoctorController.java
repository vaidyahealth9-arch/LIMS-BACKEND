package com.halo.lims.controller;

import com.halo.lims.dto.referral.ReferralLedgerResponse;
import com.halo.lims.dto.referral.ReferralPayoutRequest;
import com.halo.lims.dto.referral.ReferralPayoutResponse;
import com.halo.lims.dto.referral.ReferringDoctorSummaryResponse;
import com.halo.lims.model.User;
import com.halo.lims.security.SecurityService;
import com.halo.lims.service.ReferringDoctorService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/referring-doctors")
public class ReferringDoctorController {

    private final ReferringDoctorService referringDoctorService;
    private final SecurityService securityService;

    public ReferringDoctorController(ReferringDoctorService referringDoctorService,
                                     SecurityService securityService) {
        this.referringDoctorService = referringDoctorService;
        this.securityService = securityService;
    }

    @GetMapping
    @PreAuthorize("@securityService.isUserInOrganization(#organizationId)")
    public ResponseEntity<List<ReferringDoctorSummaryResponse>> getDoctors(
            @RequestParam Integer organizationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate) {
        return ResponseEntity.ok(referringDoctorService.getDoctorsWithSummary(organizationId, fromDate, toDate));
    }

    @GetMapping("/{id}/ledger")
    @PreAuthorize("@securityService.isUserInOrganization(#organizationId)")
    public ResponseEntity<ReferralLedgerResponse> getDoctorLedger(
            @PathVariable Long id,
            @RequestParam Integer organizationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate) {
        return ResponseEntity.ok(referringDoctorService.getDoctorLedger(organizationId, id, fromDate, toDate));
    }

    @PostMapping("/{id}/payouts")
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAnyRole('ADMIN', 'RECEPTIONIST', 'ACCOUNTANT') and @securityService.isUserInOrganization(#organizationId))")
    public ResponseEntity<ReferralPayoutResponse> recordPayout(
            @PathVariable Long id,
            @RequestParam Integer organizationId,
            @Valid @RequestBody ReferralPayoutRequest request) {
        User currentUser = securityService.getAuthenticatedUser();
        Integer userId = currentUser != null ? currentUser.getId() : null;
        return new ResponseEntity<>(
                referringDoctorService.recordPayout(organizationId, id, request, userId),
                HttpStatus.CREATED);
    }

    @PostMapping
    @PreAuthorize("@securityService.isUserInOrganization(#organizationId)")
    public ResponseEntity<ReferringDoctorSummaryResponse> createDoctor(
            @RequestParam Integer organizationId,
            @RequestBody Map<String, Object> body) {
        ReferringDoctorSummaryResponse created = referringDoctorService.createDoctor(organizationId, body);
        return new ResponseEntity<>(created, HttpStatus.CREATED);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<ReferringDoctorSummaryResponse> updateDoctor(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(referringDoctorService.updateDoctor(id, body));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<Void> deleteDoctor(@PathVariable Long id) {
        referringDoctorService.deleteDoctor(id);
        return ResponseEntity.noContent().build();
    }
}
