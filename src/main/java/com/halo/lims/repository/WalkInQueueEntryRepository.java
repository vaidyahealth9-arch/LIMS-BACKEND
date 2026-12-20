package com.halo.lims.repository;

import com.halo.lims.model.WalkInQueueEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface WalkInQueueEntryRepository extends JpaRepository<WalkInQueueEntry, Integer> {

    List<WalkInQueueEntry> findByOrganizationIdAndQueueDateAndStatusInOrderByCreatedAtAsc(
            Integer organizationId,
            LocalDate queueDate,
            List<String> statuses
    );

    long countByOrganizationIdAndQueueDate(Integer organizationId, LocalDate queueDate);

    @Modifying
    @Query("UPDATE WalkInQueueEntry e SET e.status = 'EXPIRED' WHERE e.status IN ('WAITING', 'IN_PROGRESS') AND e.queueDate < :today")
    int expireStaleEntriesBefore(@Param("today") LocalDate today);
}
