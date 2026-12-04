package com.halo.lims.service;

import com.halo.lims.audit.AuditDiffUtil;
import com.halo.lims.dto.audit.AuditEventRequest;
import com.halo.lims.model.Organization;
import com.halo.lims.model.RateCard;
import com.halo.lims.repository.OrganizationRepository;
import com.halo.lims.repository.RateCardRepository;
import com.halo.lims.security.SecurityService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Service
public class RateCardService {

    private final RateCardRepository rateCardRepository;
    private final OrganizationRepository organizationRepository;
    private final SecurityService securityService;
    private final ActivityAuditService activityAuditService;

    public RateCardService(RateCardRepository rateCardRepository,
                           OrganizationRepository organizationRepository,
                           SecurityService securityService,
                           ActivityAuditService activityAuditService) {
        this.rateCardRepository = rateCardRepository;
        this.organizationRepository = organizationRepository;
        this.securityService = securityService;
        this.activityAuditService = activityAuditService;
    }

    @Transactional(readOnly = true)
    public List<RateCard> getRateCards(Integer organizationId) {
        if (!securityService.isUserInOrganization(organizationId)) {
            throw new AccessDeniedException("Not authorized for organization " + organizationId);
        }
        return rateCardRepository.findByOrganizationIdOrderByIdAsc(organizationId);
    }

    @Transactional
    public RateCard createRateCard(Integer organizationId, Map<String, Object> payload) {
        if (!securityService.isUserInOrganization(organizationId)) {
            throw new AccessDeniedException("Not authorized for organization " + organizationId);
        }
        Organization org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + organizationId));
        RateCard card = RateCard.builder()
                .organization(org)
                .cardName(String.valueOf(payload.getOrDefault("cardName", "Standard Rate Card")))
                .cardType(String.valueOf(payload.getOrDefault("cardType", "WALK_IN")))
                .discountPercentage(payload.get("discountPercentage") != null
                        ? new BigDecimal(String.valueOf(payload.get("discountPercentage")))
                        : BigDecimal.ZERO)
                .isActive(payload.get("isActive") == null || Boolean.parseBoolean(String.valueOf(payload.get("isActive"))))
                .build();
        RateCard saved = rateCardRepository.save(card);
        activityAuditService.log(AuditEventRequest.builder()
                .organizationId(organizationId)
                .module("MASTER_SETTINGS")
                .actionCode("RATE_CARD_CREATED")
                .summary("Created rate card " + saved.getCardName())
                .severity("SENSITIVE")
                .entityType("RateCard")
                .entityId(String.valueOf(saved.getId()))
                .entityDisplay(saved.getCardName())
                .build());
        return saved;
    }

    @Transactional
    public RateCard updateRateCard(Integer id, Map<String, Object> payload) {
        RateCard card = rateCardRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Rate card not found: " + id));
        if (!securityService.isUserInOrganization(card.getOrganization().getId())) {
            throw new AccessDeniedException("Not authorized to update rate card " + id);
        }
        String oldName = card.getCardName();
        String oldType = card.getCardType();
        BigDecimal oldDiscount = card.getDiscountPercentage();
        Boolean oldActive = card.getIsActive();
        if (payload.containsKey("cardName")) card.setCardName(String.valueOf(payload.get("cardName")));
        if (payload.containsKey("cardType")) card.setCardType(String.valueOf(payload.get("cardType")));
        if (payload.containsKey("discountPercentage") && payload.get("discountPercentage") != null) {
            card.setDiscountPercentage(new BigDecimal(String.valueOf(payload.get("discountPercentage"))));
        }
        if (payload.containsKey("isActive") && payload.get("isActive") != null) {
            card.setIsActive(Boolean.parseBoolean(String.valueOf(payload.get("isActive"))));
        }
        RateCard saved = rateCardRepository.save(card);
        activityAuditService.log(AuditEventRequest.builder()
                .organizationId(saved.getOrganization().getId())
                .module("MASTER_SETTINGS")
                .actionCode("RATE_CARD_UPDATED")
                .summary("Updated rate card " + saved.getCardName())
                .severity("SENSITIVE")
                .entityType("RateCard")
                .entityId(String.valueOf(saved.getId()))
                .entityDisplay(saved.getCardName())
                .changes(AuditDiffUtil.builder()
                        .field("cardName", oldName, saved.getCardName())
                        .field("cardType", oldType, saved.getCardType())
                        .field("discountPercentage", oldDiscount, saved.getDiscountPercentage())
                        .field("isActive", oldActive, saved.getIsActive())
                        .build())
                .build());
        return saved;
    }

    @Transactional
    public void deleteRateCard(Integer id) {
        RateCard card = rateCardRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Rate card not found: " + id));
        if (!securityService.isUserInOrganization(card.getOrganization().getId())) {
            throw new AccessDeniedException("Not authorized to delete rate card " + id);
        }
        Integer orgId = card.getOrganization().getId();
        String cardName = card.getCardName();
        rateCardRepository.delete(card);
        activityAuditService.log(AuditEventRequest.builder()
                .organizationId(orgId)
                .module("MASTER_SETTINGS")
                .actionCode("RATE_CARD_DELETED")
                .summary("Deleted rate card " + cardName)
                .severity("CRITICAL")
                .entityType("RateCard")
                .entityId(String.valueOf(id))
                .entityDisplay(cardName)
                .build());
    }
}
