package com.halo.lims.controller;

import com.halo.lims.model.RateCard;
import com.halo.lims.service.RateCardService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/rate-cards")
public class RateCardController {

    private final RateCardService rateCardService;

    public RateCardController(RateCardService rateCardService) {
        this.rateCardService = rateCardService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'PATHOLOGIST')")
    public ResponseEntity<List<Map<String, Object>>> getRateCards(@RequestParam Integer organizationId) {
        List<Map<String, Object>> result = rateCardService.getRateCards(organizationId).stream()
                .map(this::toDto)
                .toList();
        return ResponseEntity.ok(result);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> createRateCard(@RequestParam Integer organizationId,
                                                              @RequestBody Map<String, Object> payload) {
        return new ResponseEntity<>(toDto(rateCardService.createRateCard(organizationId, payload)), HttpStatus.CREATED);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> updateRateCard(@PathVariable Integer id,
                                                              @RequestBody Map<String, Object> payload) {
        return ResponseEntity.ok(toDto(rateCardService.updateRateCard(id, payload)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteRateCard(@PathVariable Integer id) {
        rateCardService.deleteRateCard(id);
        return ResponseEntity.noContent().build();
    }

    private Map<String, Object> toDto(RateCard c) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", c.getId());
        dto.put("organizationId", c.getOrganization() != null ? c.getOrganization().getId() : null);
        dto.put("cardName", c.getCardName());
        dto.put("cardType", c.getCardType());
        dto.put("discountPercentage", c.getDiscountPercentage());
        dto.put("isActive", c.getIsActive());
        return dto;
    }
}
