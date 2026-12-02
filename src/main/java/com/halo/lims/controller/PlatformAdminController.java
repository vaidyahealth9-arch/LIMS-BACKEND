package com.halo.lims.controller;

import com.halo.lims.dto.SubscriptionPaymentDTO;
import com.halo.lims.dto.platform.*;
import com.halo.lims.dto.user.UserResponse;
import com.halo.lims.service.PlatformAdminService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/platform-admin")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class PlatformAdminController {

    private final PlatformAdminService platformAdminService;

    public PlatformAdminController(PlatformAdminService platformAdminService) {
        this.platformAdminService = platformAdminService;
    }

    @GetMapping("/organizations")
    public ResponseEntity<List<PlatformOrganizationSummaryDTO>> listOrganizations(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(platformAdminService.listParentOrganizations(search, status));
    }

    @GetMapping("/organizations/{id}/branches")
    public ResponseEntity<List<PlatformOrganizationSummaryDTO>> listBranches(@PathVariable Integer id) {
        return ResponseEntity.ok(platformAdminService.listSatelliteBranches(id));
    }

    @PostMapping("/organizations/onboard")
    public ResponseEntity<?> onboardOrganization(@Valid @RequestBody OnboardOrganizationRequest request) {
        try {
            OnboardOrganizationResponse response = platformAdminService.onboardOrganization(request);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PutMapping("/organizations/{id}")
    public ResponseEntity<?> updateOrganization(
            @PathVariable Integer id,
            @Valid @RequestBody OrganizationUpdateRequest request) {
        try {
            return ResponseEntity.ok(platformAdminService.updateOrganization(id, request));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PatchMapping("/organizations/{id}/status")
    public ResponseEntity<?> updateOrganizationStatus(
            @PathVariable Integer id,
            @RequestParam boolean active) {
        try {
            return ResponseEntity.ok(platformAdminService.updateOrganizationActiveStatus(id, active));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/organizations/{id}/reset-admin-password")
    public ResponseEntity<?> resetAdminPassword(
            @PathVariable Integer id,
            @Valid @RequestBody ResetAdminPasswordRequest request) {
        try {
            platformAdminService.resetAdminPassword(id, request);
            return ResponseEntity.ok(Map.of("success", true, "message", "Admin password updated successfully."));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/organizations/{id}/subscriptions/manual")
    public ResponseEntity<?> assignOrExtendManualSubscription(
            @PathVariable Integer id,
            @Valid @RequestBody ManualSubscriptionRequest request) {
        try {
            PlatformOrganizationSummaryDTO updated =
                    platformAdminService.assignOrExtendManualSubscription(id, request);
            return ResponseEntity.ok(updated);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @GetMapping("/organizations/{id}/payments")
    public ResponseEntity<List<SubscriptionPaymentDTO>> getOrganizationPayments(@PathVariable Integer id) {
        return ResponseEntity.ok(platformAdminService.getOrganizationPayments(id));
    }

    @GetMapping("/users")
    public ResponseEntity<List<UserResponse>> listUsers(
            @RequestParam(required = false) Integer organizationId,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean active) {
        return ResponseEntity.ok(platformAdminService.listPlatformUsers(organizationId, role, search, active));
    }

    @PatchMapping("/users/{id}/active")
    public ResponseEntity<?> toggleUserActive(
            @PathVariable Integer id,
            @RequestParam boolean active) {
        try {
            return ResponseEntity.ok(platformAdminService.toggleUserActiveStatus(id, active));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @GetMapping("/organizations/{id}/users-grouped")
    public ResponseEntity<?> getGroupedOrganizationUsers(@PathVariable Integer id) {
        try {
            return ResponseEntity.ok(platformAdminService.getGroupedOrganizationUsers(id));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/organizations/{id}/users")
    public ResponseEntity<?> createPlatformUser(
            @PathVariable Integer id,
            @Valid @RequestBody CreatePlatformUserRequest request) {
        try {
            return ResponseEntity.status(HttpStatus.CREATED).body(platformAdminService.createPlatformUser(id, request));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/organizations/{id}/branches")
    public ResponseEntity<?> createSatelliteBranch(
            @PathVariable Integer id,
            @Valid @RequestBody CreateSatelliteBranchRequest request) {
        try {
            return ResponseEntity.status(HttpStatus.CREATED).body(platformAdminService.createSatelliteBranch(id, request));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }
}
