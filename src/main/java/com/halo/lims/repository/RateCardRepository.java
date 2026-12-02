package com.halo.lims.repository;

import com.halo.lims.model.RateCard;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RateCardRepository extends JpaRepository<RateCard, Integer> {
    List<RateCard> findByOrganizationIdOrderByIdAsc(Integer organizationId);
}
