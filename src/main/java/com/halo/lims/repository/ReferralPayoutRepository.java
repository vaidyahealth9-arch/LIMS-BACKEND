package com.halo.lims.repository;

import com.halo.lims.model.ReferralPayout;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ReferralPayoutRepository extends JpaRepository<ReferralPayout, Long> {

    List<ReferralPayout> findByOrganization_IdAndReferringDoctor_IdOrderByPaidAtDesc(
            Integer organizationId, Long referringDoctorId);

    @Query("SELECT p.referringDoctor.id, COALESCE(SUM(p.amountPaid), 0) " +
           "FROM ReferralPayout p " +
           "WHERE p.organization.id = :organizationId " +
           "GROUP BY p.referringDoctor.id")
    List<Object[]> sumPaidAmountByDoctorForOrganization(@Param("organizationId") Integer organizationId);
}
