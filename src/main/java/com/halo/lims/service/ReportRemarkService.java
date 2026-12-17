package com.halo.lims.service;

import com.halo.lims.model.OrganizationRemarkPreset;
import com.halo.lims.model.ServiceRequest;
import com.halo.lims.model.ServiceRequestTestRemark;
import com.halo.lims.model.User;
import com.halo.lims.repository.OrganizationRemarkPresetRepository;
import com.halo.lims.repository.ServiceRequestRepository;
import com.halo.lims.repository.ServiceRequestTestRemarkRepository;
import com.halo.lims.security.SecurityService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * Manages tenant-scoped quick remark presets and per-panel manual pathologist/lab remarks.
 */
@Service
public class ReportRemarkService {

    private final OrganizationRemarkPresetRepository presetRepository;
    private final ServiceRequestTestRemarkRepository testRemarkRepository;
    private final ServiceRequestRepository serviceRequestRepository;
    private final SecurityService securityService;

    public ReportRemarkService(OrganizationRemarkPresetRepository presetRepository,
                               ServiceRequestTestRemarkRepository testRemarkRepository,
                               ServiceRequestRepository serviceRequestRepository,
                               SecurityService securityService) {
        this.presetRepository = presetRepository;
        this.testRemarkRepository = testRemarkRepository;
        this.serviceRequestRepository = serviceRequestRepository;
        this.securityService = securityService;
    }

    private Integer requireOrgId() {
        Integer orgId = securityService.getCurrentOrganizationId();
        if (orgId == null) {
            throw new AccessDeniedException("Organization context is required");
        }
        return orgId;
    }

    @Transactional(readOnly = true)
    public List<OrganizationRemarkPreset> listPresets(boolean activeOnly) {
        Integer orgId = requireOrgId();
        return activeOnly
                ? presetRepository.findByOrganizationIdAndIsActiveTrueOrderByIdAsc(orgId)
                : presetRepository.findByOrganizationIdOrderByIdAsc(orgId);
    }

    @Transactional
    public OrganizationRemarkPreset createPreset(String category, String label, String remarkText) {
        Integer orgId = requireOrgId();
        OrganizationRemarkPreset preset = new OrganizationRemarkPreset();
        preset.setOrganizationId(orgId);
        preset.setCategory(category != null && !category.isBlank() ? category.trim() : "CLINICAL");
        preset.setLabel(Objects.requireNonNull(label, "Preset label is required").trim());
        preset.setRemarkText(Objects.requireNonNull(remarkText, "Preset remark text is required").trim());
        preset.setIsActive(Boolean.TRUE);
        return presetRepository.save(preset);
    }

    @Transactional
    public OrganizationRemarkPreset updatePreset(Integer id, String category, String label, String remarkText, Boolean isActive) {
        Integer orgId = requireOrgId();
        OrganizationRemarkPreset preset = presetRepository.findByIdAndOrganizationId(id, orgId)
                .orElseThrow(() -> new RuntimeException("Remark preset not found"));
        if (category != null && !category.isBlank()) preset.setCategory(category.trim());
        if (label != null && !label.isBlank()) preset.setLabel(label.trim());
        if (remarkText != null && !remarkText.isBlank()) preset.setRemarkText(remarkText.trim());
        if (isActive != null) preset.setIsActive(isActive);
        return presetRepository.save(preset);
    }

    @Transactional
    public void deletePreset(Integer id) {
        Integer orgId = requireOrgId();
        OrganizationRemarkPreset preset = presetRepository.findByIdAndOrganizationId(id, orgId)
                .orElseThrow(() -> new RuntimeException("Remark preset not found"));
        presetRepository.delete(preset);
    }

    @Transactional(readOnly = true)
    public List<ServiceRequestTestRemark> getTestRemarks(Integer serviceRequestId) {
        Integer orgId = requireOrgId();
        verifyServiceRequestOrg(serviceRequestId, orgId);
        return testRemarkRepository.findByServiceRequestIdAndOrganizationId(serviceRequestId, orgId);
    }

    @Transactional
    public ServiceRequestTestRemark upsertTestRemark(Integer serviceRequestId, Integer testId, String remarkText, String authorNameOverride) {
        Integer orgId = requireOrgId();
        verifyServiceRequestOrg(serviceRequestId, orgId);
        String trimmed = remarkText != null ? remarkText.trim() : "";
        if (trimmed.isEmpty()) {
            testRemarkRepository.deleteByServiceRequestIdAndTestIdAndOrganizationId(serviceRequestId, testId, orgId);
            return null;
        }
        ServiceRequestTestRemark remark = testRemarkRepository
                .findByServiceRequestIdAndTestIdAndOrganizationId(serviceRequestId, testId, orgId)
                .orElseGet(ServiceRequestTestRemark::new);
        remark.setOrganizationId(orgId);
        remark.setServiceRequestId(serviceRequestId);
        remark.setTestId(testId);
        remark.setRemarkText(trimmed);
        remark.setAuthorName(resolveAuthorName(authorNameOverride));
        return testRemarkRepository.save(remark);
    }

    private void verifyServiceRequestOrg(Integer serviceRequestId, Integer orgId) {
        if (!securityService.canAccessServiceRequest(serviceRequestId)) {
            throw new AccessDeniedException("Service request does not belong to your organization");
        }
    }

    private String resolveAuthorName(String override) {
        if (override != null && !override.isBlank()) {
            return override.trim();
        }
        User user = securityService.getAuthenticatedUser();
        return user.getUsername();
    }
}
