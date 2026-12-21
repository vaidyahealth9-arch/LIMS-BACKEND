package com.halo.lims.service;

import com.halo.lims.dto.report.AnalyticsSummary;
import com.halo.lims.dto.report.AnalyteResult;
import com.halo.lims.dto.report.BrandingDTO;
import com.halo.lims.dto.report.DiagnosticReportDTO;
import com.halo.lims.dto.report.DoctorSignature;
import com.halo.lims.dto.report.InterpretationSummary;
import com.halo.lims.dto.report.LongitudinalTrend;
import com.halo.lims.model.OrganizationTestAnalyteMapping;
import com.halo.lims.model.ServiceRequestTestRemark;
import com.halo.lims.model.TestInterpretationRule;
import com.halo.lims.repository.OrganizationTestAnalyteMappingRepository;
import com.halo.lims.repository.ServiceRequestTestRemarkRepository;
import com.halo.lims.repository.TestInterpretationRuleRepository;
import com.halo.lims.dto.report.PanelVolume;
import com.halo.lims.dto.report.PatientDetails;
import com.halo.lims.dto.report.ReportApprovalStatusResponse;
import com.halo.lims.dto.report.ReportMetadataDTO;
import com.halo.lims.dto.report.TestGroup;
import com.halo.lims.util.ClinicalRangeEvaluator;
import com.halo.lims.model.Observation;
import com.halo.lims.model.Organization;
import com.halo.lims.model.OrganizationAnalyteInterpretationRule;
import com.halo.lims.model.OrganizationTestInterpretationRule;
import com.halo.lims.model.Patient;
import com.halo.lims.model.Practitioner;
import com.halo.lims.model.ReferenceRange;
import com.halo.lims.model.ServiceRequest;
import com.halo.lims.model.Specimen;
import com.halo.lims.model.SpecimenType;
import com.halo.lims.model.Test;
import com.halo.lims.model.TestAnalyte;
import com.halo.lims.repository.ObservationRepository;
import com.halo.lims.repository.OrganizationAnalyteInterpretationRuleRepository;
import com.halo.lims.repository.OrganizationTestInterpretationRuleRepository;
import com.halo.lims.repository.ServiceRequestRepository;
import com.halo.lims.repository.ServiceRequestItemRepository;
import com.halo.lims.model.ServiceRequestItem;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ReportDtoBuilder {

    private static final String REPORT_TYPE_SMART = "smart";
    private static final ExpressionParser spelParser = new SpelExpressionParser();

    private final ServiceRequestRepository serviceRequestRepository;
    private final ObservationRepository observationRepository;
    private final OrganizationTestInterpretationRuleRepository organizationTestInterpretationRuleRepository;
    private final OrganizationAnalyteInterpretationRuleRepository organizationAnalyteInterpretationRuleRepository;
    private final ReportApprovalService reportApprovalService;
    private final ImageService imageService;
    @Autowired(required = false)
    private ServiceRequestItemRepository serviceRequestItemRepository;
    @Autowired(required = false)
    private OrganizationTestAnalyteMappingRepository organizationTestAnalyteMappingRepository;
    @Autowired(required = false)
    private ServiceRequestTestRemarkRepository serviceRequestTestRemarkRepository;
    @Autowired(required = false)
    private TestInterpretationRuleRepository testInterpretationRuleRepository;

    public ReportDtoBuilder(
            ServiceRequestRepository serviceRequestRepository,
            ObservationRepository observationRepository,
            OrganizationTestInterpretationRuleRepository organizationTestInterpretationRuleRepository,
            OrganizationAnalyteInterpretationRuleRepository organizationAnalyteInterpretationRuleRepository,
            ReportApprovalService reportApprovalService,
            ImageService imageService) {
        this.serviceRequestRepository = serviceRequestRepository;
        this.observationRepository = observationRepository;
        this.organizationTestInterpretationRuleRepository = organizationTestInterpretationRuleRepository;
        this.organizationAnalyteInterpretationRuleRepository = organizationAnalyteInterpretationRuleRepository;
        this.reportApprovalService = reportApprovalService;
        this.imageService = imageService;
    }

    @Transactional(readOnly = true)
    public DiagnosticReportDTO buildReportDTO(Integer serviceRequestId, boolean withHeader,
            String normalizedReportType,
            ReportApprovalStatusResponse approvalStatus) {
        ServiceRequest serviceRequest = serviceRequestRepository.findById(serviceRequestId)
                .orElseThrow(() -> new RuntimeException("Service Request not found: " + serviceRequestId));

        // Eagerly load observations with references, unit, analyte, and specimen to
        // avoid lazy loading issues
        List<Observation> observations = observationRepository.findByServiceRequestIdWithReferences(serviceRequestId)
                .stream().sorted(Comparator.comparing(Observation::getId)).toList();

        Patient patient = serviceRequest.getPatient();
        Organization organization = patient != null ? patient.getOrganization() : null;

        Map<Integer, List<Observation>> historyMap = buildHistoryMap(
                observations, serviceRequestId, patient, organization, normalizedReportType);

        BrandingDTO branding = buildBrandingDTO(organization, withHeader);
        PatientDetails patientDetails = buildPatientDetails(patient, serviceRequest, observations, approvalStatus);

        List<ServiceRequestItem> srItems = (serviceRequestItemRepository != null && serviceRequest != null)
                ? serviceRequestItemRepository.findByServiceRequest(serviceRequest)
                : List.of();
        List<OrganizationTestAnalyteMapping> orgMappings = (organizationTestAnalyteMappingRepository != null && organization != null)
                ? organizationTestAnalyteMappingRepository.findByOrganizationIdOrderByDisplayOrderAsc(organization.getId())
                : List.of();
        Map<Integer, ServiceRequestTestRemark> remarksByTestId = new HashMap<>();
        if (serviceRequestTestRemarkRepository != null && organization != null && serviceRequest != null) {
            for (ServiceRequestTestRemark r : serviceRequestTestRemarkRepository
                    .findByServiceRequestIdAndOrganizationId(serviceRequest.getId(), organization.getId())) {
                remarksByTestId.put(r.getTestId(), r);
            }
        }

        // Batch fetch interpretation rules to eliminate N+1 queries
        List<Test> tests = observations.stream()
                .map(obs -> ReportInterpretationHelper.resolveTestForObservation(obs, srItems, orgMappings))
                .filter(Objects::nonNull).distinct().toList();
        List<TestAnalyte> analytes = observations.stream()
                .map(Observation::getAnalyte).filter(Objects::nonNull).distinct().toList();

        Map<Integer, List<OrganizationTestInterpretationRule>> testRulesMap = new HashMap<>();
        final Map<Integer, List<OrganizationAnalyteInterpretationRule>> analyteRulesMap = new HashMap<>();

        if (organization != null) {
            if (!tests.isEmpty()) {
                List<OrganizationTestInterpretationRule> tRules = organizationTestInterpretationRuleRepository
                        .findByOrganizationTestOrganizationAndOrganizationTestTestIn(organization, tests);
                testRulesMap = tRules.stream()
                        .filter(rule -> rule.getOrganizationTest() != null
                                && rule.getOrganizationTest().getTest() != null)
                        .collect(Collectors.groupingBy(rule -> rule.getOrganizationTest().getTest().getId()));
            }
            if (!analytes.isEmpty()) {
                List<OrganizationAnalyteInterpretationRule> aRules = organizationAnalyteInterpretationRuleRepository
                        .findByOrganizationAndAnalyteIn(organization, analytes);
                analyteRulesMap.putAll(aRules.stream()
                        .filter(rule -> rule.getAnalyte() != null)
                        .collect(Collectors.groupingBy(rule -> rule.getAnalyte().getId())));
            }
        }
        if (testInterpretationRuleRepository != null && !analytes.isEmpty()) {
            List<TestAnalyte> analytesNeedingFallback = analytes.stream()
                    .filter(a -> !analyteRulesMap.containsKey(a.getId()))
                    .toList();
            if (!analytesNeedingFallback.isEmpty()) {
                List<TestInterpretationRule> globalRules = testInterpretationRuleRepository.findByAnalyteIn(analytesNeedingFallback);
                for (TestInterpretationRule gr : globalRules) {
                    if (gr.getAnalyte() == null) continue;
                    OrganizationAnalyteInterpretationRule view = OrganizationAnalyteInterpretationRule.builder()
                            .analyte(gr.getAnalyte())
                            .conditionExpression(gr.getConditionExpression())
                            .classification(gr.getClassification())
                            .autoComment(gr.getAutoComment())
                            .reflexActionText(gr.getReflexActionText())
                            .clinicalContext(gr.getClinicalContext())
                            .priority(gr.getPriority())
                            .build();
                    analyteRulesMap.computeIfAbsent(gr.getAnalyte().getId(), k -> new ArrayList<>()).add(view);
                }
            }
        }

        List<TestGroup> testGroups = buildTestGroups(serviceRequest, observations, historyMap, testRulesMap,
                analyteRulesMap, srItems, orgMappings, remarksByTestId);
        DoctorSignature signature = buildDoctorSignature(serviceRequest, approvalStatus, observations);

        ReportApprovalService.ReportMetadata meta = reportApprovalService.buildReportMetadata(
                serviceRequest, approvalStatus.getApprovedAt());
        ReportMetadataDTO metadata = new ReportMetadataDTO(
                meta.ulrNumber(),
                imageService.buildQrImageUrl(meta.accreditationScopeQrContent()),
                imageService.buildQrImageUrl(meta.reportIntegrityQrContent()),
                meta.accreditationScopeQrContent(),
                meta.reportIntegrityQrContent(),
                reportApprovalService.formatDateTime(OffsetDateTime.now()));

        AnalyticsSummary analytics = null;
        List<LongitudinalTrend> trends = null;
        List<String> insights = new ArrayList<>();
        if (REPORT_TYPE_SMART.equals(normalizedReportType)) {
            analytics = buildAnalyticsSummary(testGroups, observations);
            trends = List.of();
            insights = buildSmartInsights(testGroups, analytics);
        }

        String reportTitle = REPORT_TYPE_SMART.equals(normalizedReportType)
                ? "Smart Diagnostic Report"
                : "Diagnostic Report";

        return new DiagnosticReportDTO(
                normalizedReportType, reportTitle,
                patientDetails, testGroups,
                signature, analytics, trends,
                insights, metadata, branding, withHeader);
    }

    private Map<Integer, List<Observation>> buildHistoryMap(List<Observation> observations,
            Integer serviceRequestId,
            Patient patient,
            Organization organization,
            String reportType) {
        if (!REPORT_TYPE_SMART.equals(reportType) || patient == null || organization == null) {
            return Map.of();
        }

        List<Integer> analyteIds = observations.stream()
                .filter(obs -> obs.getAnalyte() != null && obs.getValueNumeric() != null)
                .map(obs -> obs.getAnalyte().getId())
                .distinct()
                .toList();

        if (analyteIds.isEmpty())
            return Map.of();

        List<Observation> allHistory = observationRepository.findHistoricalByAnalyteIdsAndPatientAndOrganization(
                analyteIds, patient.getId(), organization.getId(), serviceRequestId);

        Map<Integer, List<Observation>> histByAnalyte = allHistory.stream()
                .filter(obs -> obs.getAnalyte() != null)
                .collect(Collectors.groupingBy(obs -> obs.getAnalyte().getId()));

        Map<Integer, List<Observation>> map = new HashMap<>();
        for (Observation obs : observations) {
            if (obs.getAnalyte() == null || obs.getValueNumeric() == null)
                continue;
            int analyteId = obs.getAnalyte().getId();

            List<Observation> values = histByAnalyte.getOrDefault(analyteId, List.of()).stream()
                    .sorted(Comparator.comparing(Observation::getEffectiveDateTime,
                            Comparator.nullsLast(Comparator.reverseOrder())))
                    .limit(10)
                    .sorted(Comparator.comparing(Observation::getEffectiveDateTime,
                            Comparator.nullsLast(Comparator.naturalOrder())))
                    .collect(Collectors.toCollection(ArrayList::new));
            values.add(obs);
            map.put(analyteId, values);
        }
        return map;
    }

    private List<TestGroup> buildTestGroups(ServiceRequest serviceRequest,
            List<Observation> observations,
            Map<Integer, List<Observation>> historyMap,
            Map<Integer, List<OrganizationTestInterpretationRule>> testRulesMap,
            Map<Integer, List<OrganizationAnalyteInterpretationRule>> analyteRulesMap,
            List<ServiceRequestItem> srItems,
            List<OrganizationTestAnalyteMapping> orgMappings,
            Map<Integer, ServiceRequestTestRemark> remarksByTestId) {
        Map<Test, List<Observation>> grouped = new LinkedHashMap<>();
        for (Observation obs : observations) {
            Test resolvedTest = ReportInterpretationHelper.resolveTestForObservation(obs, srItems, orgMappings);
            if (resolvedTest != null) {
                grouped.computeIfAbsent(resolvedTest, k -> new ArrayList<>()).add(obs);
            }
        }

        Map<Integer, String> packagePrefixMap = new HashMap<>();
        for (ServiceRequestItem item : srItems) {
            if (item.getTest() != null && item.getTestPackage() != null) {
                packagePrefixMap.put(item.getTest().getId(), "[" + item.getTestPackage().getPackageName() + "] ");
            }
        }

        List<TestGroup> groups = new ArrayList<>();
        for (Map.Entry<Test, List<Observation>> entry : grouped.entrySet()) {
            Test test = entry.getKey();
            List<Observation> obsList = ReportInterpretationHelper.sortObservationsByMappingOrder(
                    test, entry.getValue(), orgMappings);

            List<AnalyteResult> analytes = obsList.stream()
                    .map(obs -> buildAnalyteResult(obs, historyMap.getOrDefault(obs.getAnalyte().getId(), List.of()),
                            analyteRulesMap))
                    .toList();

            boolean hasAbnormal = analytes.stream().anyMatch(AnalyteResult::isAbnormal);
            List<OrganizationTestInterpretationRule> tRules = testRulesMap.getOrDefault(test.getId(), List.of());
            ServiceRequestTestRemark manualRemark = remarksByTestId.get(test.getId());
            InterpretationSummary structured = ReportInterpretationHelper.buildStructuredInterpretation(
                    obsList, analytes, tRules, manualRemark);
            String interpretation = buildLegacySummaryText(structured);

            String testDisplayName = packagePrefixMap.getOrDefault(test.getId(), "") + test.getTestName();
            TestGroup group = new TestGroup(testDisplayName, analytes.size(), hasAbnormal, interpretation, analytes);
            group.setStructuredInterpretation(structured);
            groups.add(group);
        }
        return groups;
    }

    private String buildLegacySummaryText(InterpretationSummary structured) {
        if (structured == null) return "";
        if (structured.getItems() != null && !structured.getItems().isEmpty()) {
            return structured.getItems().stream()
                    .map(i -> i.getSummary() != null ? i.getSummary() : i.getTitle())
                    .filter(Objects::nonNull)
                    .collect(Collectors.joining("; "));
        }
        if (structured.getPathologistRemark() != null && !structured.getPathologistRemark().isBlank()) {
            return structured.getPathologistRemark();
        }
        return "";
    }

    private AnalyteResult buildAnalyteResult(Observation obs, List<Observation> history,
            Map<Integer, List<OrganizationAnalyteInterpretationRule>> rulesMap) {
        String analyteName = obs.getAnalyte() != null ? obs.getAnalyte().getAnalyteName() : "Unknown";

        String value = "N/A";
        if (obs.getValueString() != null) {
            value = obs.getValueString();
        } else if (obs.getValueNumeric() != null) {
            BigDecimal numVal = obs.getValueNumeric();
            int scale = 0;
            boolean scaleFound = false;
            if (obs.getReferenceRange() != null) {
                BigDecimal low = obs.getReferenceRange().getLowValue();
                BigDecimal high = obs.getReferenceRange().getHighValue();
                if (low != null) {
                    scale = Math.max(0, low.stripTrailingZeros().scale());
                    scaleFound = true;
                }
                if (high != null) {
                    int highScale = Math.max(0, high.stripTrailingZeros().scale());
                    scale = scaleFound ? Math.max(scale, highScale) : highScale;
                    scaleFound = true;
                }
            }
            if (scaleFound) {
                value = numVal.setScale(scale, java.math.RoundingMode.HALF_UP).toPlainString();
            } else {
                value = numVal.stripTrailingZeros().toPlainString();
            }
        }

        String unit = obs.getUnit() != null ? obs.getUnit().getName() : "";
        String status = obs.getInterpretationCode() != null ? obs.getInterpretationCode() : "Normal";
        boolean isAbnormal = !"N".equalsIgnoreCase(status) && !"Normal".equalsIgnoreCase(status);
        String statusClass = isAbnormal ? "status-abnormal" : "status-normal";

        BigDecimal[] bounds = getNumericBounds(obs);
        int markerPercent = computeMarkerPercent(obs);
        String refLowDisplay = bounds[0] != null ? formatReferenceValue(bounds[0]) : "";
        String refHighDisplay = bounds[1] != null ? formatReferenceValue(bounds[1]) : "";

        // Compute scale extremes: normal zone occupies 30%-70% of bar,
        // so scaleMin = low - 0.75*span and scaleMax = high + 0.75*span
        String[] scaleDisplay = computeScaleDisplayBounds(bounds);
        String scaleMinDisplay = scaleDisplay[0];
        String scaleMaxDisplay = scaleDisplay[1];

        BigDecimal refLow = bounds[0];
        BigDecimal refHigh = bounds[1];
        String sparklineSvg = imageService.buildSparklineSvgWithTimestamps(history, 350, 80, refLow, refHigh);

        // Evaluate Analyte-level rules (only if abnormal to keep report clean)
        String interpretation = "";
        if (isAbnormal && obs.getAnalyte() != null) {
            List<OrganizationAnalyteInterpretationRule> rules = rulesMap != null
                    ? rulesMap.getOrDefault(obs.getAnalyte().getId(), List.of())
                    : List.of();
            interpretation = evaluateAnalyteRules(rules, obs, value);
        }

        String method = "";
        if (obs.getAnalyte() != null) {
            if (obs.getAnalyte().getMethod() != null && !obs.getAnalyte().getMethod().isEmpty()) {
                method = obs.getAnalyte().getMethod();
            } else if (obs.getAnalyte().getParentTest() != null) {
                method = obs.getAnalyte().getParentTest().getMethod();
            }
        }

        return new AnalyteResult(analyteName, value, unit, referenceRangeText(obs),
                refLowDisplay, refHighDisplay, scaleMinDisplay, scaleMaxDisplay, status, statusClass, isAbnormal,
                markerPercent, history != null ? history.size() : 0, sparklineSvg, interpretation, method);
    }

    private String evaluateAnalyteRules(List<OrganizationAnalyteInterpretationRule> rules, Observation obs,
            String formattedValue) {
        if (rules == null || rules.isEmpty())
            return "";
        return rules.stream()
                .filter(rule -> ReportInterpretationHelper.matchesAnalyteRule(rule, obs))
                .map(rule -> rule.getAutoComment() != null ? rule.getAutoComment() : rule.getClassification())
                .filter(Objects::nonNull)
                .map(comment -> comment.replace("<result-value>", formattedValue).replace("<result value>",
                        formattedValue))
                .collect(Collectors.joining("; "));
    }

    private AnalyticsSummary buildAnalyticsSummary(List<TestGroup> testGroups, List<Observation> observations) {
        int totalTests = testGroups.size();
        int totalAnalytes = observations.size();
        long abnormalCount = observations.stream().filter(this::isAbnormalObservation).count();
        int normalCount = (int) Math.max(0, totalAnalytes - abnormalCount);
        int abnormalCountInt = (int) abnormalCount;
        int abnormalPercent = totalAnalytes > 0 ? (int) Math.round((abnormalCount * 100.0) / totalAnalytes) : 0;

        List<PanelVolume> topPanels = testGroups.stream()
                .sorted(Comparator.comparingInt(TestGroup::analyteCount).reversed())
                .limit(4)
                .map(g -> {
                    int pct = totalAnalytes > 0
                            ? (int) Math.max(6, Math.round((g.analyteCount() * 100.0) / totalAnalytes))
                            : 0;
                    int abn = (int) g.analytes().stream().filter(AnalyteResult::isAbnormal).count();
                    return new PanelVolume(g.testName(), g.analyteCount(), abn, pct);
                })
                .toList();

        return new AnalyticsSummary(totalTests, totalAnalytes, normalCount, abnormalCountInt,
                100 - abnormalPercent, abnormalPercent, topPanels);
    }

    private List<String> buildInsights(List<TestGroup> testGroups, AnalyticsSummary analytics) {
        List<String> insights = new ArrayList<>();
        for (TestGroup g : testGroups) {
            if (g.hasAbnormalResults()) {
                long abnCount = g.analytes().stream().filter(AnalyteResult::isAbnormal).count();
                String interpretation = g.interpretation() == null ? "" : g.interpretation().trim();
                if (interpretation.length() > 120) {
                    interpretation = interpretation.substring(0, 117) + "...";
                }
                insights.add(abnCount + " abnormal finding(s) in " + g.testName() + ". " + interpretation);
            }
        }
        if (insights.isEmpty()) {
            insights.add("All results are within normal reference ranges.");
        }
        return insights.stream().limit(3).toList();
    }

    private BrandingDTO buildBrandingDTO(Organization org, boolean withHeader) {
        int hMm = org != null && org.getReportHeaderMarginMm() != null ? org.getReportHeaderMarginMm() : 0;
        int fMm = org != null && org.getReportFooterMarginMm() != null ? org.getReportFooterMarginMm() : 0;
        int hH = org != null && org.getReportHeaderHeightMm() != null ? org.getReportHeaderHeightMm() : 34;
        int fH = org != null && org.getReportFooterHeightMm() != null ? org.getReportFooterHeightMm() : 24;

        // When printing on a pre-printed pad (withHeader=false), fall back to header/footer height
        // if explicit pre-printed margins are unset or 0 so content never starts at 0mm.
        int prePrintedTop = hMm > 0 ? hMm : (hH > 0 ? hH : 34);
        int prePrintedBot = fMm > 0 ? fMm : (fH > 0 ? fH : 24);

        int pageMarginTop = withHeader ? hH : prePrintedTop;
        int pageMarginBot = withHeader ? fH : prePrintedBot;

        String header = (withHeader && org != null)
                ? safe(imageService.resolveImageDataUri(org.getHeaderImageAssetId(), org.getReportHeaderImage()))
                : "";
        String footer = (withHeader && org != null)
                ? safe(imageService.resolveImageDataUri(org.getFooterImageAssetId(), org.getReportFooterImage()))
                : "";
        return new BrandingDTO(header, footer, hMm, fMm, hH, fH, pageMarginTop, pageMarginBot);
    }

    private PatientDetails buildPatientDetails(Patient patient, ServiceRequest serviceRequest,
            List<Observation> observations,
            ReportApprovalStatusResponse approvalStatus) {
        String sampleId = observations.stream()
                .map(Observation::getSpecimen).filter(Objects::nonNull)
                .map(Specimen::getLocalSpecimenValue)
                .filter(v -> v != null && !v.isBlank()).findFirst().orElse("N/A");

        String referringDoctor = "N/A";
        if (serviceRequest.getEncounter() != null && serviceRequest.getEncounter().getReferenceDoctor() != null
                && !serviceRequest.getEncounter().getReferenceDoctor().isBlank()) {
            referringDoctor = serviceRequest.getEncounter().getReferenceDoctor();
        } else if (serviceRequest.getRequester() != null) {
            referringDoctor = reportApprovalService.buildPractitionerDisplayName(serviceRequest.getRequester());
        }

        OffsetDateTime collectionDate = observations.stream()
                .map(Observation::getEffectiveDateTime).filter(Objects::nonNull)
                .min(OffsetDateTime::compareTo).orElse(serviceRequest.getOrderDate());

        String reportDate = approvalStatus.getApprovedAt() != null
                ? reportApprovalService.formatDateTime(approvalStatus.getApprovedAt())
                : reportApprovalService.formatDateTime(OffsetDateTime.now());

        String sampleType = observations.stream()
                .map(Observation::getSpecimen).filter(Objects::nonNull)
                .map(Specimen::getSpecimenType).filter(Objects::nonNull)
                .map(SpecimenType::getName)
                .filter(v -> v != null && !v.isBlank()).findFirst().orElse("Blood");

        return new PatientDetails(
                patient != null ? getPatientName(patient) : "N/A",
                patient != null ? computeAge(patient.getDateOfBirth()) : "N/A",
                patient != null ? safe(patient.getGender()) : "N/A",
                patient != null ? safe(patient.getLocalMrnValue()) : "N/A",
                sampleId, referringDoctor,
                reportApprovalService.formatDateTime(collectionDate), reportDate,
                safe(serviceRequest.getLocalOrderValue()), sampleType);
    }

    private DoctorSignature buildDoctorSignature(ServiceRequest serviceRequest,
            ReportApprovalStatusResponse approvalStatus,
            List<Observation> observations) {
        Practitioner encounterApprover = (serviceRequest != null && serviceRequest.getEncounter() != null)
                ? serviceRequest.getEncounter().getApprovingPractitioner()
                : null;
        Practitioner practitioner = encounterApprover != null
                ? encounterApprover
                : observations.stream()
                        .filter(obs -> obs.getPerformer() != null)
                        .max(Comparator.comparing(Observation::getIssuedDateTime,
                                Comparator.nullsLast(Comparator.naturalOrder())))
                        .map(Observation::getPerformer).orElse(null);

        String degrees = (practitioner != null && practitioner.getDegrees() != null)
                ? practitioner.getDegrees().trim()
                : "";
        String designation = (practitioner != null && practitioner.getDesignation() != null)
                ? practitioner.getDesignation().trim()
                : "";
        String regNo = (practitioner != null && practitioner.getMciRegNo() != null && !practitioner.getMciRegNo().isBlank())
                ? "Reg. No: " + practitioner.getMciRegNo().trim()
                : "";

        List<String> qualParts = new ArrayList<>();
        if (!degrees.isBlank()) qualParts.add(degrees);
        if (!designation.isBlank()) qualParts.add(designation);
        if (!regNo.isBlank()) qualParts.add(regNo);
        String qualification = String.join(" • ", qualParts);
        String approvedAt = approvalStatus.getApprovedAt() != null
                ? reportApprovalService.formatDateTime(approvalStatus.getApprovedAt())
                : "";

        return new DoctorSignature(
                safe(approvalStatus.getApprovedDoctorName()),
                safe(approvalStatus.getApprovedDoctorSignatureImage()),
                qualification,
                degrees,
                designation,
                regNo,
                approvedAt);
    }

    private String buildTestInterpretation(ServiceRequest serviceRequest, Test test,
            List<Observation> observations,
            Map<Integer, List<OrganizationTestInterpretationRule>> testRulesMap) {
        if (test == null)
            return "";
        List<OrganizationTestInterpretationRule> rules = testRulesMap.getOrDefault(test.getId(), List.of());

        if (!rules.isEmpty()) {
            StandardEvaluationContext context = new StandardEvaluationContext();
            // Map each analyte to its value for complex multi-analyte rules
            for (Observation obs : observations) {
                if (obs.getAnalyte() != null && obs.getAnalyte().getAnalyteName() != null) {
                    String varName = obs.getAnalyte().getAnalyteName().replaceAll("[^a-zA-Z0-9]", "_").toLowerCase();
                    if (!varName.isBlank()) {
                        context.setVariable(varName, obs.getValueNumeric());
                        context.setVariable(varName + "_status", obs.getInterpretationCode());
                    }
                }
            }

            String fromRules = rules.stream()
                    .filter(rule -> {
                        try {
                            Expression exp = spelParser.parseExpression(rule.getConditionExpression());
                            return Boolean.TRUE.equals(exp.getValue(context, Boolean.class));
                        } catch (Exception e) {
                            return false;
                        }
                    })
                    .map(rule -> rule.getAutoComment() != null ? rule.getAutoComment() : rule.getClassification())
                    .filter(Objects::nonNull).distinct()
                    .collect(Collectors.joining("; "));
            if (!fromRules.isBlank())
                return fromRules;
        }

        // For clean reports, only display status summary if there is at least one
        // abnormal analyte
        boolean hasAbnormal = observations.stream()
                .anyMatch(
                        obs -> obs.getInterpretationCode() != null && !"N".equalsIgnoreCase(obs.getInterpretationCode())
                                && !"Normal".equalsIgnoreCase(obs.getInterpretationCode()));

        if (hasAbnormal) {
            LinkedHashSet<String> codes = observations.stream()
                    .map(Observation::getInterpretationCode)
                    .filter(Objects::nonNull).map(String::trim).filter(c -> !c.isBlank())
                    .filter(c -> !"N".equalsIgnoreCase(c) && !"Normal".equalsIgnoreCase(c))
                    .map(this::mapInterpretationCodeToText)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            if (!codes.isEmpty())
                return String.join("; ", codes);
        }

        return ""; // Return empty string to completely hide interpretation box for fully normal
                   // panels
    }

    private List<String> buildSmartInsights(List<TestGroup> testGroups, AnalyticsSummary analytics) {
        List<String> insights = new ArrayList<>();
        if (analytics != null && analytics.getAbnormalCount() > 0) {
            insights.add("CRITICAL: " + analytics.getAbnormalCount() + " abnormal markers detected across "
                    + testGroups.size() + " test panels.");
            insights.add("CORRELATION: Clinical correlation with physical symptoms and medical history is advised.");

            // Add specific categorical recommendations (Hybrid Level 3)
            boolean hasHighCholesterol = testGroups.stream().anyMatch(g -> g.getTestName() != null
                    && g.getTestName().toLowerCase().contains("lipid") && g.isHasAbnormalResults());
            if (hasHighCholesterol) {
                insights.add(
                        "RECOMMENDATION: Low-fat diet and regular cardiovascular exercise are recommended for lipid management.");
            }

            boolean hasLiverIssue = testGroups.stream().anyMatch(g -> g.getTestName() != null
                    && g.getTestName().toLowerCase().contains("liver") && g.isHasAbnormalResults());
            if (hasLiverIssue) {
                insights.add(
                        "RECOMMENDATION: Avoid hepatotoxic substances (e.g., alcohol, certain medications) and monitor liver enzyme trends.");
            }
        } else {
            insights.add("All tested parameters are within physiological reference ranges.");
            insights.add(
                    "Maintaining a balanced diet and regular health check-ups is recommended for continued wellness.");
        }
        return insights;
    }

    private String mapInterpretationCodeToText(String code) {
        return switch (code.trim().toUpperCase(Locale.ENGLISH)) {
            case "N" -> "Within reference range";
            case "H" -> "Above reference range";
            case "HH" -> "Critically high";
            case "L" -> "Below reference range";
            case "LL" -> "Critically low";
            case "A" -> "Abnormal finding";
            default -> code;
        };
    }

    private boolean isAbnormalObservation(Observation obs) {
        return "status-abnormal".equals(buildSmartStatusClass(obs));
    }

    BigDecimal[] getNumericBounds(Observation obs) {
        BigDecimal low = null;
        BigDecimal high = null;

        if (obs.getReferenceRange() != null) {
            low = obs.getReferenceRange().getLowValue();
            high = obs.getReferenceRange().getHighValue();
        }


        // Try to parse from text range
        String textRange = null;
        if (obs.getReferenceRange() != null) {
            textRange = obs.getReferenceRange().getTextRange();
        }
        if ((textRange == null || textRange.isBlank()) && obs.getAnalyte() != null) {
            textRange = obs.getAnalyte().getBiologicalRefInterval();
        }

        if (textRange != null && !textRange.isBlank()) {
            try {
                // Demographic details
                String gender = (obs.getPatient() != null) ? obs.getPatient().getGender() : null;
                LocalDate dob = (obs.getPatient() != null) ? obs.getPatient().getDateOfBirth() : null;

                // Split parts by |, ;, or newlines, or commas
                String[] splitParts = textRange.split("[|;\\n,]");
                List<String> parts = new ArrayList<>();
                for (String part : splitParts) {
                    if (!part.isBlank()) {
                        parts.add(part.trim());
                    }
                }

                // Demographic filtering
                List<String> specificMatched = new ArrayList<>();
                List<String> generalMatched = new ArrayList<>();
                boolean hasSpecificParts = false;
                
                for (String part : parts) {
                    boolean genderMatch = ClinicalRangeEvaluator.matchesGenderText(part, gender);
                    boolean ageMatch = ClinicalRangeEvaluator.matchesAgeText(part, dob);
                    
                    String partLower = part.toLowerCase();
                    boolean isSpecific = partLower.matches(".*\\b(f|male|males|men|man|female|females|women|woman|yr|year|age|d|m|y|month|day|week)s?\\b.*");
                    if (isSpecific) {
                        hasSpecificParts = true;
                    }
                    if (genderMatch && ageMatch) {
                        if (isSpecific) {
                            specificMatched.add(part);
                        } else {
                            generalMatched.add(part);
                        }
                    }
                }

                if (!specificMatched.isEmpty()) {
                    parts = specificMatched;
                } else if (!generalMatched.isEmpty()) {
                    parts = generalMatched;
                } else if (hasSpecificParts) {
                    // Patient is demographic-specific but didn't match any of the specific parts
                    // Return database defaults.
                    return new BigDecimal[]{low, high};
                }

                // Parse each part
                List<BigDecimal[]> normalRanges = new ArrayList<>();
                List<BigDecimal> lowBounds = new ArrayList<>();
                List<BigDecimal> highBounds = new ArrayList<>();

                for (String part : parts) {
                    String cond = "";
                    String label = "";
                    
                    int colonIdx = part.indexOf(':');
                    if (colonIdx != -1) {
                        String left = part.substring(0, colonIdx).trim();
                        String right = part.substring(colonIdx + 1).trim();
                        
                        boolean leftDemographic = left.toLowerCase().matches(".*\\b(f|male|males|men|man|female|females|women|woman|d|m|y|yr|year|month|day|week)s?\\b.*");
                        boolean rightDemographic = right.toLowerCase().matches(".*\\b(f|male|males|men|man|female|females|women|woman|d|m|y|yr|year|month|day|week)s?\\b.*");
                        
                        if (leftDemographic && !rightDemographic) {
                            cond = right;
                            label = left;
                        } else if (rightDemographic && !leftDemographic) {
                            cond = left;
                            label = right;
                        } else {
                            boolean leftHasNumericOrOp = left.matches(".*(?:<|>|≤|≥|=|\\bto\\b|[0-9]).*");
                            boolean rightHasNumericOrOp = right.matches(".*(?:<|>|≤|≥|=|\\bto\\b|[0-9]).*");
                            if (leftHasNumericOrOp && !rightHasNumericOrOp) {
                                cond = left;
                                label = right;
                            } else {
                                cond = right;
                                label = left;
                            }
                        }
                    } else {
                        Matcher mRange = Pattern.compile("([0-9.]+)\\s*(?:-|–|—|to)\\s*([0-9.]+)").matcher(part);
                        Matcher mLimit = Pattern.compile("(?:<|>|≤|≥|<=|>=|upto|up\\s+to)\\s*([0-9.]+)").matcher(part);
                        if (mRange.find()) {
                            cond = mRange.group();
                            label = part.replace(cond, "").trim();
                        } else if (mLimit.find()) {
                            cond = mLimit.group();
                            label = part.replace(cond, "").trim();
                        } else {
                            cond = "";
                            label = part;
                        }
                    }

                    cond = cond.trim();
                    label = label.trim();
                    String code = ClinicalRangeEvaluator.mapLabelToInterpretationCode(label);

                    BigDecimal partLow = null;
                    BigDecimal partHigh = null;
                    boolean parsed = false;

                    // 1. Check for standard range: "10 - 20"
                    Matcher mRange = Pattern.compile("([0-9.]+)\\s*(?:-|–|—|to)\\s*([0-9.]+)").matcher(cond);
                    if (mRange.find()) {
                        partLow = new BigDecimal(mRange.group(1));
                        partHigh = new BigDecimal(mRange.group(2));
                        parsed = true;
                    }
                    
                    // 2. Check for less than: "< 40", "upto 35"
                    if (!parsed) {
                        Matcher mLess = Pattern.compile("(?:<|≤|<=|upto|up\\s+to)\\s*([0-9.]+)").matcher(cond.toLowerCase());
                        if (mLess.find()) {
                            partLow = BigDecimal.ZERO;
                            partHigh = new BigDecimal(mLess.group(1));
                            parsed = true;
                        }
                    }

                    // 3. Check for greater than: "> 60"
                    if (!parsed) {
                        Matcher mGreater = Pattern.compile("(?:>|≥|>=)\\s*([0-9.]+)").matcher(cond);
                        if (mGreater.find()) {
                            partLow = new BigDecimal(mGreater.group(1));
                            partHigh = null;
                            parsed = true;
                        }
                    }

                    // 4. Special check for "Control- 11.5" anywhere in the part
                    if (!parsed) {
                        Matcher mControl = Pattern.compile("control[- ]*([0-9.]+)", Pattern.CASE_INSENSITIVE).matcher(part);
                        if (mControl.find()) {
                            partLow = BigDecimal.ZERO;
                            partHigh = new BigDecimal(mControl.group(1));
                            parsed = true;
                        }
                    }

                    if (parsed) {
                        if ("N".equals(code)) {
                            normalRanges.add(new BigDecimal[]{partLow, partHigh});
                        } else if ("L".equals(code)) {
                            if (partLow != null) lowBounds.add(partLow);
                            if (partHigh != null) lowBounds.add(partHigh);
                        } else if ("H".equals(code)) {
                            if (partLow != null) highBounds.add(partLow);
                            if (partHigh != null) highBounds.add(partHigh);
                        }
                    }
                }

                BigDecimal parsedLow = null;
                BigDecimal parsedHigh = null;

                if (!normalRanges.isEmpty()) {
                    boolean hasNullLow = false;
                    boolean hasNullHigh = false;
                    for (BigDecimal[] range : normalRanges) {
                        if (range[0] == null) hasNullLow = true;
                        if (range[1] == null) hasNullHigh = true;
                    }
                    
                    for (BigDecimal[] range : normalRanges) {
                        if (!hasNullLow && range[0] != null) {
                            if (parsedLow == null || range[0].compareTo(parsedLow) < 0) {
                                parsedLow = range[0];
                            }
                        }
                        if (!hasNullHigh && range[1] != null) {
                            if (parsedHigh == null || range[1].compareTo(parsedHigh) > 0) {
                                parsedHigh = range[1];
                            }
                        }
                    }
                    if (hasNullLow) parsedLow = null;
                    if (hasNullHigh) parsedHigh = null;
                } else {
                    // No normal ranges, use L and H bounds
                    if (!lowBounds.isEmpty()) {
                        for (BigDecimal lb : lowBounds) {
                            if (parsedLow == null || lb.compareTo(parsedLow) > 0) {
                                parsedLow = lb;
                            }
                        }
                    }
                    if (!highBounds.isEmpty()) {
                        for (BigDecimal hb : highBounds) {
                            if (parsedHigh == null || hb.compareTo(parsedHigh) < 0) {
                                parsedHigh = hb;
                            }
                        }
                    }
                }

                if (parsedLow != null || parsedHigh != null) {
                    return new BigDecimal[]{parsedLow, parsedHigh};
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        return new BigDecimal[]{low, high};
    }

    BigDecimal getNumericValue(Observation obs) {
        if (obs.getValueNumeric() != null) {
            return obs.getValueNumeric();
        }
        if (obs.getValueString() != null && !obs.getValueString().isBlank()) {
            try {
                Matcher m = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)").matcher(obs.getValueString());
                if (m.find()) {
                    return new BigDecimal(m.group(1));
                }
            } catch (Exception e) {
                // ignore
            }
        }
        return null;
    }

    private boolean isCriticalObservation(Observation obs) {
        String code = safe(obs.getInterpretationCode()).toUpperCase(Locale.ENGLISH);
        if ("HH".equals(code) || "LL".equals(code))
            return true;
        BigDecimal[] bounds = getNumericBounds(obs);
        BigDecimal low = bounds[0];
        BigDecimal high = bounds[1];
        BigDecimal value = getNumericValue(obs);
        if (value != null && (low != null || high != null)) {
            if (low != null && value.compareTo(low.multiply(BigDecimal.valueOf(0.8))) < 0)
                return true;
            if (high != null && value.compareTo(high.multiply(BigDecimal.valueOf(1.2))) > 0)
                return true;
        }
        return false;
    }

    private String buildSmartStatusLabel(Observation obs) {
        if (isCriticalObservation(obs))
            return "Critical";
        if (isValueOutOfRange(obs))
            return "Abnormal";
        String code = safe(obs.getInterpretationCode()).trim().toUpperCase(Locale.ENGLISH);
        if ("H".equals(code) || "HH".equals(code) || "L".equals(code) || "LL".equals(code) || "A".equals(code))
            return "Abnormal";
        BigDecimal[] bounds = getNumericBounds(obs);
        BigDecimal low = bounds[0];
        BigDecimal high = bounds[1];
        BigDecimal value = getNumericValue(obs);
        if (value != null && low != null && high != null) {
            BigDecimal span = high.subtract(low);
            if (span.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal band = span.multiply(BigDecimal.valueOf(0.1));
                if (value.compareTo(low.add(band)) <= 0 || value.compareTo(high.subtract(band)) >= 0)
                    return "Borderline";
            }
        }
        return "Normal";
    }

    private String buildSmartStatusClass(Observation obs) {
        if (isCriticalObservation(obs) || isValueOutOfRange(obs))
            return "status-abnormal";
        String code = safe(obs.getInterpretationCode()).trim().toUpperCase(Locale.ENGLISH);
        if ("H".equals(code) || "HH".equals(code) || "L".equals(code) || "LL".equals(code) || "A".equals(code))
            return "status-abnormal";
        if ("N".equals(code))
            return "status-normal";
        BigDecimal[] bounds = getNumericBounds(obs);
        BigDecimal low = bounds[0];
        BigDecimal high = bounds[1];
        BigDecimal value = getNumericValue(obs);
        if (value != null && low != null && high != null) {
            BigDecimal span = high.subtract(low);
            if (span.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal band = span.multiply(BigDecimal.valueOf(0.1));
                if (value.compareTo(low.add(band)) <= 0 || value.compareTo(high.subtract(band)) >= 0)
                    return "status-borderline";
            }
        }
        return isValueInRange(obs) ? "status-normal" : "";
    }

    private boolean isValueOutOfRange(Observation obs) {
        BigDecimal value = getNumericValue(obs);
        if (value == null)
            return false;
        BigDecimal[] bounds = getNumericBounds(obs);
        BigDecimal low = bounds[0];
        BigDecimal high = bounds[1];
        return (low != null && value.compareTo(low) < 0) || (high != null && value.compareTo(high) > 0);
    }

    private boolean isValueInRange(Observation obs) {
        BigDecimal value = getNumericValue(obs);
        if (value == null)
            return false;
        BigDecimal[] bounds = getNumericBounds(obs);
        BigDecimal low = bounds[0];
        BigDecimal high = bounds[1];
        if (low == null && high == null)
            return false;
        return (low == null || value.compareTo(low) >= 0) && (high == null || value.compareTo(high) <= 0);
    }

    int computeMarkerPercent(Observation obs) {
        BigDecimal valueVal = getNumericValue(obs);
        if (valueVal == null) {
            return 50;
        }
        BigDecimal[] bounds = getNumericBounds(obs);
        BigDecimal lowBd = bounds[0];
        BigDecimal highBd = bounds[1];

        if (lowBd == null && highBd == null) {
            return 50;
        }
        if (lowBd == null) {
            return valueVal.compareTo(highBd) > 0 ? 85 : 30;
        }
        if (highBd == null) {
            return valueVal.compareTo(lowBd) >= 0 ? 70 : 15;
        }

        double low = lowBd.doubleValue();
        double high = highBd.doubleValue();
        double val = valueVal.doubleValue();
        double span = high - low;
        if (span <= 0) {
            return val > high ? 90 : (val < low ? 10 : 50);
        }
        double pct = 30 + ((val - low) / span) * 40;
        return (int) Math.min(98, Math.max(2, pct));
    }

    /**
     * Computes the display labels for the leftmost and rightmost tick of the reference bar.
     * The bar maps the normal zone to 30%-70% of its width:
     *   markerPct = 30 + ((val - low) / span) * 40
     * So 0% of the bar = low - 0.75*span  (scaleMin)
     *    100% of the bar = high + 0.75*span (scaleMax)
     * Returns [scaleMinDisplay, scaleMaxDisplay]. Falls back to refLow/refHigh when span is unknown.
     */
    String[] computeScaleDisplayBounds(BigDecimal[] bounds) {
        BigDecimal low = bounds[0];
        BigDecimal high = bounds[1];
        if (low == null && high == null) {
            return new String[]{"", ""};
        }
        if (low == null) {
            // Only high known; show something left of it
            return new String[]{"", formatReferenceValue(high)};
        }
        if (high == null) {
            // Only low known
            return new String[]{formatReferenceValue(low), ""};
        }
        BigDecimal span = high.subtract(low);
        if (span.compareTo(BigDecimal.ZERO) <= 0) {
            return new String[]{formatReferenceValue(low), formatReferenceValue(high)};
        }
        // scale extremes: low - 0.75*span  and  high + 0.75*span
        BigDecimal buffer = span.multiply(new BigDecimal("0.75"));
        BigDecimal scaleMin = low.subtract(buffer);
        BigDecimal scaleMax = high.add(buffer);
        // Don't show negative scale min if low >= 0
        if (low.compareTo(BigDecimal.ZERO) >= 0 && scaleMin.compareTo(BigDecimal.ZERO) < 0) {
            scaleMin = BigDecimal.ZERO;
        }
        return new String[]{formatReferenceValue(scaleMin), formatReferenceValue(scaleMax)};
    }

    private String formatReferenceValue(BigDecimal val) {
        if (val == null)
            return "";
        return val.stripTrailingZeros().toPlainString();
    }

    private String referenceRangeText(Observation obs) {
        ReferenceRange referenceRange = obs.getReferenceRange();
        if (referenceRange == null)
            return "";
        if (referenceRange.getTextRange() != null && !referenceRange.getTextRange().isBlank())
            return referenceRange.getTextRange();
        if (referenceRange.getLowValue() != null || referenceRange.getHighValue() != null) {
            return formatReferenceValue(referenceRange.getLowValue())
                    + " - "
                    + formatReferenceValue(referenceRange.getHighValue());
        }
        return "";
    }

    private String getPatientName(Patient patient) {
        return (safe(patient.getFirstName()) + " " + safe(patient.getLastName())).trim();
    }

    private String computeAge(LocalDate dob) {
        if (dob == null)
            return "N/A";
        Period period = Period.between(dob, LocalDate.now());
        if (period.getYears() == 0) {
            return period.getMonths() + " months";
        }
        return period.getYears() + " yrs";
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

}
