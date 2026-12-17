package com.halo.lims.service;

import com.halo.lims.dto.test.RangeTierDto;
import com.halo.lims.dto.test.ReferenceRangeCreateRequest;
import com.halo.lims.dto.test.ReferenceRangeResponse;
import com.halo.lims.dto.test.ReferenceRangeSimulateRequest;
import com.halo.lims.dto.test.ReferenceRangeSimulateResponse;
import com.halo.lims.dto.test.ReferenceRangeUpdateRequest;
import com.halo.lims.model.Organization;
import com.halo.lims.model.OrganizationAnalyteInterpretationRule;
import com.halo.lims.model.Patient;
import com.halo.lims.model.ReferenceRange;
import com.halo.lims.model.TestAnalyte;
import com.halo.lims.model.TestInterpretationRule;
import com.halo.lims.repository.OrganizationAnalyteInterpretationRuleRepository;
import com.halo.lims.repository.OrganizationRepository;
import com.halo.lims.repository.ReferenceRangeRepository;
import com.halo.lims.repository.TestAnalyteRepository;
import com.halo.lims.repository.TestInterpretationRuleRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class ReferenceRangeService {

    private final ReferenceRangeRepository referenceRangeRepository;
    private final TestAnalyteRepository testAnalyteRepository;
    @Autowired(required = false)
    private OrganizationAnalyteInterpretationRuleRepository orgRuleRepository;
    @Autowired(required = false)
    private TestInterpretationRuleRepository globalRuleRepository;
    @Autowired(required = false)
    private OrganizationRepository organizationRepository;
    @Autowired(required = false)
    private ReferenceRangeMatcher referenceRangeMatcher;

    public ReferenceRangeService(ReferenceRangeRepository referenceRangeRepository, TestAnalyteRepository testAnalyteRepository) {
        this.referenceRangeRepository = referenceRangeRepository;
        this.testAnalyteRepository = testAnalyteRepository;
    }

    @Transactional
    public ReferenceRangeResponse createReferenceRange(ReferenceRangeCreateRequest request) {
        TestAnalyte analyte = testAnalyteRepository.findById(request.getAnalyteId())
                .orElseThrow(() -> new RuntimeException("Test Analyte not found with ID: " + request.getAnalyteId()));

        String rangeType = (request.getRangeType() != null && !request.getRangeType().isBlank())
                ? request.getRangeType().trim().toUpperCase(Locale.ENGLISH)
                : "NUMERIC_RANGE";

        ReferenceRange referenceRange = ReferenceRange.builder()
                .analyte(analyte)
                .organizationId(request.getOrganizationId())
                .rangeType(rangeType)
                .conditionLabel(request.getConditionLabel())
                .tiersJson(StandardizedRangeEvaluator.serializeTiers(request.getTiers()))
                .titerThreshold(request.getTiterThreshold())
                .expectedText(request.getExpectedText())
                .gender(request.getGender())
                .minAgeYears(request.getMinAgeYears())
                .maxAgeYears(request.getMaxAgeYears())
                .minAgeDays(request.getMinAgeDays())
                .maxAgeDays(request.getMaxAgeDays())
                .lowValue(request.getLowValue())
                .highValue(request.getHighValue())
                .criticalLow(request.getCriticalLow())
                .criticalHigh(request.getCriticalHigh())
                .textRange(buildTextRangeIfBlank(request.getTextRange(), rangeType, request.getLowValue(),
                        request.getHighValue(), request.getTiers(), request.getTiterThreshold(), request.getExpectedText()))
                .interpretationCode(request.getInterpretationCode())
                .build();

        applyNormalBoundsFromTiers(referenceRange, request.getTiers());
        ReferenceRange savedRange = referenceRangeRepository.save(referenceRange);
        syncMultiTierRules(savedRange, request.getTiers());
        return mapToReferenceRangeResponse(savedRange);
    }

    @Transactional
    public ReferenceRangeResponse updateReferenceRange(Integer id, ReferenceRangeUpdateRequest request) {
        ReferenceRange referenceRange = referenceRangeRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Reference Range not found with ID: " + id));

        if (request.getOrganizationId() != null) referenceRange.setOrganizationId(request.getOrganizationId());
        if (request.getRangeType() != null && !request.getRangeType().isBlank()) {
            referenceRange.setRangeType(request.getRangeType().trim().toUpperCase(Locale.ENGLISH));
        }
        if (request.getConditionLabel() != null) referenceRange.setConditionLabel(request.getConditionLabel());
        if (request.getTiers() != null) {
            referenceRange.setTiersJson(StandardizedRangeEvaluator.serializeTiers(request.getTiers()));
        }
        if (request.getTiterThreshold() != null) referenceRange.setTiterThreshold(request.getTiterThreshold());
        if (request.getExpectedText() != null) referenceRange.setExpectedText(request.getExpectedText());
        if (request.getGender() != null) referenceRange.setGender(request.getGender());
        if (request.getMinAgeYears() != null) referenceRange.setMinAgeYears(request.getMinAgeYears());
        if (request.getMaxAgeYears() != null) referenceRange.setMaxAgeYears(request.getMaxAgeYears());
        if (request.getMinAgeDays() != null) referenceRange.setMinAgeDays(request.getMinAgeDays());
        if (request.getMaxAgeDays() != null) referenceRange.setMaxAgeDays(request.getMaxAgeDays());
        if (request.getLowValue() != null) referenceRange.setLowValue(request.getLowValue());
        if (request.getHighValue() != null) referenceRange.setHighValue(request.getHighValue());
        if (request.getCriticalLow() != null) referenceRange.setCriticalLow(request.getCriticalLow());
        if (request.getCriticalHigh() != null) referenceRange.setCriticalHigh(request.getCriticalHigh());
        if (request.getTextRange() != null) referenceRange.setTextRange(request.getTextRange());
        if (request.getInterpretationCode() != null) referenceRange.setInterpretationCode(request.getInterpretationCode());

        List<RangeTierDto> effectiveTiers = request.getTiers() != null
                ? request.getTiers()
                : StandardizedRangeEvaluator.parseTiers(referenceRange.getTiersJson());
        applyNormalBoundsFromTiers(referenceRange, effectiveTiers);
        if (referenceRange.getTextRange() == null || referenceRange.getTextRange().isBlank()) {
            referenceRange.setTextRange(buildTextRangeIfBlank(null, referenceRange.getRangeType(),
                    referenceRange.getLowValue(), referenceRange.getHighValue(), effectiveTiers,
                    referenceRange.getTiterThreshold(), referenceRange.getExpectedText()));
        }

        ReferenceRange updatedRange = referenceRangeRepository.save(referenceRange);
        syncMultiTierRules(updatedRange, effectiveTiers);
        return mapToReferenceRangeResponse(updatedRange);
    }

    @Transactional(readOnly = true)
    public ReferenceRangeResponse getReferenceRangeById(Integer id) {
        ReferenceRange referenceRange = referenceRangeRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Reference Range not found with ID: " + id));
        return mapToReferenceRangeResponse(referenceRange);
    }

    @Transactional(readOnly = true)
    public List<ReferenceRangeResponse> getReferenceRangesByAnalyte(Integer analyteId) {
        return getReferenceRangesByAnalyte(analyteId, null);
    }

    @Transactional(readOnly = true)
    public List<ReferenceRangeResponse> getReferenceRangesByAnalyte(Integer analyteId, Integer organizationId) {
        testAnalyteRepository.findById(analyteId)
                .orElseThrow(() -> new RuntimeException("Test Analyte not found with ID: " + analyteId));
        List<ReferenceRange> all = referenceRangeRepository.findByAnalyteId(analyteId);
        if (organizationId != null) {
            List<ReferenceRange> orgSpecific = all.stream()
                    .filter(r -> organizationId.equals(r.getOrganizationId()))
                    .toList();
            if (!orgSpecific.isEmpty()) {
                return orgSpecific.stream().map(this::mapToReferenceRangeResponse).collect(Collectors.toList());
            }
        }
        return all.stream()
                .filter(r -> r.getOrganizationId() == null)
                .map(this::mapToReferenceRangeResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public ReferenceRangeSimulateResponse simulate(ReferenceRangeSimulateRequest req) {
        StandardizedRangeEvaluator.EvaluationResult eval;
        String matchedText = req.getTextRange();

        if (req.getRangeType() != null && !req.getRangeType().isBlank()) {
            eval = StandardizedRangeEvaluator.evaluate(
                    req.getRangeType(), req.getLowValue(), req.getHighValue(),
                    req.getCriticalLow(), req.getCriticalHigh(), req.getTiers(),
                    req.getTiterThreshold(), req.getExpectedText(), req.getSampleValue());
            if (matchedText == null || matchedText.isBlank()) {
                matchedText = buildTextRangeIfBlank(null, req.getRangeType(), req.getLowValue(), req.getHighValue(),
                        req.getTiers(), req.getTiterThreshold(), req.getExpectedText());
            }
        } else if (req.getAnalyteId() != null) {
            List<ReferenceRange> ranges = referenceRangeRepository.findByAnalyteId(req.getAnalyteId());
            Patient virtualPatient = new Patient();
            virtualPatient.setGender(req.getGender());
            if (req.getAgeYears() != null) {
                virtualPatient.setDateOfBirth(LocalDate.now().minusYears(req.getAgeYears()));
            }
            ReferenceRange matched = referenceRangeMatcher != null
                    ? referenceRangeMatcher.resolveBestMatch(ranges, virtualPatient, req.getOrganizationId(), req.getClinicalPhase())
                    : (ranges.isEmpty() ? null : ranges.get(0));
            if (matched == null) {
                return new ReferenceRangeSimulateResponse("N", "No Range", false, "", 50, null, null, null);
            }
            eval = StandardizedRangeEvaluator.evaluate(matched, req.getSampleValue());
            matchedText = matched.getTextRange();
        } else {
            return new ReferenceRangeSimulateResponse("N", "Normal", false, "", 50, null, null, null);
        }

        int scalePct = computeScalePercent(eval.scaleLow(), eval.scaleHigh(), req.getSampleValue());
        RangeTierDto tier = eval.matchedTier();
        return new ReferenceRangeSimulateResponse(
                eval.flag(),
                eval.categoryLabel(),
                eval.abnormal(),
                matchedText != null ? matchedText : "",
                scalePct,
                tier != null ? tier.getAutoComment() : null,
                tier != null ? tier.getClinicalContext() : null,
                tier != null ? tier.getReflexActionText() : null
        );
    }

    @Transactional(readOnly = true)
    public List<ReferenceRangeResponse> getAllReferenceRanges() {
        return referenceRangeRepository.findAll().stream()
                .map(this::mapToReferenceRangeResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public void deleteReferenceRange(Integer id) {
        if (!referenceRangeRepository.existsById(id)) {
            throw new RuntimeException("Reference Range not found with ID: " + id);
        }
        referenceRangeRepository.deleteById(id);
    }

    private ReferenceRangeResponse mapToReferenceRangeResponse(ReferenceRange referenceRange) {
        ReferenceRangeResponse response = new ReferenceRangeResponse();
        response.setId(referenceRange.getId());
        response.setAnalyteId(referenceRange.getAnalyte().getId());
        response.setAnalyteCode(referenceRange.getAnalyte().getAnalyteCode());
        response.setAnalyteName(referenceRange.getAnalyte().getAnalyteName());
        response.setOrganizationId(referenceRange.getOrganizationId());
        response.setRangeSource(referenceRange.getOrganizationId() != null ? "Organization" : "Global");
        response.setRangeType(referenceRange.getRangeType() != null ? referenceRange.getRangeType() : "NUMERIC_RANGE");
        response.setConditionLabel(referenceRange.getConditionLabel());
        response.setTiers(StandardizedRangeEvaluator.parseTiers(referenceRange.getTiersJson()));
        response.setTiterThreshold(referenceRange.getTiterThreshold());
        response.setExpectedText(referenceRange.getExpectedText());
        response.setGender(referenceRange.getGender());
        response.setMinAgeYears(referenceRange.getMinAgeYears());
        response.setMaxAgeYears(referenceRange.getMaxAgeYears());
        response.setMinAgeDays(referenceRange.getMinAgeDays());
        response.setMaxAgeDays(referenceRange.getMaxAgeDays());
        response.setLowValue(referenceRange.getLowValue());
        response.setHighValue(referenceRange.getHighValue());
        response.setCriticalLow(referenceRange.getCriticalLow());
        response.setCriticalHigh(referenceRange.getCriticalHigh());
        response.setTextRange(referenceRange.getTextRange());
        response.setInterpretationCode(referenceRange.getInterpretationCode());
        response.setCreatedAt(referenceRange.getCreatedAt());
        response.setUpdatedAt(referenceRange.getUpdatedAt());
        return response;
    }

    private void applyNormalBoundsFromTiers(ReferenceRange rr, List<RangeTierDto> tiers) {
        if (tiers == null || tiers.isEmpty()) return;
        if (rr.getLowValue() != null || rr.getHighValue() != null) return;
        for (RangeTierDto t : tiers) {
            if ("N".equalsIgnoreCase(t.getFlag())) {
                if (t.getMin() != null) rr.setLowValue(t.getMin());
                else if ("LT".equalsIgnoreCase(t.getOperator()) || "LTE".equalsIgnoreCase(t.getOperator())) {
                    rr.setLowValue(BigDecimal.ZERO);
                }
                if (t.getMax() != null) rr.setHighValue(t.getMax());
                break;
            }
        }
    }

    private String buildTextRangeIfBlank(String explicit, String rangeType, BigDecimal low, BigDecimal high,
                                         List<RangeTierDto> tiers, Integer titerThreshold, String expectedText) {
        if (explicit != null && !explicit.isBlank()) return explicit;
        String type = rangeType != null ? rangeType.toUpperCase(Locale.ENGLISH) : "NUMERIC_RANGE";
        return switch (type) {
            case "MULTI_TIER" -> (tiers == null || tiers.isEmpty()) ? "" : tiers.stream()
                    .map(t -> (t.getLabel() != null ? t.getLabel() + ": " : "") + formatTierCond(t))
                    .collect(Collectors.joining(" | "));
            case "TITER" -> titerThreshold != null ? "Significant: ≥1:" + titerThreshold : "";
            case "QUALITATIVE" -> expectedText != null ? expectedText : "";
            case "SEMI_QUANTITATIVE" -> expectedText != null ? "Normal: ≤ " + expectedText : "Negative";
            case "THRESHOLD" -> {
                if (low != null && high == null) yield "> " + low.stripTrailingZeros().toPlainString();
                if (high != null && (low == null || low.compareTo(BigDecimal.ZERO) == 0))
                    yield "< " + high.stripTrailingZeros().toPlainString();
                yield formatMinMax(low, high);
            }
            default -> formatMinMax(low, high);
        };
    }

    private String formatMinMax(BigDecimal low, BigDecimal high) {
        if (low != null && high != null) {
            return low.stripTrailingZeros().toPlainString() + " – " + high.stripTrailingZeros().toPlainString();
        }
        if (low != null) return "≥ " + low.stripTrailingZeros().toPlainString();
        if (high != null) return "≤ " + high.stripTrailingZeros().toPlainString();
        return "";
    }

    private String formatTierCond(RangeTierDto t) {
        String op = t.getOperator() != null ? t.getOperator().toUpperCase(Locale.ENGLISH) : "BETWEEN";
        String minS = t.getMin() != null ? t.getMin().stripTrailingZeros().toPlainString() : "";
        String maxS = t.getMax() != null ? t.getMax().stripTrailingZeros().toPlainString() : "";
        return switch (op) {
            case "LT" -> "<" + maxS;
            case "LTE" -> "≤" + maxS;
            case "GT" -> ">" + minS;
            case "GTE" -> "≥" + minS;
            case "EQ" -> "=" + minS;
            default -> minS + "–" + maxS;
        };
    }

    private void syncMultiTierRules(ReferenceRange rr, List<RangeTierDto> tiers) {
        if (!"MULTI_TIER".equalsIgnoreCase(rr.getRangeType()) || tiers == null || tiers.isEmpty()) return;
        TestAnalyte analyte = rr.getAnalyte();
        if (analyte == null) return;

        for (RangeTierDto t : tiers) {
            boolean hasNarrative = (t.getAutoComment() != null && !t.getAutoComment().isBlank())
                    || (t.getClinicalContext() != null && !t.getClinicalContext().isBlank())
                    || (t.getReflexActionText() != null && !t.getReflexActionText().isBlank());
            if (!hasNarrative || "N".equalsIgnoreCase(t.getFlag())) continue;

            String spel = buildSpelForTier(t);
            if (spel == null) continue;

            if (rr.getOrganizationId() != null && orgRuleRepository != null && organizationRepository != null) {
                Organization org = organizationRepository.findById(rr.getOrganizationId()).orElse(null);
                if (org == null) continue;
                List<OrganizationAnalyteInterpretationRule> existing =
                        orgRuleRepository.findByAnalyteIdAndOrganizationId(analyte.getId(), org.getId());
                OrganizationAnalyteInterpretationRule rule = existing.stream()
                        .filter(r -> Objects.equals(r.getConditionExpression(), spel))
                        .findFirst()
                        .orElseGet(() -> OrganizationAnalyteInterpretationRule.builder()
                                .organization(org).analyte(analyte).conditionExpression(spel).build());
                rule.setClassification(t.getLabel());
                rule.setAutoComment(t.getAutoComment());
                rule.setClinicalContext(t.getClinicalContext());
                rule.setReflexActionText(t.getReflexActionText());
                rule.setPriority(t.getPriority() != null ? t.getPriority() : "Priority");
                orgRuleRepository.save(rule);
            } else if (rr.getOrganizationId() == null && globalRuleRepository != null) {
                String cleanLabel = (t.getLabel() != null ? t.getLabel() : "TIER")
                        .toUpperCase(Locale.ENGLISH).replaceAll("[^A-Z0-9]+", "_");
                String ruleId = ("TIER_" + analyte.getAnalyteCode() + "_" + cleanLabel);
                if (ruleId.length() > 95) ruleId = ruleId.substring(0, 95);
                final String finalRuleId = ruleId;
                TestInterpretationRule rule = globalRuleRepository.findByRuleId(finalRuleId)
                        .orElseGet(() -> TestInterpretationRule.builder()
                                .ruleId(finalRuleId).analyte(analyte).conditionExpression(spel).build());
                rule.setConditionExpression(spel);
                rule.setClassification(t.getLabel());
                rule.setAutoComment(t.getAutoComment());
                rule.setClinicalContext(t.getClinicalContext());
                rule.setReflexActionText(t.getReflexActionText());
                rule.setPriority(t.getPriority() != null ? t.getPriority() : "Priority");
                globalRuleRepository.save(rule);
            }
        }
    }

    private String buildSpelForTier(RangeTierDto t) {
        String op = t.getOperator() != null ? t.getOperator().toUpperCase(Locale.ENGLISH) : "BETWEEN";
        return switch (op) {
            case "LT" -> t.getMax() != null ? "#val != null && #val < " + t.getMax() : null;
            case "LTE" -> t.getMax() != null ? "#val != null && #val <= " + t.getMax() : null;
            case "GT" -> t.getMin() != null ? "#val != null && #val > " + t.getMin() : null;
            case "GTE" -> t.getMin() != null ? "#val != null && #val >= " + t.getMin() : null;
            case "EQ" -> t.getMin() != null ? "#val != null && #val == " + t.getMin() : null;
            default -> (t.getMin() != null && t.getMax() != null)
                    ? "#val != null && #val >= " + t.getMin() + " && #val <= " + t.getMax()
                    : null;
        };
    }

    private int computeScalePercent(BigDecimal low, BigDecimal high, String sampleValue) {
        if (low == null || high == null || sampleValue == null) return 50;
        try {
            double v = Double.parseDouble(sampleValue.trim());
            double l = low.doubleValue();
            double h = high.doubleValue();
            if (h <= l) return 50;
            double span = h - l;
            double pct = 25.0 + ((v - l) / span) * 50.0;
            return (int) Math.max(4, Math.min(96, Math.round(pct)));
        } catch (NumberFormatException e) {
            return 50;
        }
    }
}
