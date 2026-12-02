package com.halo.lims.controller;

import com.halo.lims.dto.organization.OrganizationCreateRequest;
import com.halo.lims.dto.organization.OrganizationReportBrandingUpdateRequest;
import com.halo.lims.dto.organization.OrganizationResponse;
import com.halo.lims.service.OrganizationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/organizations")
public class OrganizationController {

    private final OrganizationService organizationService;

    public OrganizationController(OrganizationService organizationService) {
        this.organizationService = organizationService;
    }

    /**
     * Creates a new organization (lab, hospital, etc.).
     * Only accessible by ADMIN role.
     * @param request The DTO containing organization details.
     * @return The created OrganizationResponse.
     */
    @PostMapping
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<OrganizationResponse> createOrganization(@Valid @RequestBody OrganizationCreateRequest request) {
        OrganizationResponse response = organizationService.createOrganization(request);
        return new ResponseEntity<>(response, HttpStatus.CREATED);
    }

    /**
     * Retrieves an organization by its ID.
     * Accessible by SUPER_ADMIN or users belonging to the organization.
     * @param id The ID of the organization.
     * @return The OrganizationResponse.
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN') or @securityService.isUserInOrganization(#id)")
    public ResponseEntity<OrganizationResponse> getOrganizationById(@PathVariable Integer id) {
        OrganizationResponse response = organizationService.getOrganizationById(id);
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    @GetMapping("/{id}/satellite-branches")
    @PreAuthorize("hasRole('SUPER_ADMIN') or @securityService.isUserInOrganization(#id)")
    public ResponseEntity<List<OrganizationResponse>> getSatelliteBranches(@PathVariable Integer id) {
        List<OrganizationResponse> branches = organizationService.getSatelliteBranches(id);
        return ResponseEntity.ok(branches);
    }

    /**
     * Updates report branding assets (header/footer images) for an organization.
     * Accessible by SUPER_ADMIN or ADMIN within the same organization.
     * @param id The organization ID.
     * @param request The branding payload.
     * @return Updated OrganizationResponse.
     */
    @PatchMapping("/{id}/report-branding")
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasRole('ADMIN') and @securityService.isUserInOrganization(#id))")
    public ResponseEntity<OrganizationResponse> updateOrganizationReportBranding(
            @PathVariable Integer id,
            @Valid @RequestBody OrganizationReportBrandingUpdateRequest request) {
        OrganizationResponse response = organizationService.updateOrganizationReportBranding(id, request);
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    /**
     * Retrieves all organizations.
     * Only accessible by SUPER_ADMIN role.
     * @return A list of OrganizationResponses.
     */
    @GetMapping
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<List<OrganizationResponse>> getAllOrganizations() {
        List<OrganizationResponse> responses = organizationService.getAllOrganizations();
        return new ResponseEntity<>(responses, HttpStatus.OK);
    }

    // TODO: Add PUT/PATCH for updating organization details, and DELETE if allowed.
}
