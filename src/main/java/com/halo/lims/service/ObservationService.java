package com.halo.lims.service;

import com.halo.lims.audit.AuditDiffUtil;
import com.halo.lims.constant.EncounterStatus;
import com.halo.lims.dto.audit.AuditEventRequest;
import com.halo.lims.dto.observation.ObservationBatchItemRequest;
import com.halo.lims.dto.observation.ObservationBatchSaveRequest;
import com.halo.lims.dto.observation.ObservationCreateRequest;
import com.halo.lims.dto.observation.ObservationResponse;
import com.halo.lims.dto.observation.ObservationUpdateRequest;
import com.halo.lims.model.*;
import com.halo.lims.repository.*;
import com.halo.lims.util.ClinicalRangeEvaluator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;
import com.halo.lims.dto.observation.ObservationHistoryPointResponse;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ObservationService {

    private final ObservationRepository observationRepository;
    private final TestAnalyteRepository testAnalyteRepository;
    private final ServiceRequestRepository serviceRequestRepository;
    private final SpecimenRepository specimenRepository;
    private final PractitionerRepository practitionerRepository;
    private final EncounterRepository encounterRepository;
    private final ReferenceRangeRepository referenceRangeRepository;
    private final ReportApprovalService reportApprovalService;
    private final ReferenceRangeMatcher referenceRangeMatcher;
    private final ClinicalInterpretationEvaluator clinicalInterpretationEvaluator;
    private final ActivityAuditService activityAuditService;

    @Transactional
    public ObservationResponse createObservation(ObservationCreateRequest request, Integer performerId) {
        log.info("Creating observation for service request: {}", request.getServiceRequestId());

        ServiceRequest sr = serviceRequestRepository.findById(request.getServiceRequestId())
                .orElseThrow(() -> new IllegalArgumentException("Service Request not found"));

        TestAnalyte analyte = testAnalyteRepository.findById(request.getAnalyteId())
                .orElseThrow(() -> new IllegalArgumentException("Analyte not found"));

        Practitioner performer = practitionerRepository.findById(performerId)
                .orElseThrow(() -> new IllegalArgumentException("Performer not found"));

        Specimen specimen = null;
        if (request.getSpecimenId() != null) {
            specimen = specimenRepository.findById(request.getSpecimenId()).orElse(null);
        }

        Observation obs = Observation.builder()
                .serviceRequest(sr)
                .patient(sr.getPatient())
                .analyte(analyte)
                .specimen(specimen)
                .performer(performer)
                .status("preliminary")
                .valueNumeric(request.getValueNumeric())
                .valueString(request.getValueString())
                .valueCode(request.getValueCode())
                .valueCodeSystem(request.getValueCodeSystem())
                .comments(request.getComments())
                .clinicalPhase(request.getClinicalPhase())
                .effectiveDateTime(request.getEffectiveDateTime() != null ? request.getEffectiveDateTime() : OffsetDateTime.now())
                .issuedDateTime(OffsetDateTime.now())
                .localObservationSystem("LIMS")
                .localObservationValue(UUID.randomUUID().toString())
                .unit(analyte.getUnit())
                .build();

        applyReferenceRangeInterpretation(obs);
        applyCriticalThresholds(obs);
        applyClinicalInterpretationComment(obs);

        Observation saved = observationRepository.save(obs);
        activityAuditService.log(AuditEventRequest.builder()
                .organizationId(sr.getPatient().getOrganization().getId())
                .module("CLINICAL")
                .actionCode("RESULT_ENTERED")
                .summary("Entered result for " + analyte.getAnalyteName() + " on order " + sr.getLocalOrderValue())
                .severity("INFO")
                .entityType("Observation")
                .entityId(String.valueOf(saved.getId()))
                .entityDisplay(analyte.getAnalyteName())
                .parentEntityType("ServiceRequest")
                .parentEntityId(String.valueOf(sr.getId()))
                .metadata(Map.of(
                        "value", saved.getValueNumeric() != null ? saved.getValueNumeric() : String.valueOf(saved.getValueString()),
                        "unit", saved.getUnit() != null && saved.getUnit().getName() != null ? saved.getUnit().getName() : ""
                ))
                .build());
        return mapToResponse(saved);
    }

    @Transactional
    public ObservationResponse updateObservation(Integer id, ObservationUpdateRequest request, Integer performerId) {
        log.info("Updating observation: {}", id);

        Observation obs = observationRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Observation not found"));

        if ("final".equals(obs.getStatus())) {
            throw new IllegalStateException("Cannot update finalized observation");
        }

        Object oldNumeric = obs.getValueNumeric();
        String oldString = obs.getValueString();
        String oldInterpretation = obs.getInterpretationCode();
        String oldComments = obs.getComments();

        obs.setValueNumeric(request.getValueNumeric());
        obs.setValueString(request.getValueString());
        obs.setValueCode(request.getValueCode());
        obs.setValueCodeSystem(request.getValueCodeSystem());
        obs.setComments(request.getComments());
        if (request.getClinicalPhase() != null) {
            obs.setClinicalPhase(request.getClinicalPhase());
        }
        obs.setInterpretationCode(request.getInterpretationCode());
        if (request.getEffectiveDateTime() != null) {
            obs.setEffectiveDateTime(request.getEffectiveDateTime());
        }

        applyReferenceRangeInterpretation(obs);
        applyCriticalThresholds(obs);
        applyClinicalInterpretationComment(obs);

        Observation saved = observationRepository.save(obs);
        ServiceRequest sr = saved.getServiceRequest();
        activityAuditService.log(AuditEventRequest.builder()
                .organizationId(sr.getPatient().getOrganization().getId())
                .module("CLINICAL")
                .actionCode("RESULT_UPDATED")
                .summary("Updated result for " + saved.getAnalyte().getAnalyteName() + " on order " + sr.getLocalOrderValue())
                .severity("SENSITIVE")
                .entityType("Observation")
                .entityId(String.valueOf(saved.getId()))
                .entityDisplay(saved.getAnalyte().getAnalyteName())
                .parentEntityType("ServiceRequest")
                .parentEntityId(String.valueOf(sr.getId()))
                .changes(AuditDiffUtil.builder()
                        .field("valueNumeric", oldNumeric, saved.getValueNumeric())
                        .field("valueString", oldString, saved.getValueString())
                        .field("interpretationCode", oldInterpretation, saved.getInterpretationCode())
                        .field("comments", oldComments, saved.getComments())
                        .build())
                .build());
        return mapToResponse(saved);
    }

    /**
     * Creates or updates multiple observations for a ServiceRequest in one transaction
     * and records a single consolidated activity_log entry containing only added/changed analytes.
     */
    @Transactional
    public List<ObservationResponse> saveObservationsBatch(ObservationBatchSaveRequest request, Integer performerId) {
        ServiceRequest sr = serviceRequestRepository.findById(request.getServiceRequestId())
                .orElseThrow(() -> new IllegalArgumentException("Service Request not found"));

        Practitioner performer = practitionerRepository.findById(performerId)
                .orElseThrow(() -> new IllegalArgumentException("Performer not found"));

        List<Observation> savedList = new ArrayList<>();
        AuditDiffUtil.Builder diffBuilder = AuditDiffUtil.builder();
        int enteredCount = 0;
        int updatedCount = 0;

        for (ObservationBatchItemRequest item : request.getItems()) {
            if (item.getObservationId() != null) {
                Observation obs = observationRepository.findById(item.getObservationId())
                        .orElseThrow(() -> new IllegalArgumentException("Observation not found: " + item.getObservationId()));
                if (!sr.getId().equals(obs.getServiceRequest().getId())) {
                    throw new IllegalArgumentException("Observation does not belong to service request " + sr.getId());
                }
                if ("final".equalsIgnoreCase(obs.getStatus())) {
                    throw new IllegalStateException("Cannot update finalized observation: " + obs.getAnalyte().getAnalyteName());
                }

                String beforeDisplay = formatObservationDisplayValue(obs.getValueNumeric(), obs.getValueString(), obs.getValueCode(), obs.getUnit());
                String beforeComments = obs.getComments();

                obs.setValueNumeric(item.getValueNumeric());
                obs.setValueString(item.getValueString());
                obs.setValueCode(item.getValueCode());
                obs.setValueCodeSystem(item.getValueCodeSystem());
                obs.setComments(item.getComments());
                obs.setInterpretationCode(item.getInterpretationCode());
                if (item.getEffectiveDateTime() != null) {
                    obs.setEffectiveDateTime(item.getEffectiveDateTime());
                }

                applyReferenceRangeInterpretation(obs);
                applyCriticalThresholds(obs);
                applyClinicalInterpretationComment(obs);

                Observation saved = observationRepository.save(obs);
                savedList.add(saved);

                String afterDisplay = formatObservationDisplayValue(saved.getValueNumeric(), saved.getValueString(), saved.getValueCode(), saved.getUnit());
                String prevNote = beforeComments != null ? beforeComments.trim() : "";
                String nextNote = saved.getComments() != null ? saved.getComments().trim() : "";
                boolean valueChanged = !Objects.equals(beforeDisplay, afterDisplay);
                boolean commentChanged = !Objects.equals(prevNote, nextNote);
                if (valueChanged || commentChanged) {
                    updatedCount++;
                    String analyteName = saved.getAnalyte().getAnalyteName();
                    if (valueChanged) {
                        diffBuilder.field(analyteName, beforeDisplay, afterDisplay);
                    }
                    if (commentChanged) {
                        diffBuilder.field(
                                analyteName + " (Notes)",
                                prevNote.isEmpty() ? null : prevNote,
                                nextNote.isEmpty() ? null : nextNote
                        );
                    }
                }
            } else {
                TestAnalyte analyte = testAnalyteRepository.findById(item.getAnalyteId())
                        .orElseThrow(() -> new IllegalArgumentException("Analyte not found: " + item.getAnalyteId()));
                Specimen specimen = item.getSpecimenId() != null
                        ? specimenRepository.findById(item.getSpecimenId()).orElse(null)
                        : null;

                Observation obs = Observation.builder()
                        .serviceRequest(sr)
                        .patient(sr.getPatient())
                        .analyte(analyte)
                        .specimen(specimen)
                        .performer(performer)
                        .status("preliminary")
                        .valueNumeric(item.getValueNumeric())
                        .valueString(item.getValueString())
                        .valueCode(item.getValueCode())
                        .valueCodeSystem(item.getValueCodeSystem())
                        .comments(item.getComments())
                        .effectiveDateTime(item.getEffectiveDateTime() != null ? item.getEffectiveDateTime() : OffsetDateTime.now())
                        .issuedDateTime(OffsetDateTime.now())
                        .localObservationSystem("LIMS")
                        .localObservationValue(UUID.randomUUID().toString())
                        .unit(analyte.getUnit())
                        .build();

                applyReferenceRangeInterpretation(obs);
                applyCriticalThresholds(obs);
                applyClinicalInterpretationComment(obs);

                Observation saved = observationRepository.save(obs);
                savedList.add(saved);
                enteredCount++;
                String afterDisplay = formatObservationDisplayValue(saved.getValueNumeric(), saved.getValueString(), saved.getValueCode(), saved.getUnit());
                diffBuilder.field(analyte.getAnalyteName(), null, afterDisplay);
                if (saved.getComments() != null && !saved.getComments().isBlank()) {
                    diffBuilder.field(analyte.getAnalyteName() + " (Notes)", null, saved.getComments().trim());
                }
            }
        }

        int totalChanged = enteredCount + updatedCount;
        if (totalChanged > 0) {
            String actionCode = (updatedCount > 0 && enteredCount == 0) ? "RESULTS_UPDATED" : "RESULTS_SAVED";
            String severity = updatedCount > 0 ? "SENSITIVE" : "INFO";
            activityAuditService.log(AuditEventRequest.builder()
                    .organizationId(sr.getPatient().getOrganization().getId())
                    .module("CLINICAL")
                    .actionCode(actionCode)
                    .summary("Saved " + totalChanged + " result(s) on order " + sr.getLocalOrderValue()
                            + " (" + enteredCount + " entered, " + updatedCount + " updated)")
                    .severity(severity)
                    .entityType("ServiceRequest")
                    .entityId(String.valueOf(sr.getId()))
                    .entityDisplay(sr.getLocalOrderValue())
                    .parentEntityType("Patient")
                    .parentEntityId(String.valueOf(sr.getPatient().getId()))
                    .changes(diffBuilder.build())
                    .build());
        }

        return savedList.stream().map(this::mapToResponse).collect(Collectors.toList());
    }

    private String formatObservationDisplayValue(java.math.BigDecimal numeric, String strVal, String codeVal, Unit unit) {
        String base = numeric != null
                ? numeric.stripTrailingZeros().toPlainString()
                : (strVal != null && !strVal.isBlank() ? strVal : (codeVal != null ? codeVal : ""));
        if (base.isBlank()) return "—";
        String unitName = unit != null ? unit.getName() : null;
        return (unitName != null && !unitName.isBlank()) ? base + " " + unitName : base;
    }

    @Transactional
    public List<ObservationResponse> sendForVerification(List<Integer> observationIds, Integer technicianId) {
        log.info("Sending observations for verification: {}", observationIds);

        List<Observation> observations = observationRepository.findAllById(observationIds);
        for (Observation obs : observations) {
            // If already pending-verification or final, skip instead of error
            if ("pending-verification".equalsIgnoreCase(obs.getStatus()) || "final".equalsIgnoreCase(obs.getStatus())) {
                continue;
            }
            obs.setStatus("pending-verification");
        }

        List<Observation> saved = observationRepository.saveAll(observations);

        saved.stream()
                .collect(Collectors.groupingBy(Observation::getServiceRequest))
                .forEach((sr, srObs) -> activityAuditService.log(AuditEventRequest.builder()
                        .organizationId(sr.getPatient().getOrganization().getId())
                        .module("CLINICAL")
                        .actionCode("RESULTS_SENT_FOR_VERIFICATION")
                        .summary("Sent " + srObs.size() + " result(s) for verification on order " + sr.getLocalOrderValue())
                        .severity("INFO")
                        .entityType("ServiceRequest")
                        .entityId(String.valueOf(sr.getId()))
                        .entityDisplay(sr.getLocalOrderValue())
                        .parentEntityType("Patient")
                        .parentEntityId(String.valueOf(sr.getPatient().getId()))
                        .metadata(Map.of("observationCount", srObs.size()))
                        .build()));

        // Promote encounter to PENDING_VERIFICATION if it's currently IN_PROGRESS or ARRIVED
        observations.stream()
                .map(o -> o.getServiceRequest().getEncounter())
                .filter(java.util.Objects::nonNull)
                .distinct()
                .forEach(e -> {
                    String status = e.getStatus();
                    if ("in-progress".equalsIgnoreCase(status) || "arrived".equalsIgnoreCase(status)) {
                        e.setStatus(EncounterStatus.PENDING_VERIFICATION.getCode());
                        encounterRepository.save(e);
                        log.info("Encounter {} promoted to PENDING_VERIFICATION as observations were sent.", e.getId());
                    }
                });

        return saved.stream().map(this::mapToResponse).collect(Collectors.toList());
    }

    @Transactional
    public List<ObservationResponse> approveObservations(List<Integer> observationIds, Integer pathologistId) {
        log.info("Approving observations: {}", observationIds);

        List<Observation> observations = observationRepository.findAllById(observationIds);
        if (observations.isEmpty()) return new ArrayList<>();

        Practitioner pathologist = practitionerRepository.findById(pathologistId)
                .orElseThrow(() -> new IllegalArgumentException("Pathologist not found"));

        for (Observation obs : observations) {
            obs.setStatus("final");
            obs.setIssuedDateTime(OffsetDateTime.now());
            obs.setPerformer(pathologist); // Record the approving pathologist
        }

        List<Observation> saved = observationRepository.saveAll(observations);

        saved.stream()
                .collect(Collectors.groupingBy(Observation::getServiceRequest))
                .forEach((sr, srObs) -> activityAuditService.log(AuditEventRequest.builder()
                        .organizationId(sr.getPatient().getOrganization().getId())
                        .module("REPORT")
                        .actionCode("REPORT_VERIFIED")
                        .summary("Verified " + srObs.size() + " result(s) on order " + sr.getLocalOrderValue())
                        .severity("SENSITIVE")
                        .entityType("ServiceRequest")
                        .entityId(String.valueOf(sr.getId()))
                        .entityDisplay(sr.getLocalOrderValue())
                        .parentEntityType("Patient")
                        .parentEntityId(String.valueOf(sr.getPatient().getId()))
                        .metadata(Map.of(
                                "observationCount", srObs.size(),
                                "pathologistId", pathologistId
                        ))
                        .build()));

        // Check if all observations for the associated encounters are finalized
        observations.stream()
                .map(o -> o.getServiceRequest().getEncounter())
                .filter(java.util.Objects::nonNull)
                .distinct()
                .forEach(e -> promoteEncounterIfAllObservationsFinal(e, pathologist));

        return saved.stream().map(this::mapToResponse).collect(Collectors.toList());
    }

    private void promoteEncounterIfAllObservationsFinal(Encounter encounter, Practitioner approver) {
        List<ServiceRequest> srs = serviceRequestRepository.findByEncounter(encounter);
        if (srs.isEmpty()) {
            return;
        }

        boolean allRequestsReady = true;
        for (ServiceRequest sr : srs) {
            List<Observation> srObs = observationRepository.findByServiceRequestId(sr.getId());
            if (srObs.isEmpty()) {
                log.info("Encounter {} cannot be promoted to APPROVED: Service Request {} has no observations.", encounter.getId(), sr.getLocalOrderValue());
                allRequestsReady = false;
                break;
            }
            boolean srFinal = srObs.stream().allMatch(o -> "final".equalsIgnoreCase(o.getStatus()));
            if (!srFinal) {
                log.info("Encounter {} cannot be promoted to APPROVED: Service Request {} has non-final observations.", encounter.getId(), sr.getLocalOrderValue());
                allRequestsReady = false;
                break;
            }
        }

        if (allRequestsReady) {
            log.info("All observations final for encounter {}. Promoting to APPROVED.", encounter.getId());
            encounter.setStatus(EncounterStatus.APPROVED.getCode());
            encounter.setApprovingPractitioner(approver);
            encounterRepository.save(encounter);
        }
    }

    public Map<String, List<ObservationHistoryPointResponse>> getHistoricalObservationSeriesByServiceRequestId(Integer serviceRequestId, int limit) {
        ServiceRequest sr = serviceRequestRepository.findById(serviceRequestId)
                .orElseThrow(() -> new IllegalArgumentException("Service Request not found"));

        List<Observation> currentObs = observationRepository.findByServiceRequestId(serviceRequestId);
        List<Integer> analyteIds = currentObs.stream().map(o -> o.getAnalyte().getId()).distinct().collect(Collectors.toList());

        if (analyteIds.isEmpty()) return new HashMap<>();

        List<Observation> historical = observationRepository.findHistoricalByAnalyteIdsAndPatientAndOrganization(
                analyteIds,
                sr.getPatient().getId(),
                sr.getPatient().getOrganization().getId(),
                serviceRequestId
        );

        Map<String, List<ObservationHistoryPointResponse>> result = new HashMap<>();
        
        // Include current values if they are numeric
        for (Observation o : currentObs) {
            if (o.getValueNumeric() != null) {
                String key = o.getAnalyte().getId().toString();
                result.computeIfAbsent(key, k -> new ArrayList<>())
                      .add(new ObservationHistoryPointResponse(
                              o.getValueNumeric().doubleValue(),
                              o.getEffectiveDateTime().toString(),
                              o.getId()
                      ));
            }
        }

        // Group historical values
        for (Observation o : historical) {
            String key = o.getAnalyte().getId().toString();
            List<ObservationHistoryPointResponse> series = result.get(key);
            if (series != null && series.size() < limit) {
                series.add(new ObservationHistoryPointResponse(
                        o.getValueNumeric().doubleValue(),
                        o.getEffectiveDateTime().toString(),
                        o.getId()
                ));
            }
        }

        return result;
    }

    public List<ObservationResponse> getObservationsByServiceRequestId(Integer serviceRequestId) {
        // Use the method that eagerly loads reference ranges to avoid lazy loading issues
        return observationRepository.findByServiceRequestIdWithReferences(serviceRequestId).stream()
                .map(obs -> {
                    // Fallback: ensure reference ranges are populated for display if not already loaded
                    if (obs.getReferenceRange() == null && obs.getAnalyte() != null) {
                        List<ReferenceRange> ranges = referenceRangeRepository.findByAnalyteId(obs.getAnalyte().getId());
                        if (!ranges.isEmpty()) {
                            obs.setReferenceRange(referenceRangeMatcher != null ? referenceRangeMatcher.resolveBestMatch(ranges, obs.getPatient()) : ranges.get(0));
                        }
                    }
                    return mapToResponse(obs);
                })
                .collect(Collectors.toList());
    }

    public ObservationResponse getObservationById(Integer id) {
        Observation obs = observationRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Observation not found"));
        
        // Ensure reference ranges are populated for display
        if (obs.getReferenceRange() == null && obs.getAnalyte() != null) {
            List<ReferenceRange> ranges = referenceRangeRepository.findByAnalyteId(obs.getAnalyte().getId());
            if (!ranges.isEmpty()) {
                obs.setReferenceRange(referenceRangeMatcher != null ? referenceRangeMatcher.resolveBestMatch(ranges, obs.getPatient()) : ranges.get(0));
            }
        }
        
        return mapToResponse(obs);
    }

    private void applyCriticalThresholds(Observation obs) {
        if (obs == null || obs.getReferenceRange() == null) {
            return;
        }
        Double numVal = obs.getValueNumeric() != null ? obs.getValueNumeric().doubleValue() : null;
        if (numVal == null && obs.getValueString() != null && !obs.getValueString().isBlank()) {
            try {
                numVal = Double.parseDouble(obs.getValueString().trim());
            } catch (NumberFormatException ignored) {
            }
        }
        if (numVal == null) {
            return;
        }
        ReferenceRange range = obs.getReferenceRange();
        if (range.getCriticalLow() != null && numVal <= range.getCriticalLow().doubleValue()) {
            obs.setInterpretationCode("LL");
        } else if (range.getCriticalHigh() != null && numVal >= range.getCriticalHigh().doubleValue()) {
            obs.setInterpretationCode("HH");
        }
    }

    private void applyClinicalInterpretationComment(Observation obs) {
        if (clinicalInterpretationEvaluator == null || obs == null) {
            return;
        }
        if (obs.getComments() != null && !obs.getComments().isBlank()) {
            return;
        }
        Double numVal = obs.getValueNumeric() != null ? obs.getValueNumeric().doubleValue() : null;
        String textVal = (obs.getValueString() != null && !obs.getValueString().isBlank())
                ? obs.getValueString()
                : obs.getValueCode();
        if (numVal == null && textVal != null && !textVal.isBlank()) {
            try {
                numVal = Double.parseDouble(textVal.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        clinicalInterpretationEvaluator.evaluateAutoComment(obs, numVal, textVal)
                .ifPresent(obs::setComments);
    }

    private void applyReferenceRangeInterpretation(Observation obs) {
        List<ReferenceRange> ranges = referenceRangeRepository.findByAnalyteId(obs.getAnalyte().getId());
        if (ranges.isEmpty()) {
            return;
        }
        
        Integer orgId = (obs.getPatient() != null && obs.getPatient().getOrganization() != null)
                ? obs.getPatient().getOrganization().getId() : null;
        ReferenceRange primaryRange = referenceRangeMatcher != null
                ? referenceRangeMatcher.resolveBestMatch(ranges, obs.getPatient(), orgId, obs.getClinicalPhase())
                : ranges.get(0);
        obs.setReferenceRange(primaryRange);

        String rType = primaryRange.getRangeType();
        if (rType != null && !"NUMERIC_RANGE".equalsIgnoreCase(rType)) {
            String rawSample = obs.getValueNumeric() != null
                    ? obs.getValueNumeric().toPlainString()
                    : (obs.getValueString() != null && !obs.getValueString().isBlank() ? obs.getValueString() : obs.getValueCode());
            StandardizedRangeEvaluator.EvaluationResult eval = StandardizedRangeEvaluator.evaluate(primaryRange, rawSample);
            obs.setInterpretationCode(eval.flag());
            return;
        }
        
        // Try to obtain a numeric value
        Double val = null;
        if (obs.getValueNumeric() != null) {
            val = obs.getValueNumeric().doubleValue();
        } else {
            String strVal = obs.getValueString();
            if (strVal == null || strVal.isBlank()) {
                strVal = obs.getValueCode();
            }
            if (strVal != null && !strVal.isBlank()) {
                try {
                    val = Double.parseDouble(strVal.trim());
                } catch (NumberFormatException e) {
                    // Not numeric, handle as qualitative/titer below
                }
            }
        }
        
        // Titer matching check
        String strVal = obs.getValueString();
        if (strVal == null || strVal.isBlank()) {
            strVal = obs.getValueCode();
        }
        if (strVal != null && !strVal.isBlank()) {
            String cleanVal = strVal.trim();
            java.util.regex.Matcher patientTiterMatcher = java.util.regex.Pattern.compile("1\\s*:\\s*([0-9]+)").matcher(cleanVal);
            if (patientTiterMatcher.find()) {
                int patientDenominator = Integer.parseInt(patientTiterMatcher.group(1));
                String textRange = primaryRange.getTextRange();
                if (textRange != null && !textRange.isBlank()) {
                    java.util.regex.Matcher thresholdMatcher = java.util.regex.Pattern.compile("(?:Significant|Reactive|Abnormal)?\\s*(?:>=|≥|>=)\\s*1\\s*:\\s*([0-9]+)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(textRange);
                    if (thresholdMatcher.find()) {
                        int thresholdDenominator = Integer.parseInt(thresholdMatcher.group(1));
                        if (patientDenominator >= thresholdDenominator) {
                            obs.setInterpretationCode("H");
                        } else {
                            obs.setInterpretationCode("N");
                        }
                        return;
                    }
                }
            }
        }

        String textRange = primaryRange.getTextRange();
        if (textRange == null || textRange.isBlank()) {
            textRange = obs.getAnalyte().getBiologicalRefInterval();
        }
        
        Double dbLow = (primaryRange.getLowValue() != null) ? primaryRange.getLowValue().doubleValue() : null;
        Double dbHigh = (primaryRange.getHighValue() != null) ? primaryRange.getHighValue().doubleValue() : null;
        
        if (val != null) {
            // Demographic properties
            String gender = (obs.getPatient() != null) ? obs.getPatient().getGender() : null;
            int ageYears = -1;
            if (obs.getPatient() != null && obs.getPatient().getDateOfBirth() != null) {
                try {
                    ageYears = java.time.Period.between(obs.getPatient().getDateOfBirth(), java.time.LocalDate.now()).getYears();
                } catch (Exception e) {
                    // Ignore
                }
            }

            if (textRange != null && !textRange.isBlank()) {
                // Split parts by |, ;, or newlines, or commas
                String[] splitParts = textRange.split("[|;\\n,]");
                List<String> parts = new ArrayList<>();
                for (String part : splitParts) {
                    if (!part.isBlank()) {
                        parts.add(part.trim());
                    }
                }

                // Demographic filtering
                List<String> filteredParts = new ArrayList<>();
                boolean hasSpecificParts = false;
                for (String part : parts) {
                    boolean genderMatch = ClinicalRangeEvaluator.matchesGenderText(part, gender);
                    boolean ageMatch = ClinicalRangeEvaluator.matchesAgeYears(part, ageYears);
                    
                    String partLower = part.toLowerCase();
                    boolean isSpecific = partLower.matches(".*\\b(male|males|men|man|female|females|women|woman|yr|year|age)\\b.*");
                    if (isSpecific) {
                        hasSpecificParts = true;
                    }
                    if (genderMatch && ageMatch) {
                        filteredParts.add(part);
                    }
                }

                if (filteredParts.isEmpty() && hasSpecificParts) {
                    // fallback to all parts if no match
                    filteredParts = parts;
                } else if (!filteredParts.isEmpty()) {
                    parts = filteredParts;
                }

                // Extract condition-label pairs
                class ConditionLabel {
                    String conditionText;
                    String label;
                    ConditionLabel(String c, String l) {
                        this.conditionText = c;
                        this.label = l;
                    }
                }
                List<ConditionLabel> condLabels = new ArrayList<>();
                for (String part : parts) {
                    int colonIdx = part.indexOf(':');
                    if (colonIdx != -1) {
                        String left = part.substring(0, colonIdx).trim();
                        String right = part.substring(colonIdx + 1).trim();
                        
                        boolean leftHasNumericOrOp = left.matches(".*(?:<|>|≤|≥|=|\\bto\\b|[0-9]).*");
                        boolean rightHasNumericOrOp = right.matches(".*(?:<|>|≤|≥|=|\\bto\\b|[0-9]).*");
                        
                        if (leftHasNumericOrOp && !rightHasNumericOrOp) {
                            condLabels.add(new ConditionLabel(left, right));
                        } else if (rightHasNumericOrOp && !leftHasNumericOrOp) {
                            condLabels.add(new ConditionLabel(right, left));
                        } else {
                            condLabels.add(new ConditionLabel(right, left));
                        }
                    } else {
                        java.util.regex.Matcher mRange = java.util.regex.Pattern.compile("([0-9.]+)\\s*(?:-|–|—|to)\\s*([0-9.]+)").matcher(part);
                        java.util.regex.Matcher mLimit = java.util.regex.Pattern.compile("(?:<|>|≤|≥|<=|>=)\\s*([0-9.]+)").matcher(part);
                        
                        if (mRange.find()) {
                            String cond = mRange.group();
                            String label = part.replace(cond, "").replaceAll("[^a-zA-Z\\s]", "").trim();
                            condLabels.add(new ConditionLabel(cond, label));
                        } else if (mLimit.find()) {
                            String cond = mLimit.group();
                            String label = part.replace(cond, "").replaceAll("[^a-zA-Z\\s]", "").trim();
                            condLabels.add(new ConditionLabel(cond, label));
                        } else {
                            condLabels.add(new ConditionLabel("", part));
                        }
                    }
                }

                // Evaluate conditions
                Double minLow = null;
                Double maxHigh = null;
                boolean matchedAny = false;
                String matchedCode = null;

                for (ConditionLabel cl : condLabels) {
                    String cond = cl.conditionText.trim();
                    String label = cl.label.trim();
                    String code = ClinicalRangeEvaluator.mapLabelToInterpretationCode(label);
                    
                    Double lowLimit = null;
                    Double highLimit = null;
                    boolean matchesVal = false;
                    
                    java.util.regex.Matcher mRange = java.util.regex.Pattern.compile("([0-9.]+)\\s*(?:-|–|—|to)\\s*([0-9.]+)").matcher(cond);
                    if (mRange.find()) {
                        lowLimit = Double.parseDouble(mRange.group(1));
                        highLimit = Double.parseDouble(mRange.group(2));
                        if (val >= lowLimit && val <= highLimit) {
                            matchesVal = true;
                        }
                    } else {
                        java.util.regex.Matcher mLess = java.util.regex.Pattern.compile("(?:<|≤|<=)\\s*([0-9.]+)").matcher(cond);
                        if (mLess.find()) {
                            highLimit = Double.parseDouble(mLess.group(1));
                            if (cond.contains("<") && !cond.contains("<=")) {
                                if (val < highLimit) matchesVal = true;
                            } else {
                                if (val <= highLimit) matchesVal = true;
                            }
                        } else {
                            java.util.regex.Matcher mGreater = java.util.regex.Pattern.compile("(?:>|≥|>=)\\s*([0-9.]+)").matcher(cond);
                            if (mGreater.find()) {
                                lowLimit = Double.parseDouble(mGreater.group(1));
                                if (cond.contains(">") && !cond.contains(">=")) {
                                    if (val > lowLimit) matchesVal = true;
                                } else {
                                    if (val >= lowLimit) matchesVal = true;
                                }
                            } else {
                                java.util.regex.Matcher mUpTo = java.util.regex.Pattern.compile("up\\s+to\\s+([0-9.]+)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(cond);
                                if (mUpTo.find()) {
                                    highLimit = Double.parseDouble(mUpTo.group(1));
                                    if (val <= highLimit) matchesVal = true;
                                }
                            }
                        }
                    }
                    
                    if ("N".equals(code)) {
                        if (lowLimit != null) {
                            if (minLow == null || lowLimit < minLow) {
                                minLow = lowLimit;
                            }
                        }
                        if (highLimit != null) {
                            if (maxHigh == null || highLimit > maxHigh) {
                                maxHigh = highLimit;
                            }
                        }
                    }
                    
                    if (matchesVal) {
                        matchedAny = true;
                        if (matchedCode == null || "N".equals(matchedCode)) {
                            matchedCode = code;
                        }
                    }
                }

                if (matchedAny) {
                    obs.setInterpretationCode(matchedCode);
                    return;
                }

                if (minLow != null && val < minLow) {
                    obs.setInterpretationCode("L");
                    return;
                }
                if (maxHigh != null && val > maxHigh) {
                    obs.setInterpretationCode("H");
                    return;
                }
            }
            
            // Fallback to database bounds
            if (dbLow != null || dbHigh != null) {
                if (dbLow != null && val < dbLow) {
                    obs.setInterpretationCode("L");
                } else if (dbHigh != null && val > dbHigh) {
                    obs.setInterpretationCode("H");
                } else {
                    obs.setInterpretationCode("N");
                }
                return;
            }
        }
        
        // Handle qualitative/text string interpretation
        if (strVal != null && !strVal.isBlank()) {
            String cleanVal = strVal.trim().toLowerCase();
            
            if (cleanVal.equals("negative") || cleanVal.equals("absent") || cleanVal.equals("non-reactive") || 
                cleanVal.equals("non reactive") || cleanVal.equals("normal") || cleanVal.equals("nil") ||
                cleanVal.contains("not detected") || cleanVal.equals("undetected") || cleanVal.equals("clear") ||
                cleanVal.equals("healthy")) {
                obs.setInterpretationCode("N");
            } else if (cleanVal.equals("positive") || cleanVal.equals("reactive") || cleanVal.equals("present") || 
                       cleanVal.equals("abnormal") || cleanVal.contains("reactive") || cleanVal.contains("detected") ||
                       cleanVal.equals("1+") || cleanVal.equals("2+") || cleanVal.equals("3+") || cleanVal.equals("4+")) {
                obs.setInterpretationCode("H");
            } else {
                if (obs.getInterpretationCode() == null) {
                    obs.setInterpretationCode("N");
                }
            }
        } else {
            if (obs.getInterpretationCode() == null) {
                obs.setInterpretationCode("N");
            }
        }
    }

    private ObservationResponse mapToResponse(Observation obs) {
        ObservationResponse resp = new ObservationResponse();
        if (obs.getId() != null) {
            resp.setId(obs.getId().toString());
        }
        if (obs.getServiceRequest() != null && obs.getServiceRequest().getId() != null) {
            resp.setServiceRequestId(obs.getServiceRequest().getId().toString());
        }
        if (obs.getSpecimen() != null && obs.getSpecimen().getId() != null) {
            resp.setSpecimenId(obs.getSpecimen().getId().toString());
        }
        if (obs.getAnalyte() != null && obs.getAnalyte().getId() != null) {
            resp.setAnalyteId(obs.getAnalyte().getId().toString());
        }
        resp.setAnalyteName(obs.getAnalyte().getAnalyteName());
        resp.setTestName(obs.getAnalyte().getParentTest().getTestName());
        resp.setValueNumeric(obs.getValueNumeric());
        resp.setValueString(obs.getValueString());
        if (obs.getUnit() != null) {
            resp.setUnit(obs.getUnit().getName());
        }
        if (obs.getReferenceRange() != null) {
            resp.setReferenceRange(obs.getReferenceRange().getTextRange());
        }
        resp.setInterpretation(obs.getInterpretationCode());
        resp.setComments(obs.getComments());
        resp.setEffectiveDateTime(obs.getEffectiveDateTime());
        return resp;
    }
}
