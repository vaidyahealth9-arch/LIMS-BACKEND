package com.halo.lims.service.impl;

import com.halo.lims.dto.AnalyteResponseDto;
import com.halo.lims.dto.UpsertOrgAnalyteRequestDto;
import com.halo.lims.model.Organization;
import com.halo.lims.model.OrganizationTestAnalyte;
import com.halo.lims.model.TestAnalyte;
import com.halo.lims.model.Unit;
import com.halo.lims.repository.OrganizationRepository;
import com.halo.lims.repository.OrganizationTestAnalyteRepository;
import com.halo.lims.repository.TestAnalyteRepository;
import com.halo.lims.repository.UnitRepository;
import com.halo.lims.service.OrganizationAnalyteService;
import com.halo.lims.util.CodeGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrganizationAnalyteServiceImpl implements OrganizationAnalyteService {

    private final TestAnalyteRepository testAnalyteRepository;
    private final OrganizationTestAnalyteRepository organizationTestAnalyteRepository;
    private final OrganizationRepository organizationRepository;
    private final UnitRepository unitRepository;

    @Override
    public List<AnalyteResponseDto> getAnalytesForOrganization(Integer organizationId) {
        List<TestAnalyte> allAnalytes = testAnalyteRepository.findAll();
        List<OrganizationTestAnalyte> orgAnalytes = organizationTestAnalyteRepository.findByOrganizationId(organizationId);

        Map<Integer, OrganizationTestAnalyte> orgAnalyteMap = orgAnalytes.stream()
                .collect(Collectors.toMap(ota -> ota.getTestAnalyte().getId(), ota -> ota));

        return allAnalytes.stream()
                .sorted(Comparator.comparing(a -> a.getAnalyteName() != null ? a.getAnalyteName() : "", String.CASE_INSENSITIVE_ORDER))
                .map(analyte -> {
                    AnalyteResponseDto dto = new AnalyteResponseDto();
                    dto.setId(analyte.getId().longValue());
                    dto.setName(analyte.getAnalyteName());
                    if (analyte.getParentTest() != null) {
                        dto.setAssociatedTest(analyte.getParentTest().getTestName());
                    }

                    if (orgAnalyteMap.containsKey(analyte.getId())) {
                        OrganizationTestAnalyte orgAnalyte = orgAnalyteMap.get(analyte.getId());
                        dto.setCode(orgAnalyte.getCode());
                        dto.setBioReference(orgAnalyte.getBiologicalRefInterval());
                        Unit effectiveUnit = orgAnalyte.getUnit() != null ? orgAnalyte.getUnit() : analyte.getUnit();
                        if (effectiveUnit != null) {
                            dto.setUnitId(effectiveUnit.getId());
                            dto.setUnitName(effectiveUnit.getName());
                        }
                        dto.setMethod(orgAnalyte.getMethod() != null ? orgAnalyte.getMethod() : analyte.getMethod());
                        dto.setResultType(orgAnalyte.getResultType() != null ? orgAnalyte.getResultType() : analyte.getResultType());
                        dto.setDecimalPlaces(orgAnalyte.getDecimalPlaces() != null ? orgAnalyte.getDecimalPlaces() : analyte.getDecimalPlaces());
                        dto.setOrgSpecific(true);
                    } else {
                        dto.setCode(analyte.getAnalyteCode());
                        dto.setBioReference(analyte.getBiologicalRefInterval());
                        if (analyte.getUnit() != null) {
                            dto.setUnitId(analyte.getUnit().getId());
                            dto.setUnitName(analyte.getUnit().getName());
                        }
                        dto.setMethod(analyte.getMethod());
                        dto.setResultType(analyte.getResultType());
                        dto.setDecimalPlaces(analyte.getDecimalPlaces());
                        dto.setOrgSpecific(false);
                    }
                    return dto;
                })
                .collect(Collectors.toList());
    }

    @Override
    public void upsertAnalyteForOrganization(Integer organizationId, UpsertOrgAnalyteRequestDto request) {
        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new RuntimeException("Organization not found"));

        TestAnalyte testAnalyte;
        String resolvedCode;
        if (request.getAnalyteId() == null) {
            if (request.getName() == null || request.getName().isBlank()) {
                throw new IllegalArgumentException("Analyte name is required.");
            }
            resolvedCode = CodeGenerator.generateUniqueCode(
                    "ANL",
                    request.getName(),
                    testAnalyteRepository::existsByAnalyteCode
            );
            testAnalyte = TestAnalyte.builder()
                    .organization(organization)
                    .analyteName(request.getName().trim())
                    .analyteCode(resolvedCode)
                    .parentTest(null)
                    .unit(request.getUnitId() != null ? unitRepository.findById(request.getUnitId()).orElse(null) : null)
                    .method(request.getMethod() != null && !request.getMethod().isBlank() ? request.getMethod().trim() : null)
                    .resultType(request.getResultType() != null && !request.getResultType().isBlank() ? request.getResultType().trim() : "Numeric")
                    .decimalPlaces(request.getDecimalPlaces())
                    .isDerived(false)
                    .biologicalRefInterval(request.getBioReference())
                    .build();
            testAnalyte = testAnalyteRepository.save(testAnalyte);
        } else {
            testAnalyte = testAnalyteRepository.findById(request.getAnalyteId())
                    .orElseThrow(() -> new RuntimeException("TestAnalyte not found"));
            if (request.getName() != null && !request.getName().isBlank()
                    && testAnalyte.getOrganization() != null
                    && testAnalyte.getOrganization().getId().equals(organizationId)) {
                testAnalyte.setAnalyteName(request.getName().trim());
                testAnalyteRepository.save(testAnalyte);
            }
            resolvedCode = testAnalyte.getAnalyteCode();
        }

        Optional<OrganizationTestAnalyte> existingOrgAnalyteOpt = organizationTestAnalyteRepository
                .findByOrganizationIdAndTestAnalyteId(organizationId, testAnalyte.getId());

        OrganizationTestAnalyte orgAnalyte;
        if (existingOrgAnalyteOpt.isPresent()) {
            orgAnalyte = existingOrgAnalyteOpt.get();
        } else {
            orgAnalyte = new OrganizationTestAnalyte();
            orgAnalyte.setOrganization(organization);
            orgAnalyte.setTestAnalyte(testAnalyte);
            orgAnalyte.setCode(resolvedCode);
        }

        if (orgAnalyte.getCode() == null || orgAnalyte.getCode().isBlank()) {
            orgAnalyte.setCode(resolvedCode);
        }
        orgAnalyte.setBiologicalRefInterval(request.getBioReference());
        if (request.getUnitId() != null) {
            Unit resolvedUnit = unitRepository.findById(request.getUnitId())
                    .orElseThrow(() -> new IllegalArgumentException("Unit not found: " + request.getUnitId()));
            orgAnalyte.setUnit(resolvedUnit);
        } else {
            orgAnalyte.setUnit(null);
        }
        orgAnalyte.setMethod(request.getMethod() != null && !request.getMethod().isBlank() ? request.getMethod().trim() : null);
        if (request.getResultType() != null && !request.getResultType().isBlank()) {
            orgAnalyte.setResultType(request.getResultType().trim());
        }
        orgAnalyte.setDecimalPlaces(request.getDecimalPlaces());

        organizationTestAnalyteRepository.save(orgAnalyte);
    }
}
