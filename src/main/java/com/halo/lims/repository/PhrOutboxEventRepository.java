package com.halo.lims.repository;

import com.halo.lims.model.PhrOutboxEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;

@Repository
public interface PhrOutboxEventRepository extends JpaRepository<PhrOutboxEvent, Long> {

    @Query("SELECT e FROM PhrOutboxEvent e " +
           "WHERE e.status IN :statuses " +
           "AND (e.nextRetryAt IS NULL OR e.nextRetryAt <= :now) " +
           "ORDER BY e.createdAt ASC")
    List<PhrOutboxEvent> findDispatchableEvents(
            @Param("statuses") Collection<String> statuses,
            @Param("now") OffsetDateTime now,
            Pageable pageable
    );
}
