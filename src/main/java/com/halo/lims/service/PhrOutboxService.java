package com.halo.lims.service;

import com.halo.lims.model.PhrOutboxEvent;
import com.halo.lims.repository.PhrOutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Lightweight transactional outbox service for future real-time LIMS -> PHR
 * report notifications. Disabled by default via {@code phr.outbox.enabled=false}.
 */
@Service
@ConditionalOnProperty(name = "phr.outbox.enabled", havingValue = "true")
public class PhrOutboxService {

    private static final Logger log = LoggerFactory.getLogger(PhrOutboxService.class);
    private static final List<String> DISPATCHABLE_STATUSES = List.of(
            PhrOutboxEvent.STATUS_PENDING,
            PhrOutboxEvent.STATUS_FAILED
    );

    private final PhrOutboxEventRepository outboxEventRepository;
    private final int maxRetries;
    private final int batchSize;

    public PhrOutboxService(
            PhrOutboxEventRepository outboxEventRepository,
            @Value("${phr.outbox.max-retries:5}") int maxRetries,
            @Value("${phr.outbox.batch-size:50}") int batchSize
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.maxRetries = maxRetries;
        this.batchSize = batchSize;
    }

    /**
     * Enqueues an outbox event inside the caller's existing transaction.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public PhrOutboxEvent enqueueEvent(
            Integer organizationId,
            String eventType,
            String aggregateId,
            String payloadJson
    ) {
        PhrOutboxEvent event = new PhrOutboxEvent();
        event.setOrganizationId(organizationId);
        event.setEventType(eventType);
        event.setAggregateId(aggregateId);
        event.setPayloadJson(payloadJson);
        event.setStatus(PhrOutboxEvent.STATUS_PENDING);
        event.setRetryCount(0);
        event.setNextRetryAt(OffsetDateTime.now());
        return outboxEventRepository.save(event);
    }

    /**
     * Scheduled dispatcher stub for pending/failed outbox events.
     * Actual HTTP webhook delivery to PHR will be wired here once enabled.
     */
    @Scheduled(fixedDelayString = "${phr.outbox.dispatch-interval-ms:30000}")
    @Transactional
    public int dispatchPendingEvents() {
        OffsetDateTime now = OffsetDateTime.now();
        List<PhrOutboxEvent> events = outboxEventRepository.findDispatchableEvents(
                DISPATCHABLE_STATUSES,
                now,
                PageRequest.of(0, batchSize)
        );
        if (events.isEmpty()) {
            return 0;
        }

        int processed = 0;
        for (PhrOutboxEvent event : events) {
            try {
                deliverStub(event);
                event.setStatus(PhrOutboxEvent.STATUS_SENT);
                event.setNextRetryAt(null);
                event.setLastError(null);
                processed++;
            } catch (Exception ex) {
                recordFailure(event, ex, now);
            }
            outboxEventRepository.save(event);
        }
        return processed;
    }

    private void deliverStub(PhrOutboxEvent event) {
        log.info("PHR outbox dispatch stub: id={} orgId={} type={} aggregateId={}",
                event.getId(), event.getOrganizationId(), event.getEventType(), event.getAggregateId());
    }

    private void recordFailure(PhrOutboxEvent event, Exception ex, OffsetDateTime now) {
        int nextRetry = (event.getRetryCount() == null ? 0 : event.getRetryCount()) + 1;
        event.setRetryCount(nextRetry);
        event.setLastError(ex.getMessage());
        if (nextRetry >= maxRetries) {
            event.setStatus(PhrOutboxEvent.STATUS_DEAD);
            event.setNextRetryAt(null);
            log.warn("PHR outbox event {} marked DEAD after {} retries", event.getId(), nextRetry);
        } else {
            long backoffSeconds = Math.min(3600L, 30L * (1L << Math.min(nextRetry - 1, 6)));
            event.setStatus(PhrOutboxEvent.STATUS_FAILED);
            event.setNextRetryAt(now.plusSeconds(backoffSeconds));
            log.warn("PHR outbox event {} failed (attempt {}); retry in {}s",
                    event.getId(), nextRetry, backoffSeconds);
        }
    }
}
