package com.halo.lims.service;

import com.halo.lims.dto.test.OrganizationTestInterpretationRuleCreateRequest;
import com.halo.lims.dto.test.OrganizationTestInterpretationRuleResponse;
import com.halo.lims.dto.test.OrganizationTestInterpretationRuleUpdateRequest;
import com.halo.lims.model.OrganizationTest;
import com.halo.lims.model.OrganizationTestInterpretationRule;
import com.halo.lims.model.compositeKeys.OrganizationTestId;
import com.halo.lims.repository.OrganizationTestInterpretationRuleRepository;
import com.halo.lims.repository.OrganizationTestRepository;
import com.halo.lims.security.SecurityService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class OrganizationTestInterpretationRuleService {

    private final OrganizationTestInterpretationRuleRepository organizationTestInterpretationRuleRepository;
    private final OrganizationTestRepository organizationTestRepository;
    private final SecurityService securityService;

    public OrganizationTestInterpretationRuleService(OrganizationTestInterpretationRuleRepository organizationTestInterpretationRuleRepository,
                                                     OrganizationTestRepository organizationTestRepository,
                                                     SecurityService securityService) {
        this.organizationTestInterpretationRuleRepository = organizationTestInterpretationRuleRepository;
        this.organizationTestRepository = organizationTestRepository;
        this.securityService = securityService;
    }

    private void assertOrgAccess(Integer organizationId) {
        if (!securityService.isSuperAdmin() && !securityService.isUserInOrganization(organizationId)) {
            throw new AccessDeniedException("Access denied to organization: " + organizationId);
        }
    }

    @Transactional
    public OrganizationTestInterpretationRuleResponse createOrganizationTestInterpretationRule(OrganizationTestInterpretationRuleCreateRequest request) {
        OrganizationTest organizationTest = organizationTestRepository.findById(request.getOrganizationTestId())
                .orElseThrow(() -> new RuntimeException("Organization Test not found with ID: " + request.getOrganizationTestId()));
        assertOrgAccess(organizationTest.getOrganization().getId());

        OrganizationTestInterpretationRule rule = OrganizationTestInterpretationRule.builder()
                .organizationTest(organizationTest)
                .conditionExpression(request.getConditionExpression())
                .classification(request.getClassification())
                .autoComment(request.getAutoComment())
                .reflexActionText(request.getReflexActionText())
                .clinicalContext(request.getClinicalContext())
                .priority(request.getPriority())
                .build();

        OrganizationTestInterpretationRule savedRule = organizationTestInterpretationRuleRepository.save(rule);
        return mapToOrganizationTestInterpretationRuleResponse(savedRule);
    }

    @Transactional
    public OrganizationTestInterpretationRuleResponse updateOrganizationTestInterpretationRule(Integer id, OrganizationTestInterpretationRuleUpdateRequest request) {
        OrganizationTestInterpretationRule rule = organizationTestInterpretationRuleRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Organization Test Interpretation Rule not found with ID: " + id));
        assertOrgAccess(rule.getOrganizationTest().getOrganization().getId());

        if (request.getClassification() != null) rule.setClassification(request.getClassification());
        if (request.getAutoComment() != null) rule.setAutoComment(request.getAutoComment());
        if (request.getReflexActionText() != null) rule.setReflexActionText(request.getReflexActionText());
        if (request.getClinicalContext() != null) rule.setClinicalContext(request.getClinicalContext());
        if (request.getPriority() != null) rule.setPriority(request.getPriority());

        OrganizationTestInterpretationRule updatedRule = organizationTestInterpretationRuleRepository.save(rule);
        return mapToOrganizationTestInterpretationRuleResponse(updatedRule);
    }

    @Transactional(readOnly = true)
    public OrganizationTestInterpretationRuleResponse getOrganizationTestInterpretationRuleById(Integer id) {
        OrganizationTestInterpretationRule rule = organizationTestInterpretationRuleRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Organization Test Interpretation Rule not found with ID: " + id));
        return mapToOrganizationTestInterpretationRuleResponse(rule);
    }

    @Transactional(readOnly = true)
    public List<OrganizationTestInterpretationRuleResponse> getOrganizationTestInterpretationRulesByOrganizationTest(OrganizationTestId organizationTestId) {
        organizationTestRepository.findById(organizationTestId) // Validate organization test exists
                .orElseThrow(() -> new RuntimeException("Organization Test not found with ID: " + organizationTestId));
        return organizationTestInterpretationRuleRepository.findByOrganizationTestOrganizationAndOrganizationTestTest(organizationTestId.getOrganization(), organizationTestId.getTest()).stream()
                .map(this::mapToOrganizationTestInterpretationRuleResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<OrganizationTestInterpretationRuleResponse> getAllOrganizationTestInterpretationRules() {
        return organizationTestInterpretationRuleRepository.findAll().stream()
                .map(this::mapToOrganizationTestInterpretationRuleResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public void deleteOrganizationTestInterpretationRule(Integer id) {
        OrganizationTestInterpretationRule rule = organizationTestInterpretationRuleRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Organization Test Interpretation Rule not found with ID: " + id));
        assertOrgAccess(rule.getOrganizationTest().getOrganization().getId());
        organizationTestInterpretationRuleRepository.delete(rule);
    }

    private OrganizationTestInterpretationRuleResponse mapToOrganizationTestInterpretationRuleResponse(OrganizationTestInterpretationRule rule) {
        OrganizationTestInterpretationRuleResponse response = new OrganizationTestInterpretationRuleResponse();
        response.setId(rule.getId());
        response.setOrganizationTestId(new OrganizationTestId(rule.getOrganizationTest().getOrganization(), rule.getOrganizationTest().getTest()));
        response.setConditionExpression(rule.getConditionExpression());
        response.setClassification(rule.getClassification());
        response.setAutoComment(rule.getAutoComment());
        response.setReflexActionText(rule.getReflexActionText());
        response.setClinicalContext(rule.getClinicalContext());
        response.setPriority(rule.getPriority());
        response.setCreatedAt(rule.getCreatedAt());
        response.setUpdatedAt(rule.getUpdatedAt());
        return response;
    }
}
