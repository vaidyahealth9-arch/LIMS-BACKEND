package com.halo.lims.service;

import com.halo.lims.dto.pack.PackageCreateRequest;
import com.halo.lims.dto.pack.PackageResponse;
import com.halo.lims.dto.pack.PackageUpdateRequest;
import com.halo.lims.model.Organization;
import com.halo.lims.model.Test;
import com.halo.lims.model.TestPackage;
import com.halo.lims.repository.OrganizationRepository;
import com.halo.lims.repository.TestPackageRepository;
import com.halo.lims.repository.TestRepository;
import com.halo.lims.security.SecurityService;
import com.halo.lims.util.CodeGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class PackageService {

    private final TestPackageRepository packageRepository;
    private final TestRepository testRepository;
    private final OrganizationRepository organizationRepository;
    private final SecurityService securityService;

    public PackageService(TestPackageRepository packageRepository,
                          TestRepository testRepository,
                          OrganizationRepository organizationRepository,
                          SecurityService securityService) {
        this.packageRepository = packageRepository;
        this.testRepository = testRepository;
        this.organizationRepository = organizationRepository;
        this.securityService = securityService;
    }

    @Transactional(readOnly = true)
    public List<PackageResponse> getPackages(Integer organizationId) {
        Organization org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found with ID: " + organizationId));

        List<TestPackage> packages = packageRepository.findByOrganization(org);
        return packages.stream().map(this::mapToResponse).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public PackageResponse getPackageById(Long id) {
        TestPackage pkg = packageRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Package not found with ID: " + id));
        return mapToResponse(pkg);
    }

    @Transactional
    public PackageResponse createPackage(Integer organizationId, PackageCreateRequest request) {
        if (!securityService.isUserInOrganization(organizationId)) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized for organization ID: " + organizationId);
        }

        Organization org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found with ID: " + organizationId));

        List<Test> tests = new ArrayList<>();
        if (request.getTestIds() != null && !request.getTestIds().isEmpty()) {
            tests = testRepository.findAllById(request.getTestIds());
        }

        TestPackage pkg = TestPackage.builder()
                .organization(org)
                .packageName(request.getPackageName())
                .packageCode(CodeGenerator.generateUniqueCode("PKG", request.getPackageName(), code -> packageRepository.existsByOrganizationAndPackageCode(org, code)))
                .description(request.getDescription())
                .price(request.getPrice() != null ? request.getPrice() : BigDecimal.ZERO)
                .fastingRequired(Boolean.TRUE.equals(request.getFastingRequired()))
                .tatHours(request.getTatHours() != null ? request.getTatHours() : 24)
                .isActive(request.getIsActive() != null ? request.getIsActive() : true)
                .highlightColor(normalizeHighlightColor(request.getHighlightColor()))
                .tests(tests)
                .build();

        TestPackage saved = packageRepository.save(pkg);
        return mapToResponse(saved);
    }

    @Transactional
    public PackageResponse updatePackage(Long id, PackageUpdateRequest request) {
        TestPackage pkg = packageRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Package not found with ID: " + id));

        if (pkg.getOrganization() != null && !securityService.isUserInOrganization(pkg.getOrganization().getId())) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to update this package.");
        }

        if (request.getPackageName() != null) pkg.setPackageName(request.getPackageName());
                if (request.getDescription() != null) pkg.setDescription(request.getDescription());
        if (request.getPrice() != null) pkg.setPrice(request.getPrice());
        if (request.getFastingRequired() != null) pkg.setFastingRequired(request.getFastingRequired());
        if (request.getTatHours() != null) pkg.setTatHours(request.getTatHours());
        if (request.getIsActive() != null) pkg.setIsActive(request.getIsActive());
        if (request.getHighlightColor() != null) {
            pkg.setHighlightColor(normalizeHighlightColor(request.getHighlightColor()));
        }

        if (request.getTestIds() != null) {
            List<Test> tests = testRepository.findAllById(request.getTestIds());
            pkg.setTests(tests);
        }

        TestPackage updated = packageRepository.save(pkg);
        return mapToResponse(updated);
    }

    @Transactional
    public void deletePackage(Long id) {
        TestPackage pkg = packageRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Package not found with ID: " + id));

        if (pkg.getOrganization() != null && !securityService.isUserInOrganization(pkg.getOrganization().getId())) {
            throw new org.springframework.security.access.AccessDeniedException("User not authorized to delete this package.");
        }

        packageRepository.delete(pkg);
    }

    private PackageResponse mapToResponse(TestPackage pkg) {
        List<PackageResponse.PackageTestSummary> testSummaries = new ArrayList<>();
        if (pkg.getTests() != null) {
            testSummaries = pkg.getTests().stream()
                    .map(t -> PackageResponse.PackageTestSummary.builder()
                            .testId(t.getId())
                            .testName(t.getTestName())
                            .localCode(t.getLocalCode())
                            .department(t.getDepartment())
                            .build())
                    .collect(Collectors.toList());
        }

        return PackageResponse.builder()
                .id(pkg.getId())
                .organizationId(pkg.getOrganization() != null ? pkg.getOrganization().getId() : null)
                .packageName(pkg.getPackageName())
                .packageCode(pkg.getPackageCode())
                .description(pkg.getDescription())
                .price(pkg.getPrice())
                .fastingRequired(pkg.getFastingRequired())
                .tatHours(pkg.getTatHours())
                .isActive(pkg.getIsActive())
                .highlightColor(pkg.getHighlightColor())
                .tests(testSummaries)
                .createdAt(pkg.getCreatedAt())
                .updatedAt(pkg.getUpdatedAt())
                .build();
    }

    private String normalizeHighlightColor(String rawColor) {
        if (rawColor == null) {
            return null;
        }
        String trimmed = rawColor.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (!trimmed.matches("^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$")) {
            throw new IllegalArgumentException("Highlight color must be a valid hex color (e.g. #0D9488).");
        }
        return trimmed.toUpperCase();
    }
}
